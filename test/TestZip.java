import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import com.rezzig.videosplitter.SpannedZip;

public class TestZip {
    public static void main(String[] a) throws Exception {
        final long size = Long.parseLong(a[0]);
        final long vol = Long.parseLong(a[1]);
        File dir = new File(a[2]);
        dir.mkdirs();
        final File orig = new File(dir, "Dell-Latitude-5410.mp4");
        Random rnd = new Random(42);
        byte[] w = new byte[1024 * 1024];
        OutputStream o = new BufferedOutputStream(new FileOutputStream(orig));
        long left = size;
        while (left > 0) {
            int n = (int) Math.min(w.length, left);
            rnd.nextBytes(w);
            o.write(w, 0, n);
            left -= n;
        }
        o.close();
        final String shaOrig = fileSha(orig);

        final File vdir = new File(dir, "vols");
        vdir.mkdirs();
        SpannedZip.Result res = SpannedZip.writeZip(new SpannedZip.StreamSource() {
            public InputStream open() throws IOException {
                return new BufferedInputStream(new FileInputStream(orig));
            }
        }, size, orig.getName(), vol, "Dell-Latitude-5410.mp4", new SpannedZip.VolSink() {
            public OutputStream open(String name, int idx) throws IOException {
                return new BufferedOutputStream(new FileOutputStream(new File(vdir, name)));
            }
        }, null);

        System.out.println("volumes (" + res.volumeCount + "): " + res.volumes);
        System.out.println("sha payload (pass1): " + res.sha256);
        System.out.println("sha original       : " + shaOrig);
        for (String v : res.volumes) {
            File f = new File(vdir, v);
            System.out.println("  " + v + "  " + f.length() + " bytes");
        }
    }

    static String fileSha(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        InputStream in = new BufferedInputStream(new FileInputStream(f));
        byte[] b = new byte[1024 * 1024];
        int r;
        while ((r = in.read(b)) != -1) md.update(b, 0, r);
        in.close();
        StringBuilder sb = new StringBuilder();
        for (byte x : md.digest()) sb.append(String.format("%02x", x));
        return sb.toString();
    }
}
