package jp.jm23.direct;

import android.annotation.SuppressLint;
import android.app.*;
import android.bluetooth.*;
import android.content.*;
import android.os.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

@SuppressLint("MissingPermission")
public final class LinkService extends Service {
    static final String STOP = "jp.jm23.direct.STOP";
    static final class Screen {
        final boolean active;
        final String text;
        final Reception rx;
        Screen(boolean active, String text, Reception rx) {
            this.active=active; this.text=text; this.rx=rx;
        }
        boolean live() { return active && rx.fresh(SystemClock.elapsedRealtime()); }
        String caption() {
            if (active && rx.sample!=null && !live()) return "受信待ち";
            return active && rx.holding ? "前回値を表示中  /  "+text : text;
        }
    }
    static volatile Screen screen = new Screen(false,"未接続",Reception.EMPTY);
    private static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private final Handler main = new Handler(Looper.getMainLooper());
    private Session session;
    private SharedPreferences settings;
    private TrialLog log,lastLog;
    private void begin(String reason) {
        if(log!=null)return;
        Context app=getApplicationContext();
        log=new TrialLog(logs(this),SystemClock::elapsedRealtime,
                reason+" / v"+BuildConfig.VERSION_NAME+" / API "+Build.VERSION.SDK_INT,()->LogMirror.request(app));
        usb.history.session=log;
        log.event(ecuEnabled?"ENABLED":"DISABLED","ECU");
        for(SensorProfile p:usb.profiles)
            log.mark(p.label,usb.enabled(p)?"ENABLED":"DISABLED","USB");
        setZero(usb.history.zero);
    }
    void setZero(WitAngles.Zero zero) {
        usb.history.zero=zero;
        if(log!=null)log.mark("WT901C",zero==WitAngles.RAW?"ZERO_OFF":"ZERO_SET","x="+zero.x+" y="+zero.y);
    }
    private void end(String reason) {
        if(log==null)return;
        usb.history.session=null;
        log.finish(reason);
        lastLog=log;log=null;
    }
    void unavailable(String why) {
        if(log!=null)log.event("BT_UNAVAILABLE",why);
    }
    String logProblem() {
        TrialLog current=log==null?lastLog:log;
        if(current==null)return null;
        if(current.error!=null)return "ログ停止  "+current.error;
        return current.lost==0?null:"ログ欠落  "+current.lost+"件";
    }
    UsbHub usb;
    private boolean wanted,ecuEnabled,visible,foreground;
    private final AccGate acc=new AccGate();
    private long nextExport;
    private String address;
    private long retryAt;
    private int delay=5;
    static File logs(Context ctx) { return new File(ctx.getFilesDir(),"trials"); }

    final class Local extends Binder { LinkService get() { return LinkService.this; } }
    @Override public IBinder onBind(Intent intent) { return new Local(); }
    @Override public int onStartCommand(Intent input,int flags,int id) {
        if(input!=null && STOP.equals(input.getAction())) connectAll(false);
        if(!wanted) stopSelf(id);
        return START_NOT_STICKY;
    }
    private final BroadcastReceiver power=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent intent) {
            if(!wanted) return;
            String action=intent.getAction();
            if(action==null) return;
            if(action.endsWith(".ACCOFF")) {
                if(!acc.off())return;
                settings.edit().putBoolean("asleep",true).apply();
                if(log!=null)log.mark("SYSTEM","ACC_OFF",action);
                usb.stop();
                haltEcu("ACC OFF");
                end("ACC OFF");
            } else acc.wake(SystemClock.elapsedRealtime(),action);
        }
    };
    @Override public void onCreate() {
        super.onCreate();
        settings=getSharedPreferences("connections",MODE_PRIVATE);
        wanted=settings.getBoolean("all",true);
        ecuEnabled=settings.getBoolean("ecu",true);
        address=settings.getString("address",null);
        usb=new UsbHub(this);
        SharedPreferences ref=getSharedPreferences("wt901c",MODE_PRIVATE);
        if(ref.contains("x") && ref.contains("y"))
            usb.history.zero=new WitAngles.Zero(ref.getFloat("x",0),ref.getFloat("y",0));
        for(SensorProfile p:usb.profiles)
            if(!settings.getBoolean(p.label,true)) usb.enable(p,false);
        boolean recovering=settings.getBoolean("asleep",false);
        acc.reset(wanted && recovering);
        if(wanted && !recovering)begin("AUTO");
        LogMirror.request(this);
        nextExport=SystemClock.elapsedRealtime()+300000;
        IntentFilter f=new IntentFilter();
        for(String vendor:new String[]{"com.glsx.boot.","com.fyt.boot."}) {
            f.addAction(vendor+"ACCOFF");f.addAction(vendor+"ACCON");
        }
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_USER_PRESENT);
        if(Build.VERSION.SDK_INT>=33) registerReceiver(power,f,Context.RECEIVER_EXPORTED);
        else registerReceiver(power,f);
        main.postDelayed(monitor,1000);
    }
    private final Runnable monitor=new Runnable() {
        public void run() {
            long now=SystemClock.elapsedRealtime();
            String wake=acc.ready(now);
            if(wanted && wake!=null) {
                settings.edit().putBoolean("asleep",false).apply();
                begin(wake);
                log.mark("SYSTEM","RESUME",wake);
                retryAt=0;delay=5;
                LogMirror.request(LinkService.this);
            }
            if(now>=nextExport && !acc.asleep()) {
                nextExport=now+300000;
                if(LogMirror.state(LinkService.this).startsWith("再試行待ち"))LogMirror.request(LinkService.this);
            }
            refresh();
            main.postDelayed(this,1000);
        }
    };
    boolean running() { return wanted; }
    boolean ecuEnabled() { return ecuEnabled; }
    String address() { return address; }
    void visible(boolean value) {
        visible=value;
        if(!visible)return;
        if(wanted && acc.asleep() && getSystemService(PowerManager.class).isInteractive())
            acc.wake(SystemClock.elapsedRealtime(),"ACTIVITY_RESUME");
        refresh();
    }
    void connectAll(boolean start) {
        wanted=start;
        acc.reset(false);
        settings.edit().putBoolean("asleep",false).putBoolean("all",start).apply();
        if(start) {
            begin("CONNECT");
            retryAt=0;delay=5;
            refresh();
        } else {
            haltEcu("停止");
            usb.stop();
            end("全切断");
            if(foreground) stopForeground(STOP_FOREGROUND_REMOVE);
            foreground=false;
            stopSelf();
        }
    }
    void selectEcu(String selected) {
        settings.edit().putString("address",selected).apply();
        if(!selected.equals(address)) haltEcu("機器変更");
        address=selected;
        enableEcu(true);
    }
    void enableEcu(boolean value) {
        ecuEnabled=value;
        if(log!=null)log.event(value?"ENABLED":"DISABLED","機器管理");
        settings.edit().putBoolean("ecu",value).apply();
        retryAt=0;delay=5;
        if(!value) haltEcu("ECU 停止");
        refresh();
    }
    void enableUsb(SensorProfile p,boolean value) {
        settings.edit().putBoolean(p.label,value).apply();
        if(log!=null)log.mark(p.label,value?"ENABLED":"DISABLED","機器管理");
        usb.enable(p,value);
        refresh();
    }
    private void haltEcu(String reason) {
        if(session!=null) {
            if(log!=null)log.event("STOP_REQUEST",reason);
            session.cancel();
        }
        screen=new Screen(session!=null,reason,Reception.EMPTY);
    }
    private void idle(String reason) {
        if(screen.active || !reason.equals(screen.text)) {
            if(log!=null)log.event("WAIT",reason);
            screen=new Screen(false,reason,Reception.EMPTY);
        }
    }
    private void refresh() {
        if(!wanted || acc.asleep()) return;
        usb.scan(visible);
        boolean granted=Build.VERSION.SDK_INT<31 ||
                checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT)
                    ==android.content.pm.PackageManager.PERMISSION_GRANTED;
        if(!foreground && visible && (usb.permitted() || (ecuEnabled && address!=null && granted)))
            keepAlive();
        if(session!=null) return;
        if(!ecuEnabled) { idle("ECU 停止");return; }
        if(address==null) { idle("タップで ELM327 を選択");return; }
        if(!granted) { idle("Bluetooth 許可待ち");return; }
        if(SystemClock.elapsedRealtime()<retryAt) return;
        try {
            BluetoothManager mgr=getSystemService(BluetoothManager.class);
            BluetoothAdapter bt=mgr==null?null:mgr.getAdapter();
            if(bt==null || !bt.isEnabled()) {idle("Bluetooth 無効");return;}
            if(bt.getRemoteDevice(address).getBondState()!=BluetoothDevice.BOND_BONDED) {
                idle("ペアリングを確認");return;
            }
            screen=new Screen(true,"Bluetooth 接続中",Reception.EMPTY);
            session=new Session(address,log);
            session.start();
        } catch(RuntimeException e) {
            session=null; failed(describe(e),Reception.EMPTY);
        }
    }
    private void failed(String reason,Reception rx) {
        if(rx.count()>0) delay=5;
        if(log!=null)log.event("RETRY","wait="+delay+"s / "+reason);
        retryAt=SystemClock.elapsedRealtime()+delay*1000L;
        screen=new Screen(false,"再試行待ち / "+reason,rx);
        delay=Math.min(delay*2,30);
    }
    private long promoteAt;
    private void keepAlive() {
        if(SystemClock.elapsedRealtime()<promoteAt) return;
        try {
            getSystemService(NotificationManager.class).createNotificationChannel(
                    new NotificationChannel("link","車両通信",NotificationManager.IMPORTANCE_LOW));
            PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE);
            PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,LinkService.class)
                    .setAction(STOP),PendingIntent.FLAG_IMMUTABLE);
            startService(new Intent(this,LinkService.class));
            startForeground(23,new Notification.Builder(this,"link").setSmallIcon(R.drawable.ic_link)
                    .setContentTitle("JM23 Direct").setContentText("ECU・USB 接続管理中")
                    .setOngoing(true).setContentIntent(open)
                    .addAction(new Notification.Action.Builder((android.graphics.drawable.Icon)null,"全切断",stop).build())
                    .build());
            foreground=true;
        } catch(RuntimeException error) {
            stopSelf();promoteAt=SystemClock.elapsedRealtime()+10000;
            usb.history.event(-1,"","FOREGROUND_ERROR",describe(error));
        }
    }
    @Override public void onDestroy() {
        main.removeCallbacks(monitor);
        unregisterReceiver(power);
        usb.destroy();
        if(session!=null) { session.cancel();session=null; }
        end("サービス終了");
        screen=new Screen(false,"停止",Reception.EMPTY);
        super.onDestroy();
    }
    private static String describe(Exception error) {
        String message=error.getMessage();
        return message==null || message.isEmpty() ? error.getClass().getSimpleName() : message;
    }
    private final class Session extends Thread implements Protocol.Port {
        private final String address;
        private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor();
        private volatile BluetoothSocket socket;
        private final CountDownLatch stopRequested = new CountDownLatch(1);
        private InputStream in;
        private OutputStream out;
        private Reception rx=Reception.EMPTY;
        private long firstByte;
        private String stage = "Bluetooth";
        private String lastStatus="ECU";
        private final TrialLog recording;
        Session(String address,TrialLog log) {
            super("jm23-rfcomm"); this.address=address;this.recording=log;
        }
        public boolean stopping() { return stopRequested.getCount()==0; }
        void cancel() {
            // Wake the polling delay and break Bluetooth I/O without interrupting
            // the thread responsible for flushing the CSV end-of-session record.
            stopRequested.countDown();
            try { timer.execute(this::closeSocket); } catch (RejectedExecutionException ignored) {}
        }
        private void closeSocket() {
            BluetoothSocket sock=socket;
            if (sock!=null) try { sock.close(); } catch (IOException ignored) {}
        }
        private void check() throws IOException {
            if (stopping()) throw new IOException("停止");
        }
        public long nowMs() { return SystemClock.elapsedRealtime(); }
        public long firstByteMs() { return firstByte; }
        public void status(String text, Reception next) {
            if (stopping()) return;
            rx=next;lastStatus=text;
            main.post(()->{ if(session==this && !stopping()) screen=new Screen(true,text,next); });
        }
        // Closing a BluetoothSocket interrupts blocking connect/read on Android.
        private ScheduledFuture<?> watchdog(int duration, AtomicBoolean expired) {
            return timer.schedule(() -> { expired.set(true); closeSocket(); }, duration, TimeUnit.MILLISECONDS);
        }
        public String ask(String cmd, int timeoutMs) throws IOException {
            check();
            firstByte=-1;
            StringBuilder raw = new StringBuilder();
            AtomicBoolean expired = new AtomicBoolean();
            ScheduledFuture<?> alarm=watchdog(timeoutMs, expired);
            try {
                out.write((cmd+"\r").getBytes(StandardCharsets.US_ASCII));
                out.flush();
                while (raw.length()<8192) {
                    check();
                    int ch=in.read();
                    if (ch<0) throw new EOFException("切断");
                    if (firstByte<0) firstByte=nowMs();
                    if (ch=='>') return raw.toString();
                    raw.append((char)ch);
                }
                throw new IOException("応答過大");
            } catch (IOException e) {
                throw new IOException(cmd+" "+(expired.get() ? "時間切れ" : describe(e))
                        +(raw.length()==0?"":" / partial="+raw),e);
            } finally { alarm.cancel(false); }
        }
        private void connect() throws IOException {
            BluetoothAdapter bt=getSystemService(BluetoothManager.class).getAdapter();
            if (bt==null || !bt.isEnabled()) throw new IOException("Bluetooth 無効");
            BluetoothDevice dev=bt.getRemoteDevice(address);
            if (dev.getBondState()!=BluetoothDevice.BOND_BONDED) throw new IOException("ペアリング未完了");
            socket=dev.createRfcommSocketToServiceRecord(SPP);
            check();
            AtomicBoolean expired = new AtomicBoolean();
            ScheduledFuture<?> alarm=watchdog(14000,expired);
            try { socket.connect(); }
            catch (IOException e) {
                throw new IOException(expired.get()?"接続時間切れ":"SPP 接続失敗  "+describe(e),e);
            } finally { alarm.cancel(false); }
            in=socket.getInputStream();
            out=socket.getOutputStream();
        }
        private void runTrial(TrialLog log) throws IOException, InterruptedException {
            log.event("START","v"+BuildConfig.VERSION_NAME+" / API "+Build.VERSION.SDK_INT+" / CAN 11-500 / 7E0-7E8");
            check();
            connect();
            log.event("SPP_CONNECTED","RFCOMM");
            stage="ELM";
            Protocol p=new Protocol(this,log);
            p.initialize();
            stage="ECU";
            int bad=0;
            while (!stopping()) {
                boolean ok=p.read();
                bad=ok?0:bad+1;
                if (bad>=6) throw new IOException(lastStatus+" 連続6回");
                if (stopRequested.await(ok?500:1000,TimeUnit.MILLISECONDS)) break;
            }
        }
        @Override public void run() {
            String result="切断済み";
            try {
                runTrial(recording);
            } catch(Exception ex) {
                if(!stopping()) {
                    result=stage+" / "+describe(ex);
                    recording.event("ERROR",stage+" "+ex);
                }
            } finally {
                recording.event("STOP",stopping()?"通信停止":result);
                closeSocket();
                timer.shutdownNow();
                final String msg=result.replace('\r',' ').replace('\n',' ');
                main.post(() -> {
                    if (session!=this) return;
                    session=null;
                    if(!stopping() && wanted && ecuEnabled && !acc.asleep()) failed(msg,rx);
                    else screen=new Screen(false,acc.asleep()?"ACC OFF":"停止",rx);
                });
            }
        }
    }
}
