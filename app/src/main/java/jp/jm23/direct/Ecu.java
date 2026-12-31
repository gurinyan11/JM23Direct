package jp.jm23.direct;

import java.util.Locale;
import java.util.regex.Pattern;

/** JM23W 7型. ELM CAF1 / H0 payload, 61 00 followed by zero-based local data. */
final class Ecu {
    static final class Invalid extends Exception {
        Invalid(String why) { super(why); }
    }

    private static final Pattern HEX = Pattern.compile("[0-9A-F]+");
    // Includes the 61 00 response bytes. Battery voltage ends at local-data[98].
    static final int EXPECTED = 0x092;
    static final int REQUIRED = 2 + 99;

    private static Sample parse(String source) throws Invalid {
        StringBuilder buf = new StringBuilder();
        int length = -1, row = 0;
        boolean single = false;
        String normalized = source.toUpperCase(Locale.US).replace(" ", "").replace("\t", "");
        String[] lines = normalized.split("[\\r\\n]+");
        int end = lines.length;
        // Only a separate, terminal BUFFER FULL line can flag overflow.
        boolean overflow = end > 0 && lines[end-1].equals("BUFFERFULL");
        if (overflow) end--;
        for (int lineIndex=0; lineIndex<end; lineIndex++) {
            String line=lines[lineIndex];
            if (line.isEmpty()) continue;
            if (row == 0 && !single && length < 0 && line.equals("2100")) continue;
            if (line.startsWith("SEARCHING...")) line = line.substring(12);
            if (line.isEmpty()) continue;
            if (line.length() == 3 && HEX.matcher(line).matches() && length < 0 && row == 0 && !single) {
                length = Integer.parseInt(line, 16);
                continue;
            }
            int colon = line.indexOf(':');
            if (colon >= 0) {
                String number = line.substring(0, colon);
                if (single || number.length() > 2 || !HEX.matcher(number).matches())
                    throw new Invalid("行形式エラー");
                int seq = Integer.parseInt(number, 16);
                if (seq != row && seq != (row & 15)) throw new Invalid("行抜け #" + row);
                if (row > 0 && buf.length() != (6 + (row - 1) * 7) * 2)
                    throw new Invalid("途中の行が短い");
                line = line.substring(colon + 1);
                if (line.length() > (row == 0 ? 12 : 14)) throw new Invalid("行サイズ異常");
                row++;
            } else {
                if (!HEX.matcher(line).matches())
                    throw new Invalid(line.substring(0, Math.min(32, line.length())));
                if (single || row > 0) throw new Invalid("応答の混在");
                single = true;
            }
            boolean finalFragment = overflow && lineIndex==end-1 && colon>=0;
            if ((!finalFragment && (line.length() & 1)!=0) || !HEX.matcher(line).matches())
                throw new Invalid("16進形式エラー");
            buf.append(line);
        }
        if (row > 0 && length < 0) throw new Invalid("応答長なし");
        // Discard an unmatched last nibble only in an explicitly truncated numbered
        // response. Never pad a missing byte, join replies or reuse previous values.
        // BUFFER FULL can follow the final *complete* row too. Check exact
        // digit count before division so an extra nibble cannot pass as 146 B.
        if (overflow && (row == 0 || length != EXPECTED || buf.length() > EXPECTED * 2))
            throw new Invalid("BUFFERFULL");
        boolean partial = overflow && buf.length() < EXPECTED * 2;
        int size = buf.length() / 2;
        if (!partial && length >= 0 && (length != EXPECTED || length != size))
            throw new Invalid("長さ不一致 " + size + "/" + length);
        if (buf.indexOf("7F21") == 0 && size >= 3) throw new Invalid("ECU拒否 " + buf.substring(4,6));
        if (buf.indexOf("6100") != 0) throw new Invalid("61 00 なし");
        if (size < REQUIRED) throw new Invalid("応答不足 " + size + " B");
        if (length<0 && size!=EXPECTED) throw new Invalid("応答長不明 " + size + " B");
        byte[] data = new byte[size - 2];
        for (int i = 0; i < data.length; i++) {
            int j = 4 + 2*i;
            data[i] = (byte)Integer.parseInt(buf.substring(j, j+2),16);
        }
        return new Sample(data, overflow, partial, (buf.length() & 1)!=0);
    }

    static final class Sample {
        final boolean overflow, partial, halfByte;
        final int receivedBytes;
        final int map, coolant, intake, speed, control1;
        final double load, battery, rpm, injection;
        private static int u(byte[] b, int i) { return b[i] & 255; }
        private static int word(byte[] b, int i) { return (u(b,i)<<8) + u(b,i+1); }
        // Same offsets, scaling and display limits as JM23 Torque Bridge v12.
        private Sample(byte[] b, boolean overflow, boolean partial, boolean halfByte) throws Invalid {
            this.overflow=overflow;
            this.partial=partial;
            this.halfByte=halfByte;
            receivedBytes=b.length+2;
            control1 = u(b,15); // JM23 BridgeService.extractControl1, after 61 00
            rpm = word(b, 35) * 0.25;
            injection = word(b, 23) * 0.001;
            speed = u(b,40);
            load = u(b,34) * (100.0/255.0);
            map = u(b,41);
            coolant = u(b,42)-40;
            intake = u(b,43)-40;
            battery = word(b,97)*0.001;
            if (rpm >= 10000 || map < 20 || map > 250 || coolant > 150 ||
                    intake > 100 || battery > 20 || injection > 100)
                throw new Invalid("値が範囲外");
        }
        String event() {
            if (partial) return "RX_PARTIAL";
            return overflow ? "RX_FULL_WARN" : "RX";
        }
        String status() {
            if (overflow && !partial) return "ECU 146/146 B  (BUFFER FULL)";
            return partial ? "ECU 部分受信  "+receivedBytes+"/"+EXPECTED+" B" : "ECU 完全受信";
        }
        String detail() {
            if (!overflow) return "";
            return "BUFFER FULL "+receivedBytes+"/"+EXPECTED+" bytes"
                    +(halfByte?" / dropped final nibble":"");
        }
        String columns() {
            return String.format(Locale.US,"%d,%.3f,%d,%d,%.3f,%.2f,%d,%.3f",
                    map,load,coolant,intake,battery,rpm,speed,injection);
        }
    }
    static Sample decode(String raw) throws Invalid { return parse(raw); }
}
