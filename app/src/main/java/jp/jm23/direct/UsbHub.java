package jp.jm23.direct;

import android.app.PendingIntent;
import android.content.*;
import android.hardware.usb.*;
import android.os.*;
import java.io.IOException;
import java.util.*;

/** LinkService owns the catalog and per-device sessions. Only the main looper
 * mutates assignments, sensor state and history. Readers never wait on each other. */
final class UsbHub {
    final WitAngles angles=new WitAngles();
    final Tires tires=new Tires();
    final UsbHistory history=new UsbHistory();
    final SensorProfile tilt=SensorProfile.tilt(angles), tpms=SensorProfile.tpms(tires);
    private final Map<UsbPort.Driver,List<SensorProfile>> catalog=new LinkedHashMap<>();
    final List<SensorProfile> profiles=new ArrayList<>();
    void register(UsbPort.Driver driver,SensorProfile profile) {
        catalog.computeIfAbsent(driver,k->new ArrayList<>()).add(profile);
        if(!profiles.contains(profile)) profiles.add(profile);
    }
    private UsbPort.Driver driver(UsbDevice device) {
        for(UsbPort.Driver d:catalog.keySet()) if(d.matches(device)) return d;
        return null;
    }
    private final Set<SensorProfile> paused=new HashSet<>();
    private final Map<SensorProfile,Slot> owners=new HashMap<>();
    private final Map<Integer,Slot> slots=new LinkedHashMap<>();
    private final Handler main=new Handler(Looper.getMainLooper());
    private final UsbManager manager;
    private final Context ctx;
    private static final String PERMIT="jp.jm23.direct.USB_ACCESS";
    private Slot asking;
    private int serial;
    private String inventory="";
    private final BroadcastReceiver permission=new BroadcastReceiver() {
        @Override public void onReceive(Context c,Intent intent) {
            if(asking==null || asking.ticket!=intent.getIntExtra("ticket",-1)) return;
            // Immutable PendingIntent. Re-check manager.hasPermission() on the next scan.
            history.event(asking.id,"","PERMISSION","結果受領");
            asking.requested=true;
            asking=null;
        }
    };
    UsbHub(Context context) {
        ctx=context;
        register(Ch340Port.DRIVER,tilt);
        register(Ch340Port.DRIVER,tpms);
        manager=ctx.getSystemService(UsbManager.class);
        IntentFilter f=new IntentFilter(PERMIT);
        if(Build.VERSION.SDK_INT>=33) ctx.registerReceiver(permission,f,Context.RECEIVER_NOT_EXPORTED);
        else ctx.registerReceiver(permission,f);
    }
    void destroy() { stop(); ctx.unregisterReceiver(permission); }
    boolean enabled(SensorProfile p) { return !paused.contains(p); }
    void enable(SensorProfile p,boolean enable) {
        if(enable) paused.remove(p); else paused.add(p);
        for(Slot s:slots.values()) {
            if(s.role==p || s.role==null && (s.lastRole==p || enable && s.lastRole==null)) {
                s.cancel("設定変更");s.retryAt=0;
            }
        }
    }
    void retry() {
        if(asking!=null) return;
        for(Slot s:slots.values()) {
            if(s.role==null) {
                s.cancel("再判定");s.requested=false;s.retryAt=0;
            }
        }
    }
    void stop() {
        for(Slot s:slots.values()) s.cancel("停止");
        slots.clear(); asking=null; inventory="";
    }
    String caption(SensorProfile p,long now) {
        if(!enabled(p)) return "停止";
        if(owners.containsKey(p)) {
            if(p==tilt && angles.live(now)==null) return "受信停止";
            if(p==tpms) {
                for(int i=0;i<4;i++) if(tires.current(i,now)!=null) return "受信中";
                return "四輪待ち";
            }
            return "受信中";
        }
        if(asking!=null) return "許可待ち";
        for(Slot s:slots.values()) if(s.role==null && s.reader!=null) return "判定中";
        return "未受信";
    }
    String details(long now) {
        StringBuilder b=new StringBuilder();
        for(SensorProfile p:profiles) b.append(p.label).append(" ").append(caption(p,now)).append("  ");
        b.append("\n角度 ").append(angles.count).append("  四輪 ").append(tires.reports)
                .append("  SP ").append(tires.spares);
        for(Slot s:slots.values()) {
            b.append("\n#").append(s.id).append(" ").append(s.status);
            Reader r=s.reader;
            if(r!=null) b.append("  ").append(r.baud).append(" bps  ").append(r.bytes)
                    .append(" B  不正 ").append(r.bad);
        }
        if(slots.isEmpty()) b.append("\n対象USB 未検出 ").append(inventory);
        for(int i=0;i<4;i++) {
            Tires.Report w=tires.wheels[i];
            if(w!=null) b.append(String.format(Locale.US,"\n%s  USB受信 %.1f秒前  0x%02X",
                    Tires.POS[i],(now-w.time)/1000.0,w.value.flags));
        }
        return b.toString();
    }
    boolean permitted() {
        for(Slot s:slots.values()) if(s.reader!=null) return true;
        return false;
    }
    void scan(boolean canPrompt) {
        if(manager==null) return;
        Map<Integer,UsbDevice> attached=new LinkedHashMap<>();
        StringBuilder list=new StringBuilder();
        try {
            for(UsbDevice d:manager.getDeviceList().values()) {
                list.append(String.format(Locale.US," %04X:%04X",d.getVendorId(),d.getProductId()));
                if(driver(d)!=null) attached.put(d.getDeviceId(),d);
            }
        } catch(RuntimeException e) { inventory="USB "+e.getClass().getSimpleName();return; }
        inventory=list.toString();
        for(Iterator<Slot> i=slots.values().iterator();i.hasNext();) {
            Slot s=i.next();
            if(!attached.containsKey(s.id)) {
                if(asking==s) asking=null;
                s.cancel("取り外し"); i.remove();
            }
        }
        for(UsbDevice d:attached.values()) {
            Slot s=slots.computeIfAbsent(d.getDeviceId(),id->new Slot(d));
            try { s.poll(canPrompt); }
            catch(RuntimeException e) {
                if(s==asking) asking=null;
                s.requested=true;
                s.cancel("USB "+e.getClass().getSimpleName());
                s.retryAt=SystemClock.elapsedRealtime()+5000;
            }
        }
    }
    private final class Slot {
        final UsbDevice device;
        final UsbPort.Driver driver;
        final int id;
        int ticket;
        boolean requested;
        long retryAt;
        SensorProfile role,lastRole;
        String status="待機";
        Reader reader,retiring;
        Slot(UsbDevice d) {
            device=d; driver=driver(d);id=d.getDeviceId();
            history.event(id,"","ATTACH",String.format(Locale.US,"%04X:%04X",driver.vendor,driver.product));
        }
        void poll(boolean canPrompt) {
            if(retiring!=null && retiring.isAlive()) return;
            retiring=null;
            if(SystemClock.elapsedRealtime()<retryAt) return;
            if(paused.size()==profiles.size() || (lastRole!=null && !enabled(lastRole))) {
                status="停止"; return;
            }
            List<SensorProfile> candidates=null;
            if(reader==null) {
                candidates=new ArrayList<>(catalog.get(driver));
                candidates.removeAll(paused);
                candidates.removeAll(owners.keySet());
                if(candidates.isEmpty()) { status="待機";return; }
            }
            if(!manager.hasPermission(device)) {
                if(reader!=null) cancel("USB 権限失効");
                status=requested?"許可なし":"許可待ち";
                if(canPrompt && !requested && asking==null) {
                    asking=this;ticket=++serial;
                    Intent callback=new Intent(PERMIT).setPackage(ctx.getPackageName()).putExtra("ticket",ticket);
                    manager.requestPermission(device,PendingIntent.getBroadcast(ctx,id,callback,
                            PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT));
                }
                return;
            }
            if(asking==this) asking=null;
            requested=false;
            if(reader!=null) return;
            // Device IDs only identify this attachment, never a sensor type across boots.
            if(lastRole!=null && candidates.remove(lastRole)) candidates.add(0,lastRole);
            status="判定中";
            reader=new Reader(this,candidates);
            reader.start();
        }
        void accept(Reader source,SensorProfile p,SensorProfile.Event e) {
            if(source!=reader) return;
            if(role==null) {
                if(!enabled(p) || owners.containsKey(p)) {
                    cancel(p.label+" 重複または停止");retryAt=SystemClock.elapsedRealtime()+8000;return;
                }
                owners.put(p,this);
                role=lastRole=p;
                status=p.label;
                history.event(id,p.label,"LOCK",p.baud+" bps");
            }
            if(role!=p) return;
            e.deliver.run();
            history.frame(id,p.label,e);
        }
        void cancel(String why) {
            if(reader!=null) {
                reader.running=false;retiring=reader;reader=null;
            }
            history.event(id,role==null?"":role.label,"CLOSE",why);
            if(role!=null && owners.remove(role,this)) role.clear.run();
            role=null;status=why;
        }
    }
    private final class Reader extends Thread {
        final Slot slot;
        final List<SensorProfile> candidates;
        volatile boolean running=true;
        volatile int baud;
        volatile long bytes,bad;
        Reader(Slot slot,List<SensorProfile> choices) {
            super("jm23-usb-"+slot.id); this.slot=slot; candidates=choices;
        }
        private void log(SensorProfile p,String event,String detail) {
            main.post(()->{ if(slot.reader==this) history.event(slot.id,p.label,event,detail); });
        }
        private void listen(UsbPort port,SensorProfile p) throws IOException {
            baud=p.baud;bad=0;bytes=0;
            port.speed(baud);
            log(p,"PROBE",baud+" bps");
            SensorProfile.Probe probe=new SensorProfile.Probe(p,
                    event->main.post(()->slot.accept(this,p,event)));
            byte[] block=port.buffer();
            long start=SystemClock.elapsedRealtime(),lastLog=start;
            while(running) {
                int n=port.read(block);
                long now=SystemClock.elapsedRealtime();
                if(n>0) {
                    if(bytes==0) log(p,"FIRST",SensorProfile.hex(block,n));
                    bytes+=n;
                    probe.feed(block,n,now,System.currentTimeMillis());
                    bad=probe.decoder.rejected();
                } else SystemClock.sleep(15);
                if(probe.confirmed()) {
                    if(now-probe.last>=p.timeoutMs) throw new IOException(p.label+" 応答停止");
                    if(bad>0 && now-lastLog>=10000) {
                        log(p,"REJECTED_TOTAL",Long.toString(bad));lastLog=now;
                    }
                } else if(now-start>=p.probeMs) return;
            }
        }
        @Override public void run() {
            if(!running) return;
            try(UsbPort port=slot.driver.factory.open(manager,slot.device)) {
                for(SensorProfile p:candidates) {
                    if(!running) return;
                    listen(port,p);
                }
                if(running) throw new IOException("対応データなし");
            } catch(IOException|RuntimeException e) {
                main.post(()->{
                    if(slot.reader!=this) return;
                    slot.cancel((e.getMessage()==null?"USB エラー":e.getMessage())+"・再試行");
                    slot.retryAt=SystemClock.elapsedRealtime()+2500;
                });
            }
        }
    }
}
