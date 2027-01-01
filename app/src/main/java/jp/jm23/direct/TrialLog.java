package jp.jm23.direct;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.LongSupplier;

/** One append-only file per global connection. Only the writer touches its stream.
 * A Bluetooth retry retains the original object, even during a rapid stop/start. */
final class TrialLog implements Closeable {
    static final String HEADER="epoch_ms,event,command,elapsed_ms,reply,detail,map_kPa,load_pct,coolant_C,intake_C,battery_V,rpm,speed_kmh,injection_ms,first_byte_ms,read_ms,valid_gap_ms"
            +",source,session_ms,seq,usb_id,hex,position,pressure_raw,pressure_bar,temp_c,flags,x_deg,y_deg,zero_x_deg,zero_y_deg,roll_right_deg,pitch_up_deg,control1";
    private static final int WIDTH=HEADER.split(",").length;
    private static final ConcurrentMap<File,TrialLog> OPEN=new ConcurrentHashMap<>();
    private static final long RESERVE=64L*1024*1024;
    private final File dir;
    private final LongSupplier clock;
    private final long origin,started;
    private final Thread writer;
    private final BlockingQueue<Row> queue=new LinkedBlockingQueue<>(2050);
    private final Row end=()->null;
    private interface Row { String csv(); }
    private boolean stopping,done;
    private long accepted,flushed,length,pendingLoss;
    volatile long lost;
    volatile String error;
    volatile File file;

    private final Runnable closed;
    TrialLog(File dir,LongSupplier clock,String detail) {
        this(dir,clock,detail,()->{});
    }
    TrialLog(File dir,LongSupplier clock,String detail,Runnable closed) {
        this.closed=closed;
        this.dir=dir;this.clock=clock;
        origin=clock.getAsLong();started=System.currentTimeMillis();
        mark("SYSTEM","SESSION_START",detail);
        writer=new Thread(this::writeLoop,"jm23-session-csv");
        writer.start();
    }
    private static String field(String raw) {
        String s=raw.replace("\r","\\r").replace("\n","\\n").replace("\"","\"\"");
        if(!s.isEmpty() && "=+-@\t".indexOf(s.charAt(0))>=0) s="'"+s;
        return "\""+s+"\"";
    }
    private static String dec(double n){return String.format(Locale.US,"%.5f",n);}
    private static String[] columns(long epoch,String type,String event,long time,long seq) {
        String[] v=new String[WIDTH]; Arrays.fill(v,"");
        v[0]=Long.toString(epoch);v[1]=event;v[17]=type;
        v[18]=Long.toString(time);v[19]=Long.toString(seq);
        return v;
    }
    private interface Fill { void set(String[] values); }
    private void enqueue(long epoch,long t,String type,String event,Fill fill) {
        long seq=++accepted;
        queue.add(()->{
            String[] values=columns(epoch,type,event,t-origin,seq);
            fill.set(values);
            return String.join(",",values);
        });
    }
    private void reportLoss() {
        if(pendingLoss==0)return;
        long n=pendingLoss;pendingLoss=0;
        enqueue(System.currentTimeMillis(),clock.getAsLong(),"SYSTEM","DROPPED",v->v[5]=field("rows="+n));
    }
    private synchronized void post(long epoch,long time,String source,String event,Fill fill) {
        if(stopping || done || error!=null)return;
        // Reserve space for a loss report, final row and termination sentinel.
        if(queue.remainingCapacity()<=4) { pendingLoss++;lost++;return; }
        reportLoss();
        enqueue(epoch,time,source,event,fill);
    }
    void mark(String source,String event,String detail) {
        post(System.currentTimeMillis(),clock.getAsLong(),source,event,v->v[5]=field(detail));
    }
    void event(String event,String detail) { mark("ECU",event,detail); }
    void add(String event,String cmd,long elapsed,String reply,String detail,Ecu.Sample s) {
        add(event,cmd,elapsed,reply,detail,s,-1,-1);
    }
    void add(String event,String cmd,long elapsed,String reply,String detail,Ecu.Sample s,long first,long gap) {
        post(System.currentTimeMillis(),clock.getAsLong(),"ECU",event,v->{
            v[2]=cmd;v[3]=Long.toString(elapsed);v[4]=field(reply);v[5]=field(detail);
            if(s!=null){
                System.arraycopy(s.columns().split(","),0,v,6,8);
                v[33]=Integer.toString(s.control1);
            }
            if(first>=0){v[14]=Long.toString(first);v[15]=Long.toString(elapsed-first);}
            if(gap>=0)v[16]=Long.toString(gap);
        });
    }
    void usb(int id,String label,String event,String detail) {
        post(System.currentTimeMillis(),clock.getAsLong(),label.isEmpty()?"USB":label,event,v->{
            if(id>=0)v[20]=Integer.toString(id);
            v[5]=field(detail);
        });
    }
    void frame(int id,String label,SensorProfile.Event e,WitAngles.Zero zero) {
        post(e.epoch,e.time,label,"FRAME",v->{
            v[20]=Integer.toString(id);v[21]=e.hex;
            TpmsValueDecoder.Reading r=e.tire;
            if(r!=null) {
                v[22]=r.position;v[23]=Integer.toString(r.pressureRaw);
                v[24]=String.format(Locale.US,"%.4f",r.pressureBar);
                v[25]=Integer.toString(r.temperatureC);v[26]=String.format(Locale.US,"0x%02X",r.flags);
            }
            WitAngles.Sample a=e.angle;
            if(a!=null) {
                v[27]=dec(a.x);v[28]=dec(a.y);v[29]=dec(zero.x);v[30]=dec(zero.y);
                v[31]=dec(zero.roll(a));v[32]=dec(zero.pitch(a));
            }
        });
    }
    synchronized void finish(String reason) {
        if(stopping || done)return;
        stopping=true;
        reportLoss();
        enqueue(System.currentTimeMillis(),clock.getAsLong(),"SYSTEM","SESSION_END",v->v[5]=field(reason));
        queue.add(end);
    }
    // Blocking close is for host tests. Android calls finish() from the service.
    public void close() throws IOException {
        finish("close");
        boolean interrupted=false;
        while(writer.isAlive()) {
            try { writer.join(); } catch(InterruptedException e) { interrupted=true; }
        }
        if(interrupted)Thread.currentThread().interrupt();
        if(error!=null)throw new IOException(error);
    }
    private File create() throws IOException {
        if(!dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory())throw new IOException("ログフォルダ作成失敗");
        checkSpace();
        String stamp=new SimpleDateFormat("yyyyMMdd_HHmmss_SSS",Locale.US).format(new Date(started));
        for(int i=0;i<1000;i++) {
            File f=new File(dir,"JM23_"+stamp+(i==0?"":"_"+i)+"_SESSION.csv");
            if(f.exists() || OPEN.putIfAbsent(f,this)!=null)continue;
            try {
                if(f.createNewFile()) {file=f;return f;}
            } finally { if(file==null)OPEN.remove(f,this); }
        }
        throw new IOException("同名ログあり");
    }
    private void checkSpace() throws IOException {
        if(dir.getUsableSpace()<RESERVE)throw new IOException("空き容量64 MiB未満");
    }
    private void writeLoop() {
        try(FileOutputStream stream=new FileOutputStream(create(),true);
            BufferedWriter out=new BufferedWriter(new OutputStreamWriter(stream,StandardCharsets.UTF_8))) {
            out.write("\ufeff"+HEADER+"\r\n");
            long count=0,flushAt=System.nanoTime(),syncAt=System.nanoTime()+5000000000L;
            for(;;) {
                Row row=queue.poll(250,TimeUnit.MILLISECONDS);
                if(row!=null && row!=end) { out.write(row.csv());out.write("\r\n");count++; }
                long now=System.nanoTime();
                boolean sync=row==end || now>=syncAt;
                if(sync || now>=flushAt) {
                    out.flush();
                    if(sync) {
                        stream.getFD().sync();
                        if(row!=end)checkSpace();
                        syncAt=now+5000000000L;
                    }
                    long bytes=file.length();
                    synchronized(this) {length=bytes;flushed=count;notifyAll();}
                    flushAt=now+1000000000L;
                }
                if(row==end)break;
            }
        } catch(Exception e) {
            error=e.getMessage()==null?e.getClass().getSimpleName():e.getMessage();
        } finally {
            synchronized(this) {done=true;queue.clear();notifyAll();}
            if(file!=null && OPEN.remove(file,this))closed.run();
        }
    }
    static void copy(InputStream in,OutputStream out,long limit) throws IOException {
        byte[] buffer=new byte[16384];
        while(limit>0) {
            int n=in.read(buffer,0,(int)Math.min(buffer.length,limit));
            if(n<=0)throw new EOFException("ログの読み込みが途中で終了しました");
            out.write(buffer,0,n);
            limit-=n;
        }
    }
    static boolean recording(File f){return OPEN.containsKey(f);}
    // The copy stops at a complete, flushed CSV row, even if capture continues.
    static long exportLength(File f) throws IOException,InterruptedException {
        TrialLog log=OPEN.get(f);
        if(log==null)return f.length();
        synchronized(log) {
            long target=log.accepted,deadline=System.nanoTime()+10000000000L;
            while(!log.done && log.flushed<target) {
                long remaining=deadline-System.nanoTime();
                if(remaining<=0)throw new IOException("ログ書き込み待ち時間超過");
                TimeUnit.NANOSECONDS.timedWait(log,remaining);
            }
            if(log.error!=null)throw new IOException(log.error);
            return log.length;
        }
    }
}
