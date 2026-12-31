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
        d[0]=0x61; d[2+23]=0x0b; d[2+24]=(byte)0xb8;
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
        List<String> tx=new ArrayList<>();
        public String ask(String c,int ms) throws IOException {
            tx.add(c);
            if(c.equals(fail))return "?\r";
            if(c.equals("ATZ"))return "ATZ\r\rELM327 v1.5\r";
            if(c.equals("ATE0"))return "ATE0\rOK\r";
            return c.equals("2100")?input:"OK\r";
        }
        public void status(String s,Ecu.Sample val) { if(val!=null)rx++; }
    }
    public static void main(String[] args)throws Exception {
        String h=compact(),raw=rows(h);
        Ecu.Sample s=Ecu.decode(raw);
        ok(s.rpm==800 && s.injection==3 && s.speed==58,"rpm / injection / speed");
        ok(s.map==52 && Math.round(s.load)==28,"MAP / load");
        ok(s.coolant==87 && s.intake==24 && Math.abs(s.battery-14.1)<.0001,"ECT / IAT / V");
        ok(s.columns().equals(Ecu.decode(h).columns()),"flat vs numbered / rollover F to 0");
        ok(Ecu.decode(raw.replace("2100\r\n","SEARCHING...\r")).rpm==800,"searching");
        reject(raw.replaceFirst("1:","2:"),"行抜け");
        reject(raw.replace("092","091"),"長さ不一致");
        reject(raw.substring(0,raw.length()-3),"長さ不一致");
        reject(raw+"BUFFER FULL\r","BUFFERFULL");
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
        File file;
        try (TrialLog log=new TrialLog(dir)){
            file=log.file;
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
            fake.fail="ATSH7E0";
            try {p.initialize(); throw new AssertionError("bad init");}
            catch(IOException expected) { ok(expected.getMessage().contains(fake.fail),"failed setup stops"); }
        }
        List<String> lines=Files.readAllLines(file.toPath());
        ok(lines.stream().allMatch(l->l.split(",",-1).length==14),"14 CSV fields");
        ok(lines.stream().anyMatch(l->l.contains(",RX,2100,")&&l.contains("\\r")&&l.endsWith(s.columns())),"CSV raw + values");
        ok(lines.stream().anyMatch(l->l.contains(",INVALID,2100,")),"CSV rejection");
        ok(lines.stream().anyMatch(l->l.contains(",RX_PARTIAL,2100,") && l.contains("BUFFER FULL") && l.contains("143/146") && l.endsWith(s.columns())),"partial log");
        File interrupted;
        try (TrialLog log=new TrialLog(dir)) {
            interrupted=log.file;
            log.event("START","test");
            Thread.currentThread().interrupt();
            log.event("STOP","手動停止");
        } finally {Thread.interrupted();}
        lines=Files.readAllLines(interrupted.toPath());
        ok(lines.size()==3 && lines.get(2).contains(",STOP,") && lines.get(2).contains("手動停止"),"STOP even with interrupt flag set");
        Files.delete(interrupted.toPath());
        Files.delete(file.toPath()); Files.delete(dir.toPath());
        System.out.println(n+" checks passed");
    }
}
