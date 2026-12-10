package sentinelai;

import java.io.IOException;
import java.io.InputStream;

/**
 * Parses MJPEG multipart frames from an HTTP camera stream.
 */
public final class MjpegStreamReader {

    private MjpegStreamReader() {}

    public static byte[] readNextFrame(InputStream in, int maxFrameBytes) throws IOException {
        int contentLength = -1;
        while (true) {
            String line = readLine(in);
            if (line == null) {
                throw new IOException("Stream ended");
            }
            if (line.isEmpty()) {
                if (contentLength > 0) {
                    break;
                }
                continue;
            }
            if (line.regionMatches(true, 0, "Content-Length:", 0, 15)) {
                contentLength = Integer.parseInt(line.substring(15).trim());
            }
        }
        if (contentLength > maxFrameBytes) {
            throw new IOException("Frame too large");
        }

        byte[] data = new byte[contentLength];
        int off = 0;
        while (off < contentLength) {
            int n = in.read(data, off, contentLength - off);
            if (n < 0) {
                throw new IOException("Stream ended mid-frame");
            }
            off += n;
        }
        return isValidJpeg(data) ? data : null;
    }

    private static String readLine(InputStream in) throws IOException {
        StringBuilder sb = new StringBuilder();
        int c;
        while ((c = in.read()) != -1) {
            if (c == '\n') {
                break;
            }
            if (c != '\r') {
                sb.append((char) c);
            }
            if (sb.length() > 200) {
                throw new IOException("Bad stream header");
            }
        }
        if (c == -1 && sb.length() == 0) {
            return null;
        }
        return sb.toString();
    }

    public static boolean isValidJpeg(byte[] d) {
        return d != null && d.length > 4
                && (d[0] & 0xFF) == 0xFF && (d[1] & 0xFF) == 0xD8
                && (d[d.length - 2] & 0xFF) == 0xFF && (d[d.length - 1] & 0xFF) == 0xD9;
    }
}
