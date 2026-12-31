package jp.jm23.direct;

import java.io.IOException;
import java.util.Locale;

final class Protocol {
    interface Port {
        String ask(String command, int timeoutMs) throws IOException;
        default boolean stopping() { return false; }
        long nowMs();
        default long firstByteMs() { return -1; }
        void status(String text, Reception rx);
    }
    // TP6 selects this session's CAN protocol without writing the adapter default.
    static final String[] SETUP = {"ATZ","ATE0","ATL0","ATS0","ATH0","ATTP6",
            "ATCAF1","ATCFC1","ATAL","ATSH7E0","ATCRA7E8"};
    private final Port port;
    private final TrialLog log;
    private long start, elapsed, finished;
    private Reception rx=Reception.EMPTY;
    Protocol(Port port, TrialLog log) { this.port=port; this.log=log; }
    private String exchange(String cmd, int ms) throws IOException {
        start = port.nowMs();
        try {
            String s = port.ask(cmd, ms);
            finished = port.nowMs();
            elapsed = finished-start;
            return s;
        } catch (IOException e) {
            if (!port.stopping()) log.add("IO_ERROR", cmd, port.nowMs()-start, "", e.toString(), null);
            throw e;
        }
    }
    void initialize() throws IOException {
        for (String cmd : SETUP) {
            port.status("ELM 初期化  /  " + cmd, rx);
            String s = exchange(cmd, cmd.equals("ATZ") ? 4500 : 2200);
            String token = s.replaceAll("\\s","").toUpperCase(Locale.US);
            if (token.startsWith(cmd)) token = token.substring(cmd.length());
            boolean accepted = cmd.equals("ATZ") ? !token.isEmpty() && !token.contains("?") : token.equals("OK");
            log.add(accepted?"INIT":"INIT_ERROR",cmd,elapsed,s,accepted?"":"設定拒否",null);
            if (!accepted) throw new IOException(cmd+" 応答異常 "+token.substring(0,Math.min(18,token.length())));
        }
        port.status("ELM 接続済み  /  ECU 応答待ち", rx);
    }
    boolean read() throws IOException {
        String raw = exchange("2100", 3500);
        Ecu.Sample sample=null;
        String detail;
        try {
            sample=Ecu.decode(raw);
            detail=sample.detail();
        } catch (Ecu.Invalid bad) {
            detail=bad.getMessage();
        }
        long first=port.firstByteMs();
        long gap=sample==null || rx.count()==0 ? -1 : finished-rx.last;
        // Only this exchange's values can reach the CSV, never a held sample.
        log.add(sample==null?"INVALID":sample.event(), "2100", elapsed, raw, detail,
                sample, first<0 ? -1 : first-start, gap);
        rx=rx.next(sample,finished,elapsed);
        port.status(sample!=null ? sample.status() : "ECU  /  "+detail, rx);
        return sample!=null;
    }
}
