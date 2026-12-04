import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import com.rezzig.videosplitter.SplitCore;

public class TestSplit {
    public static void main(String[] a) throws Exception {
        long size = Long.parseLong(a[0]);
        long chunk = Long.parseLong(a[1]);
        File dir = new File(a[2]);
        dir.mkdirs();
        File orig = new File(dir, "video.mp4");
        // make a random file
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
        String shaOrig = fileSha(orig);

        // split with the app code
        final List<File> parts = new ArrayList<File>();
        InputStream in = new BufferedInputStream(new FileInputStream(orig));
        String shaSplit = SplitCore.split(in, chunk, new SplitCore.PartSink() {
            public OutputStream open(int idx) throws IOException {
                File p = new File(dir, "video.mp4.part" + idx + ".txt");
                parts.add(p);
                return new BufferedOutputStream(new FileOutputStream(p));
            }
        }, null);
        in.close();

        // merge with the app code
        InputStream[] ins = new InputStream[parts.size()];
        for (int i = 0; i < parts.size(); i++) ins[i] = new BufferedInputStream(new FileInputStream(parts.get(i)));
        File joined = new File(dir, "joined.mp4");
        String shaMerge = SplitCore.merge(ins, new BufferedOutputStream(new FileOutputStream(joined)), null);

        System.out.println("size=" + size + " chunk=" + chunk + " parts=" + parts.size());
        System.out.println("sha original: " + shaOrig);
        System.out.println("sha at split: " + shaSplit);
        System.out.println("sha merged  : " + shaMerge);
        System.out.println(shaOrig.equals(shaSplit) && shaOrig.equals(shaMerge) ? "ROUND TRIP OK" : "MISMATCH!");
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
