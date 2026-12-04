package com.rezzig.videosplitter;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;

/**
 * Raw byte split / merge. Splitting is a plain byte cut: joining the parts
 * in order (any tool, or copy /b on Windows) reproduces the original file
 * bit for bit. SHA-256 of the whole stream is computed on the fly.
 */
public class SplitCore {

    public interface PartSink {
        OutputStream open(int index) throws IOException;
    }

    public interface Progress {
        void onBytes(long done);
    }

    public static String split(InputStream in, long chunkBytes, PartSink sink, Progress prog) throws IOException {
        MessageDigest md = sha();
        byte[] buf = new byte[512 * 1024];
        OutputStream out = null;
        int idx = 1;
        long remaining = chunkBytes;
        long done = 0;
        int r;
        while (true) {
            int want = (int) Math.min(buf.length, remaining);
            r = in.read(buf, 0, want);
            if (r == -1) break;
            if (out == null) out = sink.open(idx);
            out.write(buf, 0, r);
            md.update(buf, 0, r);
            remaining -= r;
            done += r;
            if (prog != null) prog.onBytes(done);
            if (remaining == 0) {
                out.close();
                out = null;
                idx++;
                remaining = chunkBytes;
            }
        }
        if (out != null) out.close();
        if (done == 0) throw new IOException("empty input");
        return hex(md);
    }

    public static String merge(InputStream[] ins, OutputStream out, Progress prog) throws IOException {
        MessageDigest md = sha();
        byte[] buf = new byte[512 * 1024];
        long done = 0;
        int r;
        for (InputStream in : ins) {
            while ((r = in.read(buf)) != -1) {
                out.write(buf, 0, r);
                md.update(buf, 0, r);
                done += r;
                if (prog != null) prog.onBytes(done);
            }
            in.close();
        }
        out.close();
        if (done == 0) throw new IOException("empty input");
        return hex(md);
    }

    private static MessageDigest sha() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static String hex(MessageDigest md) {
        byte[] d = md.digest();
        StringBuilder sb = new StringBuilder(d.length * 2);
        for (byte b : d) sb.append(Character.forDigit((b >> 4) & 15, 16)).append(Character.forDigit(b & 15, 16));
        return sb.toString();
    }
}
