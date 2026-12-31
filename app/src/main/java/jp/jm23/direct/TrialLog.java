package jp.jm23.direct;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;

final class TrialLog implements Closeable {
    private static final String HEADER = "epoch_ms,event,command,elapsed_ms,reply,detail,map_kPa,load_pct,coolant_C,intake_C,battery_V,rpm,speed_kmh,injection_ms,first_byte_ms,read_ms,valid_gap_ms";
    private final FileOutputStream stream;
    // The session owns its stream exclusively. Avoid interruptible FileChannel
    // positioning during shutdown; count bytes after successful writes.
    private long bytesWritten;
    final File file;
    TrialLog(File dir) throws IOException {
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("ログフォルダ作成失敗");
        String time = new SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(new Date());
        file = new File(dir, "JM23_"+time+".csv");
        if (!file.createNewFile()) throw new IOException("同名ログあり");
        stream = new FileOutputStream(file, true);
        write("\ufeff"+HEADER);
    }
    private static String field(String raw) {
        String s = raw.replace("\r","\\r").replace("\n","\\n").replace("\"","\"\"");
        if (!s.isEmpty() && "=+-@\t".indexOf(s.charAt(0)) >= 0) s = "'" + s;
        return "\"" + s + "\"";
    }
    private void write(String row) throws IOException {
        byte[] bytes=(row+"\r\n").getBytes(StandardCharsets.UTF_8);
        stream.write(bytes);
        bytesWritten+=bytes.length;
    }
    void event(String event, String note) throws IOException {
        add(event, "", 0, "", note, null);
    }
    void add(String event, String command, long elapsed, String reply, String note, Ecu.Sample s)
            throws IOException {
        add(event,command,elapsed,reply,note,s,-1,-1);
    }
    void add(String event, String command, long elapsed, String reply, String note,
             Ecu.Sample s, long first, long gap) throws IOException {
        if (bytesWritten > 12*1024*1024 && !"STOP".equals(event) && !"ERROR".equals(event))
            throw new IOException("CSV上限 12 MB・再接続で次の記録");
        write(System.currentTimeMillis()+","+event+","+command+","+elapsed+","+field(reply)+","+
                field(note)+","+(s==null ? ",,,,,,," : s.columns())+","+
                (first<0 ? "," : first+","+(elapsed-first))+","+(gap<0 ? "" : gap));
    }
    public void close() throws IOException { stream.close(); }
}
