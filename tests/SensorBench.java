package jp.jm23.direct;

import java.util.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

public class SensorBench {
    static byte[] hex(String s) {
        String[] words=s.trim().split(" +");
        byte[] out=new byte[words.length];
        for(int i=0;i<words.length;i++) out[i]=(byte)Integer.parseInt(words[i],16);
        return out;
    }
    static void check(boolean ok){if(!ok) throw new AssertionError();}
    static void send(SensorProfile.Probe p,byte[] data,long time) {
        p.feed(data,data.length,time,5000+time);
    }
    static byte[] flags(int flags) {
        byte[] b=hex("55 AA 08 00 2F 4E 00 96");
        b[6]=(byte)flags; b[7]^=b[6];return b;
    }
    public static void main(String[] args)throws Exception {
        for(int k=0;k<=16;k++) {
            Tires tires=new Tires();
            WitAngles angles=new WitAngles();
            UsbHistory log=new UsbHistory();
            SensorProfile.Probe tp=new SensorProfile.Probe(SensorProfile.tpms(tires),e->{
                e.deliver.run();log.frame(2,"TPMS",e);
            });
            SensorProfile.Probe wt=new SensorProfile.Probe(SensorProfile.tilt(angles),e->e.deliver.run());
            byte[] a=hex("55 53 BE FF A9 FF 6F 12 12 47 E7");
            send(tp,a,0);send(tp,a,10);
            send(tp,hex("55 AA 08 00 2F 4E 00 97 55 AA 08 02 2F 4E 00 94"),20);
            check(!tp.confirmed() && tp.decoder.rejected()==2);
            byte[] two=hex("55 AA 08 00 2F 4E 00 96 55 AA 08 01 32 41 00 85");
            send(wt,two,30);send(wt,two,40);
            send(wt,a,100);check(!wt.confirmed() && angles.count==0);
            send(wt,a,200);check(wt.confirmed() && angles.count==2 && angles.live(950)==null);
            send(tp,Arrays.copyOf(two,k),100);
            if(k<16) check(!tp.confirmed() && tires.reports==0);
            send(tp,Arrays.copyOfRange(two,k,16),200);
            check(tp.confirmed() && tires.reports==2);
            send(tp,hex("55 AA 08 10 3A 40 00 9D 55 AA 08 11 38 3F 00 E1 55 AA 08 05 49 53 00 E8"),350);
            check(tires.reports==4 && tires.spares==1);
            for(int i=0;i<4;i++) check(Tires.POS[i].equals(tires.current(i,400).value.position));
            check("1.62".equals(tires.current(0,400).pressure) && "28".equals(tires.current(0,400).temp));
            check(tires.current(1,8200)==null && tires.current(2,8200)!=null);
            send(tp,flags(0x20),8300);check(tires.wheels[0].pressure==null && tires.wheels[0].temp==null);
            send(tp,flags(0x10),8400);check("LOW BAT".equals(tires.wheels[0].status(false)));
            send(tp,flags(8),8500);check("LEAK".equals(tires.wheels[0].status(false)));
            check(log.snapshot().size()==8);
            log.event(2,"TPMS","LOCK","19200 bps");
            for(String line:log.snapshot()) check(line.split(",",-1).length==11);
            tires.clear();check(tires.wheels[0]==null && angles.count==2);
        }
        System.out.println("PASS USB profiles, 17 split points, cross-feed, flags, report expiry and SP");
        if(args.length==2) replay(args);
    }
    // Optional replay of JM23TPMS ver11 and JM23 Direct tilt exports.
    static void replay(String[] args)throws Exception {
        Tires tires=new Tires();
        WitAngles angles=new WitAngles();
        List<TpmsValueDecoder.Reading> actual=new ArrayList<>();
        List<String[]> expected=new ArrayList<>();
        SensorProfile.Probe tp=new SensorProfile.Probe(SensorProfile.tpms(tires),e->{
            e.deliver.run();actual.add(e.tire);
        });
        for(String row:Files.readAllLines(Paths.get(args[0]),StandardCharsets.ISO_8859_1)) {
            if(!row.contains(",\"USB_FRAME\","))continue;
            String[] f=row.replace("\"","").split(",");
            expected.add(f);
            send(tp,hex(f[2]),expected.size());
        }
        check(actual.size()==expected.size() && tp.confirmed());
        for(int i=0;i<actual.size();i++){
            String[] f=expected.get(i);
            TpmsValueDecoder.Reading r=actual.get(i);
            check(f[3].equals(r.position) && Integer.parseInt(f[4])==r.pressureRaw &&
                    Math.abs(Double.parseDouble(f[5])-r.pressureBar)<.000051 &&
                    Integer.parseInt(f[6])==r.temperatureC && Integer.decode(f[7])==r.flags);
        }
        expected.clear();
        SensorProfile.Probe wt=new SensorProfile.Probe(SensorProfile.tilt(angles),e->{
            e.deliver.run();
            String[] f=expected.get(angles.count-1);
            WitAngles.Sample s=angles.snapshot().get(angles.snapshot().size()-1);
            check(Math.abs(s.x-Double.parseDouble(f[2]))<.000006 && Math.abs(s.y-Double.parseDouble(f[3]))<.000006);
        });
        for(String row:Files.readAllLines(Paths.get(args[1]))) {
            if(row.contains("epoch_ms"))continue;
            String[] f=row.split(",");
            expected.add(f);send(wt,hex(f[8]),Long.parseLong(f[1]));
        }
        check(wt.confirmed() && angles.count==expected.size());
        System.out.println("PASS replay TPMS="+actual.size()+" four="+tires.reports+" spare="+tires.spares+" angles="+angles.count);
    }
}
