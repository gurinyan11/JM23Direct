package jp.jm23.direct;

import java.io.File;
import java.nio.file.Files;
import java.util.List;

public final class TiltBench {
    private static final String STILL="55 53 BE FF A9 FF 6F 12 12 47 E7";
    private static final String MOVE="55 53 28 E1 D4 C7 D8 7D 12 47 FA";
    private static final String CYCLE="55 51 11 00 F2 FF 0A 08 15 0C DB "+
            "55 52 00 00 01 00 00 00 15 0C C9 "+STILL+" 55 54 3C 08 61 11 FA EF 00 00 48";
    private static void check(boolean ok) { if(!ok) throw new AssertionError(); }
    private static void near(double a,double b) { check(Math.abs(a-b)<0.00001); }
    private static byte[] bytes(String hex) {
        String[] parts=hex.split(" ");
        byte[] out=new byte[parts.length];
        for(int i=0;i<out.length;i++) out[i]=(byte)Integer.parseInt(parts[i],16);
        return out;
    }
    private static final class Replay implements WitAngles.Sink {
        final WitAngles angles=new WitAngles();
        final WitAngles.Decoder decoder=new WitAngles.Decoder();
        long time;
        @Override public void accept(int x,int y,String frame) {
            angles.add(new WitAngles.Sample(time,100000+time,x,y,frame));
            time+=100;
        }
        void run(String hex,int stride) {
            byte[] data=bytes(hex);
            for(int start=0;start<data.length;start+=stride) {
                int n=Math.min(stride,data.length-start);
                byte[] piece=new byte[n];
                System.arraycopy(data,start,piece,0,n);
                decoder.feed(piece,n,this);
            }
        }
    }
    public static void main(String[] args) throws Exception {
        for(int step=1;step<=64;step++) {
            Replay r=new Replay();
            r.run("22 0C D8 "+CYCLE+" "+MOVE,step);
            check(r.angles.count==2 && r.decoder.bad==0);
            WitAngles.Sample s=r.angles.snapshot().get(0);
            check(s.hex.equals(STILL));
            near(s.x,-0.3625488); near(s.y,-0.477905);
            WitAngles.Sample move=r.angles.live(100);
            near(WitAngles.RAW.roll(move),-43.37402);
            near(WitAngles.RAW.pitch(move),78.991699);
        }
        Replay r=new Replay();
        r.run("55 53 31 00 00 00 00 00 00 00 02 55 53 01 02 "+STILL,3);
        check(r.decoder.bad==2 && r.angles.count==1);
        check(r.angles.reference(0)==null);
        r.angles.clear(); r.time=0;
        r.run("55 53 BF FF A9 FF 6F 12 12 47 E8",11);
        for(int i=1;i<17;i++) r.run(CYCLE,32);
        check(r.angles.count==17 && r.decoder.bad==2);
        WitAngles.Zero zero=r.angles.reference(1600);
        near(zero.x,-0.362549); near(zero.y,-0.477905);
        near(zero.roll(r.angles.live(2349)),0);
        near(zero.pitch(r.angles.live(2349)),0);
        check(r.angles.live(2350)==null && r.angles.reference(2350)==null);
        r.run(MOVE,5);
        check(r.angles.reference(1700)==null);
        for(int i=0;i<350;i++) r.run(CYCLE,34);
        check(r.angles.snapshot().size()==301);
        File dir=Files.createTempDirectory("tilt-test").toFile();
        File file=WitAngles.write(dir,r.angles.snapshot(),zero);
        List<String> lines=Files.readAllLines(file.toPath());
        check(lines.size()==302 && lines.get(1).endsWith(STILL) && lines.get(1).split(",").length==9);
        check(file.delete() && dir.delete());
        r.angles.clear();
        check(r.angles.live(r.time)==null && r.angles.count==0);
        System.out.println("PASS WT901C 64 stream splits, checksum, recovery, sign, zero, expiry and CSV");
    }
}
