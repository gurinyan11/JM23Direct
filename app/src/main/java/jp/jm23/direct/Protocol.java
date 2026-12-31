package jp.jm23.direct;

import java.io.IOException;
import java.util.Locale;

final class Protocol {
    interface Port {
        String ask(String command, int timeoutMs) throws IOException;
        default boolean stopping() { return false; }
        void status(String text, Ecu.Sample sample);
    }
    // TP6 selects this session's CAN protocol without writing the adapter default.
    static final String[] SETUP = {"ATZ","ATE0","ATL0","ATS0","ATH0","ATTP6",
            "ATCAF1","ATCFC1","ATAL","ATSH7E0","ATCRA7E8"};
    private final Port port;
    private final TrialLog log;
    private long elapsed;
    Protocol(Port port, TrialLog log) { this.port=port; this.log=log; }
    private String exchange(String cmd, int ms) throws IOException {
        long start = System.nanoTime();
        try {
            String s = port.ask(cmd, ms);
            elapsed = (System.nanoTime()-start)/1000000;
            return s;
        } catch (IOException e) {
            if (!port.stopping()) log.add("IO_ERROR", cmd, (System.nanoTime()-start)/1000000, "", e.toString(), null);
            throw e;
        }
    }
    void initialize() throws IOException {
        for (String cmd : SETUP) {
            port.status("ELM 初期化  /  " + cmd, null);
            String s = exchange(cmd, cmd.equals("ATZ") ? 4500 : 2200);
            String token = s.replaceAll("\\s","").toUpperCase(Locale.US);
            if (token.startsWith(cmd)) token = token.substring(cmd.length());
            boolean accepted = cmd.equals("ATZ") ? !token.isEmpty() && !token.contains("?") : token.equals("OK");
            log.add(accepted?"INIT":"INIT_ERROR",cmd,elapsed,s,accepted?"":"設定拒否",null);
            if (!accepted) throw new IOException(cmd+" 応答異常 "+token.substring(0,Math.min(18,token.length())));
        }
        port.status("ELM 接続済み  /  ECU 応答待ち", null);
    }
    boolean read() throws IOException {
        String raw = exchange("2100", 3500);
        try {
            Ecu.Sample sample = Ecu.decode(raw);
            log.add(sample.partial?"RX_PARTIAL":"RX","2100",elapsed,raw,sample.detail(),sample);
            port.status(sample.status(), sample);
            return true;
        } catch (Ecu.Invalid bad) {
            log.add("INVALID","2100",elapsed,raw,bad.getMessage(),null);
            port.status("ECU  /  " + bad.getMessage(), null);
            return false;
        }
    }
}
