package myqq.cs.shared;

import myqq.common.Json;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Application-layer framing: [4-byte big-endian payload length][UTF-8 JSON].
 * The length makes TCP segmentation / coalescing harmless.
 */
public final class LengthFramedIO {
    private LengthFramedIO() {
    }

    public static void writeFrame(OutputStream output, Map<String, Object> frame) throws IOException {
        byte[] payload = Json.stringify(frame).getBytes(StandardCharsets.UTF_8);
        if (payload.length <= 0 || payload.length > Protocol.MAX_FRAME_BYTES) {
            throw new IOException("JSON frame size " + payload.length + " exceeds limit "
                    + Protocol.MAX_FRAME_BYTES);
        }
        DataOutputStream data = new DataOutputStream(output);
        data.writeInt(payload.length);
        data.write(payload);
        data.flush();
    }

    /**
     * Reads exactly one frame. Returns null only when the stream ended cleanly
     * before the next length field.
     */
    public static Map<String, Object> readFrame(InputStream input) throws IOException {
        DataInputStream data = new DataInputStream(input);
        int length;
        try {
            length = data.readInt();
        } catch (EOFException cleanEndAtFrameBoundary) {
            return null;
        }
        if (length <= 0 || length > Protocol.MAX_FRAME_BYTES) {
            throw new IOException("Illegal frame length: " + length);
        }
        byte[] payload = new byte[length];
        data.readFully(payload);
        try {
            return Json.parseObject(new String(payload, StandardCharsets.UTF_8));
        } catch (RuntimeException e) {
            throw new IOException("Malformed JSON frame: " + e.getMessage(), e);
        }
    }
}
