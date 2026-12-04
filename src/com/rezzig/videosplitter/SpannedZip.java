package com.rezzig.videosplitter;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.CRC32;

/**
 * Writes a standard spanned (multi-volume) ZIP archive, STORED method (no
 * compression), ZIP64-aware, containing one entry. Volumes follow the
 * classic naming: base.z01, base.z02, ... last volume base.zip. Any archive
 * tool (7-Zip, WinRAR, ZArchiver) opens the .zip volume and extracts the
 * original file bit-for-bit.
 *
 * Two passes over the input are needed (CRC first, then write); callers
 * supply streams via StreamSource so each pass gets a fresh stream.
 */
public class SpannedZip {

    public interface StreamSource {
        InputStream open() throws IOException;
    }

    public interface VolSink {
        OutputStream open(String volName, int volIndex) throws IOException;
    }

    public interface Progress {
        void onBytes(long done, int phase); // phase 1 = crc pass, 2 = write pass
    }

    public static class Result {
        public final List<String> volumes = new ArrayList<String>();
        public String sha256;
        public int volumeCount;
    }

    // ---- writer state (pass 2) ----
    private final VolSink sink;
    private final long volumeSize;
    private final Result result = new Result();
    private OutputStream out;
    private int volIdx = -1;
    private int lastDisk;
    private long inVol;      // bytes written in current volume
    private long global;     // bytes written overall
    private String baseName;

    private SpannedZip(VolSink sink, long volumeSize, String baseName) {
        this.sink = sink;
        this.volumeSize = volumeSize;
        this.baseName = baseName;
    }

    private void put(byte[] b, int off, int len) throws IOException {
        while (len > 0) {
            if (out == null) {
                volIdx++;
                String name = (volIdx == lastDisk) ? baseName + ".zip"
                        : baseName + (volIdx + 1 < 10 ? ".z0" : ".z") + (volIdx + 1);
                result.volumes.add(name);
                out = sink.open(name, volIdx);
                inVol = 0;
            }
            int n = (int) Math.min(volumeSize - inVol, len);
            out.write(b, off, n);
            inVol += n;
            global += n;
            off += n;
            len -= n;
            if (inVol == volumeSize) {
                out.close();
                out = null;
            }
        }
    }

    private void put(byte[] b) throws IOException {
        put(b, 0, b.length);
    }

    private void finish() throws IOException {
        if (out != null) {
            out.close();
            out = null;
        }
    }

    public static Result writeZip(StreamSource src, long payloadSize, String entryName,
                                  long volumeSize, String baseName, VolSink sink, Progress prog) throws IOException {
        if (payloadSize <= 0) throw new IOException("empty input");
        byte[] nameBytes = entryName.getBytes("UTF-8");

        // pass 1: CRC32 + SHA-256 of the payload
        CRC32 crc = new CRC32();
        MessageDigest md = sha();
        byte[] buf = new byte[512 * 1024];
        InputStream in = src.open();
        long done = 0;
        int r;
        while ((r = in.read(buf)) != -1) {
            crc.update(buf, 0, r);
            md.update(buf, 0, r);
            done += r;
            if (prog != null) prog.onBytes(done, 1);
        }
        in.close();
        long crcVal = crc.getValue();

        // layout
        int lfhLen = 30 + nameBytes.length + 20;   // local header + zip64 extra (2 sizes)
        long cdGlobalOff = lfhLen + payloadSize;
        int cdLen = 46 + nameBytes.length + 28;    // cd entry + zip64 extra (2 sizes + offset)
        long zip64EocdGlobalOff = cdGlobalOff + cdLen;
        long locatorGlobalOff = zip64EocdGlobalOff + 56;
        long eocdGlobalOff = locatorGlobalOff + 20;
        long total = eocdGlobalOff + 22;

        int vols = (int) ((total + volumeSize - 1) / volumeSize);
        if (vols > 99) throw new IOException("too many volumes (" + vols + "); choose a bigger part size");

        SpannedZip w = new SpannedZip(sink, volumeSize, baseName);
        w.lastDisk = vols - 1;
        int cdDisk = (int) (cdGlobalOff / volumeSize);
        long cdOffInDisk = cdGlobalOff - (long) cdDisk * volumeSize;
        long zip64EocdOffInDisk = zip64EocdGlobalOff - (long) w.lastDisk * volumeSize;

        // local file header (ZIP64)
        ByteWriter lfh = new ByteWriter(lfhLen);
        lfh.u32(0x04034b50);          // signature
        lfh.u16(45);                  // version needed
        lfh.u16(0x0800);              // UTF-8 names
        lfh.u16(0);                   // STORED
        lfh.u16(0);                   // time
        lfh.u16(0x21);                // date 1980-01-01
        lfh.u32(crcVal);
        lfh.u32(0xFFFFFFFF);          // compressed size -> zip64
        lfh.u32(0xFFFFFFFF);          // uncompressed size -> zip64
        lfh.u16(nameBytes.length);
        lfh.u16(20);                  // extra len
        lfh.bytes(nameBytes);
        lfh.u16(0x0001);              // zip64 extra
        lfh.u16(16);
        lfh.u64(payloadSize);
        lfh.u64(payloadSize);
        w.put(lfh.toArray());

        // payload
        InputStream in2 = src.open();
        done = 0;
        while ((r = in2.read(buf)) != -1) {
            w.put(buf, 0, r);
            done += r;
            if (prog != null) prog.onBytes(done, 2);
        }
        in2.close();

        // central directory entry (ZIP64)
        ByteWriter cd = new ByteWriter(cdLen);
        cd.u32(0x02014b50);
        cd.u16(45);                   // version made by
        cd.u16(45);                   // version needed
        cd.u16(0x0800);
        cd.u16(0);
        cd.u16(0);
        cd.u16(0x21);
        cd.u32(crcVal);
        cd.u32(0xFFFFFFFF);
        cd.u32(0xFFFFFFFF);
        cd.u16(nameBytes.length);
        cd.u16(28);                   // extra len
        cd.u16(0);                    // comment len
        cd.u16(0);                    // disk number start (fits: entry starts on disk 0)
        cd.u16(0);                    // internal attrs
        cd.u32(0);                    // external attrs
        cd.u32(0xFFFFFFFF);           // local header offset -> zip64
        cd.bytes(nameBytes);
        cd.u16(0x0001);
        cd.u16(24);
        cd.u64(payloadSize);
        cd.u64(payloadSize);
        cd.u64(0);                    // local header offset (disk 0, offset 0)
        w.put(cd.toArray());

        // zip64 end of central directory
        ByteWriter z64 = new ByteWriter(56);
        z64.u32(0x06064b50);
        z64.u64(44);
        z64.u16(45);
        z64.u16(45);
        z64.u32(w.lastDisk);          // number of this disk
        z64.u32(cdDisk);              // disk with CD start
        z64.u64(1);                   // entries on this disk
        z64.u64(1);                   // total entries
        z64.u64(cdLen);
        z64.u64(cdOffInDisk);
        w.put(z64.toArray());

        // zip64 locator
        ByteWriter loc = new ByteWriter(20);
        loc.u32(0x07064b50);
        loc.u32(w.lastDisk);
        loc.u64(zip64EocdOffInDisk);
        loc.u32(vols);
        w.put(loc.toArray());

        // end of central directory (real values where they fit)
        ByteWriter eocd = new ByteWriter(22);
        eocd.u32(0x06054b50);
        eocd.u16(w.lastDisk);
        eocd.u16(cdDisk);
        eocd.u16(1);
        eocd.u16(1);
        eocd.u32(cdLen < 0xFFFFFFFFL ? cdLen : 0xFFFFFFFFL);
        eocd.u32(cdOffInDisk < 0xFFFFFFFFL ? cdOffInDisk : 0xFFFFFFFFL);
        eocd.u16(0);
        w.put(eocd.toArray());
        w.finish();

        w.result.volumeCount = vols;
        w.result.sha256 = hex(md);
        return w.result;
    }

    // ---- little-endian byte writer ----
    static class ByteWriter {
        private final byte[] a;
        private int p;

        ByteWriter(int cap) {
            a = new byte[cap];
        }

        void u16(long v) {
            a[p++] = (byte) v;
            a[p++] = (byte) (v >> 8);
        }

        void u32(long v) {
            a[p++] = (byte) v;
            a[p++] = (byte) (v >> 8);
            a[p++] = (byte) (v >> 16);
            a[p++] = (byte) (v >> 24);
        }

        void u64(long v) {
            for (int i = 0; i < 8; i++) a[p++] = (byte) (v >> (8 * i));
        }

        void bytes(byte[] b) {
            System.arraycopy(b, 0, a, p, b.length);
            p += b.length;
        }

        byte[] toArray() {
            return a;
        }
    }

    public static String hex(MessageDigest md) {
        byte[] d = md.digest();
        StringBuilder sb = new StringBuilder(d.length * 2);
        for (byte b : d) sb.append(Character.forDigit((b >> 4) & 15, 16)).append(Character.forDigit(b & 15, 16));
        return sb.toString();
    }

    static MessageDigest sha() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
