package jp.jm23.direct;

import java.io.*;
import java.nio.file.*;
import java.util.*;

public class Bench {
    static int n=0;
    static void ok(boolean good, String what) {
        if(!good) throw new AssertionError(what);
        n++; System.out.println("PASS "+what);
    }
    static void reject(String data, String cause) throws Exception {
        try { Ecu.decode(data); throw new AssertionError("accepted "+cause); }
        catch (Ecu.Invalid x) { ok(x.getMessage().contains(cause),cause+" actual: "+x.getMessage()); }
    }
    static String compact() {
        // Synthetic 0x92-byte reply, including 61 00.
        byte[] d=new byte[146];
        d[0]=0x61; d[2+15]=2; d[2+23]=0x0b; d[2+24]=(byte)0xb8;
        d[2+34]=71; d[2+35]=0x0c; d[2+36]=(byte)0x80; d[2+40]=58;
        d[2+41]=52; d[2+42]=127; d[2+43]=64;
        d[2+97]=0x37; d[2+98]=0x14;
        StringBuilder hex=new StringBuilder();
        for(byte b:d) hex.append(String.format(Locale.US,"%02X",b&255));
        return hex.toString();
    }
    static String rows(String hex) {
        StringBuilder r=new StringBuilder("2100\r\n092\r");
        for(int i=0,k=0;i<hex.length();k++){
            int end=Math.min(i+(k==0?12:14),hex.length());
            r.append(Integer.toHexString(k%16)).append(": ").append(hex.substring(i,end)).append("\r");
            i=end;
        }
        return r.toString();
    }
    static class Fake implements Protocol.Port {
        String input=rows(compact()), fail="";
        int rx=0;
        long now=100, first;
        Reception last;
        public long nowMs() { return now; }
        public long firstByteMs() { return first; }
        List<String> tx=new ArrayList<>();
        public String ask(String c,int ms) throws IOException {
            tx.add(c); first=now+30; now+=180;
            if(c.equals(fail))return "?\r";
            if(c.equals("ATZ"))return "ATZ\r\rELM327 v1.5\r";
            if(c.equals("ATE0"))return "ATE0\rOK\r";
            return c.equals("2100")?input:"OK\r";
        }
        public void status(String s,Reception val) { last=val; rx=val.count(); }
    }
    public static void main(String[] args)throws Exception {
        String h=compact(),raw=rows(h);
        Ecu.Sample s=Ecu.decode(raw);
        ok(s.control1==2,"control 1 at data[15]");
        ok(s.rpm==800 && s.injection==3 && s.speed==58,"rpm / injection / speed");
        ok(s.map==52 && Math.round(s.load)==28,"MAP / load");
        ok(s.coolant==87 && s.intake==24 && Math.abs(s.battery-14.1)<.0001,"ECT / IAT / V");
        ok(s.columns().equals(Ecu.decode(h).columns()),"flat vs numbered / rollover F to 0");
        ok(Ecu.decode(raw.replace("2100\r\n","SEARCHING...\r")).rpm==800,"searching");
        reject(raw.replaceFirst("1:","2:"),"行抜け");
        reject(raw.replace("092","091"),"長さ不一致");
        reject(rows(h.substring(0,290)).replace("092","091"),"長さ不一致");
        reject(raw.substring(0,raw.length()-3),"長さ不一致");
        String full=raw+"BUFFER FULL\r\r";
        Ecu.Sample flagged=Ecu.decode(full);
        ok(flagged.overflow && !flagged.partial && !flagged.halfByte && flagged.receivedBytes==146 &&
                flagged.columns().equals(s.columns()) && flagged.event().equals("RX_FULL_WARN") &&
                flagged.status().contains("BUFFER FULL"),"complete payload with terminal warning");
        reject(h+"\rBUFFER FULL\r","BUFFERFULL");
        reject("092\r"+h+"\rBUFFER FULL\r","BUFFERFULL");
        reject(full.replace("092","091"),"BUFFERFULL");
        reject(full.replace("092\r",""),"応答長なし");
        reject(full.replaceFirst("1:","2:"),"行抜け");
        reject(full.replaceFirst("6100","6200"),"61 00 なし");
        reject(full.replaceFirst("1: 00","1: "),"途中の行");
        reject(full.replaceFirst("1: 00","1: XX"),"16進形式");
        reject(rows(h+"0")+"BUFFER FULL\r","BUFFERFULL");
        reject(full+"NO DATA\r","BUFFERFULL");
        reject(rows(h.substring(0,74)+"FFFF"+h.substring(78))+"BUFFER FULL\r","範囲外");
        ok(!Reception.EMPTY.next(null,100,40).holding,"cannot hold before first good sample");
        Reception old=Reception.EMPTY.next(flagged,100,40);
        Reception held=old.next(null,500,70).next(null,2200,90);
        ok(held.holding && held.sample==flagged && held.last==100 && held.count()==1 &&
                held.invalid==2 && held.fresh(2599) && !held.fresh(2600),"held value expires at 2.5 s");
        ok(held.next(null,2600,80).sample==null,"invalid cannot extend hold");
        ok(!held.next(s,2300,20).holding,"valid update ends hold");
        reject("NO DATA\r","NODATA");
        reject("7F 21 12","拒否");
        reject(h.substring(0,200),"不足");
        reject("6200"+h.substring(4),"61 00 なし");
        reject(h.substring(0,74)+"FFFF"+h.substring(78),"範囲外");
        reject(raw.replace("092",""),"応答長なし");
        reject(h+"F","16進形式エラー");
        String clipped=rows(h.substring(0,288))+"BUFFER FULL\r\r";
        String odd=rows(h.substring(0,287))+"BUFFER FULL\r";
        ok(!s.partial && s.receivedBytes==146 && s.status().contains("完全受信"),"complete status");
        Ecu.Sample a=Ecu.decode(clipped), b=Ecu.decode(odd);
        ok(a.partial && !a.halfByte && a.receivedBytes==144 && a.columns().equals(s.columns()),"144 bytes, partial");
        Reception moving=Reception.EMPTY.next(a,100,40);
        ok(moving.fresh(2599) && moving.sample.speed==s.speed && !moving.fresh(2600),
                "partial speed expires at the same deadline as complete speed");
        ok(b.partial && b.halfByte && b.receivedBytes==143 && b.columns().equals(s.columns()),"143 bytes plus 1 nibble, partial");
        ok(b.status().contains("部分受信") && b.detail().contains("143/146"),"partial status");
        for(int digits=202;digits<292;digits++){
            Ecu.Sample value=Ecu.decode(rows(h.substring(0,digits))+"BUFFER FULL\r");
            if (!value.partial || value.receivedBytes!=digits/2 || !value.columns().equals(s.columns()))
                throw new AssertionError("bad clip "+digits);
        }
        ok(true,"90 clipping boundaries without padding");
        reject(rows(h.substring(0,201))+"BUFFER FULL\r","不足");
        reject(rows(h.substring(0,200))+"BUFFER FULL\r","不足");
        reject(odd.replaceFirst("1:","2:"),"行抜け");
        reject(odd.replaceFirst("1: 00","1: "),"途中の行");
        reject(odd.replaceFirst("1: 00","1: G0"),"16進形式");
        reject(odd.replaceFirst("6100","6200"),"61 00 なし");
        reject(odd.replaceFirst("092","091"),"BUFFERFULL");
        reject(odd.replace("BUFFER FULL",""),"16進形式");
        reject(clipped.replace("BUFFER FULL",""),"長さ不一致");
        reject(odd+"NO DATA\r","16進形式");
        reject(h.substring(0,288)+"\rBUFFER FULL\r","BUFFERFULL");
        reject(rows(h.substring(0,74)+"FFFF"+h.substring(78,288))+"BUFFER FULL\r","範囲外");
        Fake fake=new Fake();
        File dir=Files.createTempDirectory("jm23-test-").toFile();
        TrialLog capture=new TrialLog(dir,fake::nowMs,"test");
        try (TrialLog log=capture){
            Protocol p=new Protocol(fake,log);
            p.initialize();
            ok(fake.tx.equals(Arrays.asList("ATZ","ATE0","ATL0","ATS0","ATH0","ATTP6","ATCAF1","ATCFC1","ATAL","ATSH7E0","ATCRA7E8")),"ELM initialization");
            ok(p.read() && fake.rx==1,"first complete response");
            fake.input="NO DATA\r";
            ok(!p.read() && fake.rx==1,"invalid never counted");
            fake.input=raw;
            ok(p.read() && fake.rx==2,"recovery");
            fake.input=odd;
            ok(p.read() && fake.rx==3,"partial increments valid count");
            fake.input=raw;
            ok(p.read() && fake.rx==4,"complete after partial");
            fake.input=full;
            ok(p.read() && fake.rx==5 && fake.last.clean==3 && fake.last.partial==1 &&
                    fake.last.warned==1 && fake.last.invalid==1,"warning uses normal success path");
            fake.fail="ATSH7E0";
            try {p.initialize(); throw new AssertionError("bad init");}
            catch(IOException expected) { ok(expected.getMessage().contains(fake.fail),"failed setup stops"); }
        }
        File file=capture.file;
        List<String> lines=Files.readAllLines(file.toPath());
        ok(lines.stream().allMatch(l->l.split(",",-1).length==34),"34 CSV fields");
        lines.replaceAll(l->String.join(",",Arrays.copyOf(l.split(",",-1),17)));
        ok(lines.stream().allMatch(l->l.split(",",-1).length==17),"original ECU prefix");
        ok(lines.stream().anyMatch(l->l.contains(",RX,2100,")&&l.contains("\\r")&&l.contains(","+s.columns()+",")),"CSV raw + values");
        ok(lines.stream().anyMatch(l->l.contains(",INVALID,2100,")),"CSV rejection");
        ok(lines.stream().anyMatch(l->l.contains(",RX_PARTIAL,2100,") && l.contains("BUFFER FULL") && l.contains("143/146") && l.contains(","+s.columns()+",")),"partial log");
        ok(lines.stream().anyMatch(l->l.contains(",RX_FULL_WARN,2100,") &&
                l.contains("146/146") && l.endsWith(s.columns()+",30,150,180")),"warning timing and data");
        ok(lines.stream().anyMatch(l->l.contains(",INVALID,2100,") &&
                l.endsWith(",,,,,,,,,30,150,")),"no stale CSV values");
        ok(lines.stream().anyMatch(l->l.contains(",RX,2100,") &&
                l.endsWith(s.columns()+",30,150,360")),"valid interval includes invalid exchange");
        TrialLog test=new TrialLog(dir,fake::nowMs,"test");
        try (TrialLog log=test) {
            log.event("START","test");
            Thread.currentThread().interrupt();
            log.event("STOP","手動停止");
        } finally {Thread.interrupted();}
        File interrupted=test.file;
        lines=Files.readAllLines(interrupted.toPath());
        ok(lines.size()==5 && lines.get(3).contains(",STOP,") && lines.get(3).contains("手動停止") && lines.get(4).contains(",SESSION_END,"),"STOP even with interrupt flag set");
        Files.delete(interrupted.toPath());
        Files.delete(file.toPath()); Files.delete(dir.toPath());
        System.out.println(n+" checks passed");
    }
}
