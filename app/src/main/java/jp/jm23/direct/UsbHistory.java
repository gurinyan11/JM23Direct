package jp.jm23.direct;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;

/** Bounded event history on the main thread. Never write files from a USB reader. */
final class UsbHistory {
    TrialLog session;
    WitAngles.Zero zero=WitAngles.RAW;
    private final ArrayDeque<String> rows=new ArrayDeque<>();
    private void append(String line) {
        if(rows.size()>=2000) rows.removeFirst();
        rows.addLast(line);
    }
    void event(int id,String type,String event,String info) {
        if(session!=null) session.usb(id,type,event,info);
        append(System.currentTimeMillis()+","+id+","+type+","+event+",,,,,,,\""+
                info.replace("\"","\"\"").replace('\n',' ').replace('\r',' ')+"\"");
    }
    void frame(int id,String type,SensorProfile.Event e) {
        if(session!=null) session.frame(id,type,e,zero);
        TpmsValueDecoder.Reading r=e.tire;
        if(r==null) return; // Tilt retains its own 30 s export.
        append(String.format(Locale.US,"%d,%d,%s,FRAME,%s,%s,%d,%.4f,%d,0x%02X,",
                e.epoch,id,type,e.hex,r.position,r.pressureRaw,r.pressureBar,r.temperatureC,r.flags));
    }
    List<String> snapshot() { return new ArrayList<>(rows); }
    static File write(File dir,List<String> rows) throws IOException {
        if(!dir.isDirectory() && !dir.mkdirs()) throw new IOException("ログフォルダ作成失敗");
        String now=new SimpleDateFormat("yyyyMMdd_HHmmss_SSS",Locale.US).format(new Date());
        File f=new File(dir,"JM23_"+now+"_USB.csv");
        if(!f.createNewFile()) throw new IOException("同名ログあり");
        try(Writer out=new BufferedWriter(new OutputStreamWriter(new FileOutputStream(f),StandardCharsets.UTF_8))) {
            out.write("epoch_ms,usb_id,profile,event,hex,position,pressure_raw,pressure_bar,temp_c,flags,detail\r\n");
            for(String row:rows) out.write(row+"\r\n");
        }
        return f;
    }
}
