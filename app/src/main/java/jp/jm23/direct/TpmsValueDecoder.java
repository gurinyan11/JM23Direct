package jp.jm23.direct;

// JM23TPMS ver11 (12767d0), receiver protocol only.

import java.util.Locale;

/**
 * Experimental raw-scale decoding of validated 55 AA 08 frames.
 *
 * Pressure: P * 3.44 kPa, temperature: T - 50 C.
 * Values are uncalibrated, not confirmed by an independent pressure gauge.
 * A receiver report may contain cached values.
 */
public final class TpmsValueDecoder {
    private TpmsValueDecoder() { }

    public static final class Reading {
        public final String position;
        public final int pressureRaw;
        public final double pressureBar;
        public final int temperatureC;
        public final int flags;

        private Reading(String position, int pressureRaw, int temperatureRaw, int flags) {
            this.position = position;
            this.pressureRaw = pressureRaw;
            this.pressureBar = pressureRaw * 3.44d / 100d;
            this.temperatureC = temperatureRaw - 50;
            this.flags = flags;
        }

        public String toDiagnosticString() {
            return String.format(Locale.US, "%s %.2fbar %dC flags=%02X [raw]",
                    position, pressureBar, temperatureC, flags);
        }
    }

    /** Returns null for a bad frame or an unrecognized position. */
    public static Reading decode(byte[] frame) {
        if (frame == null || frame.length != 8
                || (frame[0] & 0xFF) != 0x55 || (frame[1] & 0xFF) != 0xAA
                || (frame[2] & 0xFF) != 0x08) {
            return null;
        }
        int xor = 0;
        for (int i = 0; i < 7; i++) xor ^= frame[i] & 0xFF;
        if (xor != (frame[7] & 0xFF)) return null;

        String position;
        switch (frame[3] & 0xFF) {
            case 0x00: position = "FL"; break;
            case 0x01: position = "FR"; break;
            case 0x10: position = "RL"; break;
            case 0x11: position = "RR"; break;
            case 0x05: position = "SP"; break;
            default: return null;
        }
        return new Reading(position, frame[4] & 0xFF,
                frame[5] & 0xFF, frame[6] & 0xFF);
    }
}
