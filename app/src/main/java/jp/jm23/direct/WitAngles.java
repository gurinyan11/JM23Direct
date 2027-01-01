package jp.jm23.direct;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;

/** WT901C-TTL, standard binary output. One decoder per USB session. */
final class WitAngles {
    interface Sink { void accept(int x, int y, String frame); }
    static final class Decoder {
        private static final String HEX = "0123456789ABCDEF";
        private final byte[] frame = new byte[11];
        private int used;
        volatile int bad;
        private int word(int lo) { return (frame[lo]&255) | (frame[lo+1]<<8); }
        private String hex() {
            StringBuilder out=new StringBuilder(32);
            for (byte b:frame) {
                if(out.length()>0) out.append(' ');
                out.append(HEX.charAt((b&255)>>>4)).append(HEX.charAt(b&15));
            }
            return out.toString();
        }
        void feed(byte[] data, int n, Sink sink) {
            for (int i=0;i<n;i++) {
                if(used==0 && data[i]!=0x55) continue;
                frame[used++]=data[i];
                if(used!=frame.length) continue;
                int sum=0;
                for(int j=0;j<10;j++) sum+=frame[j];
                if((byte)sum==frame[10] && frame[1]>=0x50 && frame[1]<=0x5f) {
                    if(frame[1]==0x53) sink.accept(word(2),word(4),hex());
                    used=0;
                } else {
                    // A partial packet may already include the next header.
                    bad++;
                    int next=1;
                    while(next<11 && frame[next]!=0x55) next++;
                    used=11-next;
                    System.arraycopy(frame,next,frame,0,used);
                }
            }
        }
    }

    static final class Sample {
        final long time, epoch;
        final double x, y;
        final String hex;
        Sample(long time, long epoch, int x, int y, String hex) {
            this.time=time; this.epoch=epoch;
            this.x=x*180.0/32768; this.y=y*180.0/32768;
            this.hex=hex;
        }
    }

    // X forward, Y left, Z up. The panel uses right-side down and nose up as positive.
    static final class Zero {
        final double x,y;
        Zero(double x,double y) { this.x=x; this.y=y; }
        double roll(Sample s) {
            double r=s.x-x;
            return r>180?r-360:r< -180?r+360:r;
        }
        double pitch(Sample s) { return y-s.y; }
    }
    static final Zero RAW=new Zero(0,0);
    private final Deque<Sample> window=new ArrayDeque<>();
    int count;
    void clear() { window.clear(); count=0; }
    void add(Sample s) {
        count++;
        window.addLast(s);
        while(window.size()>600 || s.time-window.getFirst().time>30000) window.removeFirst();
    }
    Sample live(long now) {
        Sample s=window.peekLast();
        return s!=null && now-s.time<750 ? s : null;
    }
    Zero reference(long now) {
        if(live(now)==null) return null;
        Iterator<Sample> entries=window.descendingIterator();
        long last=window.getLast().time, end=last;
        double sx=0,sy=0,minX=180,maxX=-180,minY=180,maxY=-180;
        for(int i=0;i<10;i++) {
            if(!entries.hasNext()) return null;
            Sample s=entries.next();
            if(last-s.time>250) return null;
            last=s.time;
            sx+=s.x; sy+=s.y;
            minX=Math.min(minX,s.x); maxX=Math.max(maxX,s.x);
            minY=Math.min(minY,s.y); maxY=Math.max(maxY,s.y);
        }
        if(end-last<700 || maxX-minX>0.5 || maxY-minY>0.5) return null;
        return new Zero(sx/10,sy/10);
    }
    List<Sample> snapshot() { return new ArrayList<>(window); }

    static File write(File dir, List<Sample> data, Zero ref) throws IOException {
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("ログフォルダ作成失敗");
        String name=new SimpleDateFormat("yyyyMMdd_HHmmss_SSS",Locale.US).format(new Date());
        File dest=new File(dir,"JM23_"+name+"_TILT.csv");
        if(!dest.createNewFile()) throw new IOException("同名ログあり");
        try(Writer w=new BufferedWriter(new OutputStreamWriter(new FileOutputStream(dest),StandardCharsets.UTF_8))) {
            w.write("epoch_ms,elapsed_ms,x_deg,y_deg,zero_x_deg,zero_y_deg,roll_right_deg,pitch_up_deg,hex\r\n");
            for(Sample s:data) w.write(String.format(Locale.US,"%d,%d,%.5f,%.5f,%.5f,%.5f,%.5f,%.5f,%s\r\n",
                    s.epoch,s.time, s.x,s.y,ref.x,ref.y,ref.roll(s),ref.pitch(s),s.hex));
        }
        return dest;
    }
}
