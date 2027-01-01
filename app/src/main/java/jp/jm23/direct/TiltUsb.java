package jp.jm23.direct;

import android.app.PendingIntent;
import android.content.*;
import android.hardware.usb.*;
import android.os.*;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;

/** Activity-scoped CH340G reader. No USB device filter or serial writes. */
final class TiltUsb {
    private static final String PERMIT="jp.jm23.direct.USB_TILT";
    private final Context ctx;
    private final UsbManager manager;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    final WitAngles angles=new WitAngles();
    private String status="USB 待機";
    private String devices="";
    private int denied=-1, asking=-1, selected=-1;
    private long scanAfter;
    private Session current;
    private final BroadcastReceiver permission=new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent intent) {
            // Check the actual permission in scan(), including with immutable callbacks.
            if(asking<0 || intent.getIntExtra("requested",-1)!=asking) return;
            denied=asking;
            asking=-1;
            scanAfter=0;
        }
    };

    TiltUsb(Context activity) {
        ctx=activity;
        manager=ctx.getSystemService(UsbManager.class);
        IntentFilter filter=new IntentFilter(PERMIT);
        if(Build.VERSION.SDK_INT>=33) ctx.registerReceiver(permission,filter,Context.RECEIVER_NOT_EXPORTED);
        else ctx.registerReceiver(permission,filter);
    }
    void destroy() {
        stop();
        ctx.unregisterReceiver(permission);
        io.shutdown();
    }
    private void closeSession() {
        if(current!=null) {
            current.running=false;
            current=null;
        }
        angles.clear();
    }
    void stop() {
        closeSession();
        scanAfter=0;
    }
    void retry(int id) {
        selected=id; denied=-1; asking=-1; scanAfter=0;
        closeSession();
    }
    static boolean matches(UsbDevice d) {
        return d.getVendorId()==0x1a86 && d.getProductId()==0x7523;
    }
    List<UsbDevice> candidates() {
        List<UsbDevice> list=new ArrayList<>();
        StringBuilder all=new StringBuilder();
        if(manager!=null) {
            for(UsbDevice d:manager.getDeviceList().values()) {
                all.append(String.format(Locale.US,"\n%04X:%04X  #%d",d.getVendorId(),d.getProductId(),d.getDeviceId()));
                if(matches(d)) list.add(d);
            }
        }
        devices=all.toString();
        return list;
    }
    void poll(long now) {
        if(now<scanAfter) return;
        scanAfter=now+1000;
        try {
            List<UsbDevice> list=candidates();
            UsbDevice target=null;
            for(UsbDevice d:list)
                if(d.getDeviceId()==selected || (list.size()==1 && selected<0)) target=d;
            if(target==null) {
                closeSession();
                status=list.isEmpty()?"CH340G 未検出":"タップでUSB選択";
                if(list.isEmpty()) { selected=-1; denied=-1; asking=-1; }
                return;
            }
            int id=target.getDeviceId();
            if(current!=null && current.device.getDeviceId()==id && manager.hasPermission(target)) return;
            closeSession();
            if(!manager.hasPermission(target)) {
                if(denied==id) { status="USB 許可なし・タップで再試行"; return; }
                status="USB 許可待ち";
                if(asking!=id) {
                    asking=id;
                    Intent callback=new Intent(PERMIT).setPackage(ctx.getPackageName()).putExtra("requested",id);
                    manager.requestPermission(target,PendingIntent.getBroadcast(ctx,id,callback,
                            PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT));
                }
                return;
            }
            asking=denied=-1;
            status="CH340G 接続中";
            current=new Session(target);
            io.execute(current);
        } catch(RuntimeException e) {
            closeSession();
            if(asking>=0) { denied=asking; asking=-1; }
            status="USB "+e.getClass().getSimpleName();
            scanAfter=now+4000;
        }
    }
    String caption(long now) {
        if(current==null || !current.open) return status;
        if(angles.live(now)!=null) return "WT901C  受信中";
        if(angles.count>0) return "WT901C  受信停止";
        return current.bytes==0?"WT901C  データ待ち":"WT901C  角度未受信";
    }
    String details(long now) {
        Session s=current;
        return caption(now)+"   9600 bps / 8N1"+devices+
                (s==null?"":"\n受信 "+s.bytes+" B　角度 "+angles.count+" 回　不正 "+s.decoder.bad+" 回");
    }

    private final class Session implements Runnable {
        final UsbDevice device;
        final WitAngles.Decoder decoder=new WitAngles.Decoder();
        volatile boolean running=true, open;
        volatile long bytes;
        Session(UsbDevice device) { this.device=device; }

        private void received(int x,int y,String hex) {
            WitAngles.Sample sample=new WitAngles.Sample(SystemClock.elapsedRealtime(),
                    System.currentTimeMillis(),x,y,hex);
            ui.post(()->{ if(current==this) angles.add(sample); });
        }
        @Override public void run() {
            if(!running) return;
            UsbDeviceConnection port=null;
            try {
                port=manager.openDevice(device);
                if(port==null) throw new IOException("USB を開けません");
                UsbInterface serial=null;
                UsbEndpoint in=null;
                for(int i=0;i<device.getInterfaceCount() && in==null;i++) {
                    UsbInterface it=device.getInterface(i);
                    for(int j=0;j<it.getEndpointCount();j++) {
                        UsbEndpoint ep=it.getEndpoint(j);
                        if(ep.getDirection()==UsbConstants.USB_DIR_IN && ep.getType()==UsbConstants.USB_ENDPOINT_XFER_BULK) {
                            serial=it; in=ep; break;
                        }
                    }
                }
                if(in==null) throw new IOException("USB 受信端子なし");
                if(!running) return;
                if(!port.claimInterface(serial,true)) throw new IOException("USB 使用中");
                try {
                    configure(port);
                    open=true;
                    byte[] block=new byte[in.getMaxPacketSize()];
                    long last=SystemClock.elapsedRealtime();
                    while(running) {
                        int n=port.bulkTransfer(in,block,block.length,250);
                        long now=SystemClock.elapsedRealtime();
                        if(n>0) {
                            bytes+=n;
                            last=now;
                            decoder.feed(block,n,this::received);
                        } else {
                            if(now-last>=4000) throw new IOException("USB 無応答");
                            SystemClock.sleep(15);
                        }
                    }
                } finally {
                    port.releaseInterface(serial);
                }
            } catch(IOException | RuntimeException e) {
                ui.post(()->{
                    if(current!=this) return;
                    closeSession();
                    status=(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage())+"・再試行";
                    scanAfter=SystemClock.elapsedRealtime()+2500;
                });
            } finally {
                if(port!=null) port.close();
            }
        }
    }

    // CH340G vendor control requests only. No bulk OUT to WT901C.
    // Register reference: Linux drivers/usb/serial/ch341.c, 48 MHz / 64 / 78.
    private static void configure(UsbDeviceConnection c) throws IOException {
        byte[] version=new byte[2];
        if(c.controlTransfer(0xc0,0x5f,0,0,version,2,750)!=2) throw new IOException("CH340 バージョン取得失敗");
        int rev=version[0]&255;
        command(c,0xa1,0,0);
        command(c,0x9a,0x1312,rev>0x27?0xb282:0xb202);
        if(rev>=0x30) command(c,0x9a,0x2518,0xc3);
        command(c,0xa4,0xffff,0);
    }
    private static void command(UsbDeviceConnection c,int request,int value,int index) throws IOException {
        if(c.controlTransfer(0x40,request,value,index,null,0,750)<0)
            throw new IOException(String.format(Locale.US,"CH340 初期化失敗 %02X/%04X",request,value));
    }
}
