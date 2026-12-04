import java.io.*;
import java.security.MessageDigest;
import java.util.*;

// Replicates MainActivity.doMerge parsing: LFH from first volume, zip64 extra,
// payload copied across volumes in order, sha256 compared with original.
public class TestMerge {
    public static void main(String[] a) throws Exception {
        File dir = new File(a[0]);           // dir containing vols + original file
        File orig = new File(dir, "Dell-Latitude-5410.mp4");
        File vdir = new File(dir, "vols");
        File[] vols = vdir.listFiles();
        Arrays.sort(vols, new Comparator<File>() {
            public int compare(File x, File y) {
                return key(x.getName()) - key(y.getName());
            }
            int key(String n) {
                if (n.endsWith(".zip")) return 999;
                return Integer.parseInt(n.substring(n.length() - 2));
            }
        });

        InputStream in = new BufferedInputStream(new FileInputStream(vols[0]));
        byte[] lfh = readN(in, 30);
        if (le32(lfh, 0) != 0x04034b50L) throw new RuntimeException("bad sig");
        int nameLen = (int) le16(lfh, 26);
        int extraLen = (int) le16(lfh, 28);
        String entry = new String(readN(in, nameLen), "UTF-8");
        byte[] extra = readN(in, extraLen);
        long payload = le32(lfh, 18);
        int p = 0;
        while (p + 4 <= extra.length) {
            int id = (int) le16(extra, p);
            int sz = (int) le16(extra, p + 2);
            if (id == 0x0001 && sz >= 8) { payload = le64(extra, p + 4); break; }
            p += 4 + sz;
        }
        System.out.println("entry=" + entry + " payload=" + payload);

        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] buf = new byte[1024 * 1024];
        long remaining = payload;
        int idx = 0;
        while (remaining > 0) {
            int r = in.read(buf, 0, (int) Math.min(buf.length, remaining));
            if (r == -1) {
                in.close();
                idx++;
                if (idx >= vols.length) throw new RuntimeException("parts missing");
                in = new BufferedInputStream(new FileInputStream(vols[idx]));
                continue;
            }
            md.update(buf, 0, r);
            remaining -= r;
        }
        in.close();
        StringBuilder sb = new StringBuilder();
        for (byte b : md.digest()) sb.append(String.format("%02x", b));
        String got = sb.toString();

        MessageDigest md2 = MessageDigest.getInstance("SHA-256");
        InputStream oi = new BufferedInputStream(new FileInputStream(orig));
        int r2;
        while ((r2 = oi.read(buf)) != -1) md2.update(buf, 0, r2);
        oi.close();
        StringBuilder sb2 = new StringBuilder();
        for (byte b : md2.digest()) sb2.append(String.format("%02x", b));
        String want = sb2.toString();

        System.out.println("merged sha  : " + got);
        System.out.println("original sha: " + want);
        System.out.println(got.equals(want) ? "MERGE ROUND TRIP OK" : "MISMATCH!");
    }

    static byte[] readN(InputStream in, int n) throws IOException {
        byte[] b = new byte[n];
        int off = 0;
        while (off < n) {
            int r = in.read(b, off, n - off);
            if (r == -1) throw new EOFException();
            off += r;
        }
        return b;
    }

    static long le16(byte[] b, int o) {
        return (b[o] & 0xFF) | ((b[o + 1] & 0xFF) << 8);
    }

    static long le32(byte[] b, int o) {
        return (b[o] & 0xFFL) | ((b[o + 1] & 0xFFL) << 8) | ((b[o + 2] & 0xFFL) << 16) | ((b[o + 3] & 0xFFL) << 24);
    }

    static long le64(byte[] b, int o) {
        long v = 0;
        for (int i = 7; i >= 0; i--) v = (v << 8) | (b[o + i] & 0xFFL);
        return v;
    }
}
