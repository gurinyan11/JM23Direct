package jp.jm23.direct;

// JM23TPMS ver11 (12767d0), receiver protocol only.

import java.util.Arrays;

/**
 * Extracts observed 8-byte TPMS USB frames from an arbitrary byte stream.
 * Frame format: 55 AA 08 [4 data bytes] [XOR of bytes 0..6].
 * Sensor positions, pressure and temperature are NOT inferred here.
 */
public final class TpmsFrameParser {
    public interface Listener {
        void onFrame(byte[] frame);
    }

    private static final int FRAME_LENGTH = 8;
    private final byte[] window = new byte[FRAME_LENGTH];
    private int size;
    private long validFrames;
    private long badChecksums;
    private long discardedBytes;

    /** One call may include zero, one, or multiple frames, or partial frames. */
    public void accept(byte[] bytes, int length, Listener listener) {
        if (bytes == null || listener == null || length < 0 || length > bytes.length) {
            throw new IllegalArgumentException("Invalid USB buffer, length or listener");
        }
        for (int i = 0; i < length; i++) {
            window[size++] = bytes[i];
            alignToHeader();
            if (size == FRAME_LENGTH) {
                int xor = 0;
                for (int j = 0; j < FRAME_LENGTH - 1; j++) {
                    xor ^= window[j] & 0xFF;
                }
                if (xor == (window[FRAME_LENGTH - 1] & 0xFF)) {
                    validFrames++;
                    listener.onFrame(Arrays.copyOf(window, FRAME_LENGTH));
                    size = 0;
                } else {
                    badChecksums++;
                    discardFirstByte();
                    alignToHeader();
                }
            }
        }
    }

    private void alignToHeader() {
        while (size > 0 &&
                ((window[0] & 0xFF) != 0x55 ||
                (size > 1 && (window[1] & 0xFF) != 0xAA) ||
                (size > 2 && (window[2] & 0xFF) != 0x08))) {
            discardFirstByte();
        }
    }

    private void discardFirstByte() {
        if (size > 1) System.arraycopy(window, 1, window, 0, size - 1);
        size--;
        discardedBytes++;
    }

    public long getValidFrames() { return validFrames; }
    public long getBadChecksums() { return badChecksums; }
    public long getDiscardedBytes() { return discardedBytes; }
}
