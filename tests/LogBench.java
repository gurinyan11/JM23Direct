package jp.jm23.direct;

import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;

public class LogBench {
    static void check(boolean ok){ if(!ok)throw new AssertionError(); }
    static String[] split(String s) {
        String[] v=s.split(",",-1);
        check(v.length==34);return v;
    }
    static byte[] copy(File f,long length)throws Exception {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        try(InputStream in=new FileInputStream(f)){TrialLog.copy(in,out,length);}
        return out.toByteArray();
    }
    public static void main(String[] args)throws Exception {
        File dir=Files.createTempDirectory("jm23-log-").toFile();
        AtomicLong clock=new AtomicLong(9000);
        UsbHistory usb=new UsbHistory();
        TrialLog a=new TrialLog(dir,clock::get,"CONNECT");
        usb.session=a;
        try(TrialLog log=a) {
            byte[] angle=SensorBench.hex("55 53 BE FF A9 FF 6F 12 12 47 E7");
            SensorProfile.Probe tilt=new SensorProfile.Probe(SensorProfile.tilt(new WitAngles()),
                    e->usb.frame(10,"WT901C",e));
            SensorProfile.Probe tire=new SensorProfile.Probe(SensorProfile.tpms(new Tires()),
                    e->usb.frame(11,"TPMS",e));
            Bench.Fake fake=new Bench.Fake();
            Protocol ecu=new Protocol(fake,log);
            usb.event(10,"WT901C","LOCK","9600");
            SensorBench.send(tilt,angle,clock.addAndGet(100));
            SensorBench.send(tilt,angle,clock.addAndGet(100));
            ecu.read();
            usb.zero=new WitAngles.Zero(.5,-.5);
            SensorBench.send(tilt,angle,clock.addAndGet(100));
            SensorBench.send(tire,SensorBench.flags(0),clock.addAndGet(50));
            fake.input="NO DATA\r";ecu.read();
            log.event("STOP","失敗");
            SensorBench.send(tire,SensorBench.flags(16),clock.addAndGet(2000));
            log.event("START","retry");
            for(int i=0;i<200 && log.file==null;i++)Thread.sleep(10);
            check(log.file!=null && TrialLog.recording(log.file));
            long limit=TrialLog.exportLength(log.file);
            log.event("AFTER_COPY","test");
            String before=new String(copy(log.file,limit),StandardCharsets.UTF_8);
            check(before.endsWith("\r\n") && before.contains(",START,") && !before.contains("AFTER_COPY"));
            Thread sender=new Thread(()->{
                for(int i=0;i<120;i++)log.event("PING","concurrent");
            });
            sender.start();
            for(int i=0;i<400;i++)SensorBench.send(tilt,angle,clock.addAndGet(100));
            sender.join();
            usb.event(10,"WT901C","CLOSE","取り外し");
            log.mark("SYSTEM","ACC_OFF","com.fyt.boot.ACCOFF");
            log.finish("ACC OFF");
            log.event("LATE","late callback");
        }
        check(!TrialLog.recording(a.file) && a.lost==0);
        List<String> rows=Files.readAllLines(a.file.toPath());
        check(rows.get(0).equals("\ufeff"+TrialLog.HEADER));
        int angles=0,tires=0,pings=0;
        for(int i=1;i<rows.size();i++) {
            String[] v=split(rows.get(i));
            check(Integer.parseInt(v[19])==i && !v[1].equals("LATE"));
            if(v[1].equals("PING"))pings++;
            if(v[1].equals("RX"))check(v[33].equals("2") && v[6].equals("52"));
            if(v[1].equals("INVALID"))check(v[6].isEmpty() && v[33].isEmpty());
            if(v[1].equals("FRAME")) {
                check(v[6].isEmpty() && !v[21].isEmpty());
                if(v[17].equals("WT901C")) {
                    angles++;
                    if(angles==1)check(v[18].equals("100"));
                    check(v[29].equals(angles<=2?"0.00000":"0.50000"));
                    check(v[20].equals("10") && v[22].isEmpty() && !v[32].isEmpty());
                } else {
                    tires++;
                    check(v[17].equals("TPMS") && v[22].equals("FL") && v[24].equals("1.6168"));
                    check(v[26].equals(tires==1?"0x00":"0x10") && v[27].isEmpty());
                }
            }
        }
        check(angles==403 && tires==2 && pings==120 && dir.list().length==1);
        check(rows.get(rows.size()-1).contains(",SESSION_END,") && rows.get(rows.size()-2).contains(",ACC_OFF,"));
        TrialLog b=new TrialLog(dir,clock::get,"RESUME");
        b.mark("SYSTEM","RESUME","SCREEN_ON"); b.finish("全切断");b.close();
        check(!b.file.equals(a.file) && dir.list().length==2);
        TrialLog failure=new TrialLog(b.file,clock::get,"write failure");
        try {failure.close();throw new AssertionError();}
        catch(IOException expected){check(failure.error!=null);}
        check(Files.readAllLines(b.file.toPath()).size()==4);
        Files.delete(a.file.toPath());Files.delete(b.file.toPath());Files.delete(dir.toPath());
        System.out.println("PASS unified session, concurrent sources, calibration, live export, retry, ACC, error isolation");
    }
}
