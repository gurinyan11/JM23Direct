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
        final Ecu.Sample sample;
        final int count;
        final long last;
        Screen(boolean a, String t, Ecu.Sample s, int n, long time) {
            active=a; text=t; sample=s; count=n; last=time;
        }
        boolean live() { return active && sample!=null && SystemClock.elapsedRealtime()-last < 2500; }
    }
    static volatile Screen screen = new Screen(false,"未接続",null,0,0);
    private static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private final Handler main = new Handler(Looper.getMainLooper());
    private Session session;
    private int latestId;
    static File logs(Context ctx) { return new File(ctx.getFilesDir(),"trials"); }

    @Override public IBinder onBind(Intent intent) { return null; }
    @Override public int onStartCommand(Intent input, int flags, int id) {
        latestId=id;
        if (input==null || STOP.equals(input.getAction())) {
            if (session!=null) {
                session.cancel();
                screen = new Screen(true,"切断中",null,screen.count,screen.last);
            } else stopSelf(id);
            return START_NOT_STICKY;
        }
        if (session!=null) return START_NOT_STICKY;
        try {
            getSystemService(NotificationManager.class).createNotificationChannel(
                    new NotificationChannel("link","ECU 通信",NotificationManager.IMPORTANCE_LOW));
            PendingIntent open = PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE);
            PendingIntent stop = PendingIntent.getService(this,1,new Intent(this,LinkService.class)
                    .setAction(STOP),PendingIntent.FLAG_IMMUTABLE);
            startForeground(23,new Notification.Builder(this,"link").setSmallIcon(R.drawable.ic_link)
                    .setContentTitle("JM23 Direct").setContentText("ELM327 通信試験中")
                    .setOngoing(true).setContentIntent(open)
                    .addAction(new Notification.Action.Builder((android.graphics.drawable.Icon)null,"切断",stop).build())
                    .build());
            screen = new Screen(true,"Bluetooth 接続中",null,0,0);
            session = new Session(input.getStringExtra("address"));
            session.start();
        } catch (RuntimeException error) {
            screen = new Screen(false,"開始失敗  /  "+error.getClass().getSimpleName(),null,0,0);
            session=null;
            stopSelf(id);
        }
        return START_NOT_STICKY;
    }
    @Override public void onDestroy() {
        if (session!=null) {
            session.cancel();
            session=null;
            screen=new Screen(false,"停止",null,screen.count,screen.last);
        }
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
        private int count;
        private long last;
        private String stage = "Bluetooth";
        Session(String address) { super("jm23-rfcomm"); this.address=address; }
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
        public void status(String text, Ecu.Sample data) {
            if (stopping()) return;
            if (data!=null) {
                count++;
                last=SystemClock.elapsedRealtime();
            }
            screen=new Screen(true,text,data,count,last);
        }
        // Closing a BluetoothSocket interrupts blocking connect/read on Android.
        private ScheduledFuture<?> watchdog(int duration, AtomicBoolean expired) {
            return timer.schedule(() -> { expired.set(true); closeSocket(); }, duration, TimeUnit.MILLISECONDS);
        }
        public String ask(String cmd, int timeoutMs) throws IOException {
            check();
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
            log.event("START","v0.1.1 / API "+Build.VERSION.SDK_INT+" / CAN 11-500 / 7E0-7E8");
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
                if (bad>=6) throw new IOException(screen.text+" 連続6回");
                if (stopRequested.await(ok?500:1000,TimeUnit.MILLISECONDS)) break;
            }
        }
        @Override public void run() {
            String result="切断済み";
            try (TrialLog log=new TrialLog(logs(LinkService.this))) {
                try { runTrial(log); }
                catch (Exception ex) {
                    if (!stopping()) {
                        result=stage+" / "+describe(ex);
                        log.event("ERROR",stage+" "+ex);
                    }
                } finally { log.event("STOP",stopping()?"手動停止":result); }
            } catch (Exception ex) { result="CSV / "+describe(ex); }
            finally {
                closeSocket();
                timer.shutdownNow();
                final String msg=result.replace('\r',' ').replace('\n',' ');
                main.post(() -> {
                    if (session!=this) return;
                    session=null;
                    screen=new Screen(false,msg,null,count,last);
                    stopForeground(STOP_FOREGROUND_REMOVE);
                    stopSelf(latestId);
                });
            }
        }
    }
}
