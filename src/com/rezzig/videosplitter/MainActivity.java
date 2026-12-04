package com.rezzig.videosplitter;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.database.Cursor;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {

    static final long CHUNK = 79L * 1024 * 1024;
    static final int REQ_PICK = 1;
    static final int REQ_MERGE = 2;

    static final int BG = 0xFF111B21;
    static final int CARD = 0xFF1F2C33;
    static final int CARD2 = 0xFF182229;
    static final int ACCENT = 0xFF00A884;
    static final int TXT = 0xFFE9EDEF;
    static final int SUB = 0xFF8696A0;
    static final int DARK = 0xFF04241C;
    static final int RED = 0xFFF15C6D;

    final Handler ui = new Handler(Looper.getMainLooper());

    Uri fileUri;
    String fileName;
    long fileSize = -1;

    final ArrayList<Uri> partUris = new ArrayList<Uri>();
    final ArrayList<String> partNames = new ArrayList<String>();
    Uri checksumUri;
    String checksumSha;

    TextView tvFile, tvPlan, tvStatus, tvParts;
    ProgressBar bar;
    Button btnSplitShare, btnSplitSave, btnShareAll, btnMerge;
    volatile boolean working;

    // ---------- UI ----------

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Window w = getWindow();
        w.setStatusBarColor(CARD);
        w.setNavigationBarColor(BG);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int pad = dp(16);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root);

        // header
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView logo = new TextView(this);
        logo.setText("▶");
        logo.setTextColor(Color.WHITE);
        logo.setTextSize(20);
        logo.setGravity(Gravity.CENTER);
        GradientDrawable lg = new GradientDrawable();
        lg.setColor(ACCENT);
        lg.setCornerRadius(dp(12));
        logo.setBackground(lg);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(dp(44), dp(44));
        llp.setMarginEnd(dp(12));
        head.addView(logo, llp);
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView t1 = new TextView(this);
        t1.setText("مقسم الفيديو لواتساب");
        t1.setTextColor(TXT);
        t1.setTextSize(19);
        t1.setTypeface(Typeface.DEFAULT_BOLD);
        TextView t2 = new TextView(this);
        t2.setText("REZZIG Video Splitter · v1.0");
        t2.setTextColor(SUB);
        t2.setTextSize(12);
        titles.addView(t1);
        titles.addView(t2);
        head.addView(titles);
        root.addView(head);
        spacer(root, 16);

        // pick area
        Button pick = button("اختر فيديو ولا أي ملف", CARD2, ACCENT, true);
        pick.setText("●  اختر فيديو ولا أي ملف");
        pick.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                pickFile();
            }
        });
        root.addView(pick);
        spacer(root, 12);

        // file card
        tvFile = cardText("ما اخترت والو بعد");
        root.addView(tvFile);
        spacer(root, 12);

        // fixed size note
        TextView note = cardText("حجم الجزء ثابت 79 MB — يقبله واتساب كي تبعثه كوثيقة.\nالجزء الأخير يجي بحجمه الحقيقي، بلا زيادة.");
        root.addView(note);
        spacer(root, 12);

        tvPlan = cardText("");
        tvPlan.setVisibility(View.GONE);
        root.addView(tvPlan);
        spacer(root, 12);

        btnSplitShare = button("قسم و ابعث لواتساب", ACCENT, DARK, false);
        btnSplitShare.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                onSplitShare();
            }
        });
        root.addView(btnSplitShare);
        spacer(root, 10);

        btnSplitSave = button("قسم و خزن في الملفات", 0xFF2A3942, TXT, false);
        btnSplitSave.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                onSplitSave();
            }
        });
        root.addView(btnSplitSave);
        spacer(root, 10);

        btnShareAll = button("ابعث الكل لواتساب", ACCENT, DARK, false);
        btnShareAll.setVisibility(View.GONE);
        btnShareAll.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                shareParts();
            }
        });
        root.addView(btnShareAll);
        spacer(root, 16);

        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        bar.setVisibility(View.GONE);
        root.addView(bar);
        spacer(root, 8);

        tvStatus = text("", 13, SUB);
        root.addView(tvStatus);
        spacer(root, 8);

        tvParts = text("", 12, SUB);
        tvParts.setTextDirection(View.TEXT_DIRECTION_LTR);
        root.addView(tvParts);
        spacer(root, 16);

        btnMerge = button("عندك أجزاء؟ لسقهم باش يرجع الملف الأصلي", CARD2, 0xFF53BDEB, true);
        btnMerge.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                pickParts();
            }
        });
        root.addView(btnMerge);

        setContentView(scroll);
    }

    // ---------- picking ----------

    void pickFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        startActivityForResult(i, REQ_PICK);
    }

    void pickParts() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(i, REQ_MERGE);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null) return;
        if (req == REQ_PICK) {
            Uri u = data.getData();
            if (u == null) return;
            fileUri = u;
            fileName = queryName(u);
            fileSize = querySize(u);
            if (fileName == null) fileName = "file.bin";
            if (fileSize < 0) fileSize = statSize(u);
            partUris.clear();
            partNames.clear();
            btnShareAll.setVisibility(View.GONE);
            tvParts.setText("");
            tvStatus.setText("");
            if (fileSize < 0) {
                tvFile.setText(fileName);
                tvPlan.setVisibility(View.VISIBLE);
                tvPlan.setText("❌ ما قدرش نعرف حجم الملف، جرب ملف آخر");
                return;
            }
            tvFile.setText(fileName + "\n" + fmt(fileSize));
            tvPlan.setVisibility(View.VISIBLE);
            if (fileSize > CHUNK) {
                long parts = (fileSize + 266 + CHUNK - 1) / CHUNK;
                tvPlan.setText("راح يتقسم لـ " + parts + " أجزاء zip:\n.z01.txt · .z02.txt · … · .zip.txt\n+ ملف تشيكسوم .sha256.txt للتحقق");
            } else {
                tvPlan.setText("الملف صغير (أقل من 79 MB) — يتبعث كما راه بلا تقسيم، بالجودة الأصلية");
            }
        } else if (req == REQ_MERGE) {
            final ArrayList<Uri> uris = new ArrayList<Uri>();
            if (data.getClipData() != null) {
                for (int i = 0; i < data.getClipData().getItemCount(); i++)
                    uris.add(data.getClipData().getItemAt(i).getUri());
            } else if (data.getData() != null) {
                uris.add(data.getData());
            }
            if (!uris.isEmpty()) mergeParts(uris);
        }
    }

    // ---------- split ----------

    void onSplitShare() {
        if (fileUri == null) {
            toast("اختر ملف الأول");
            return;
        }
        if (fileSize <= CHUNK) {
            shareSmall();
            return;
        }
        split(true);
    }

    void onSplitSave() {
        if (fileUri == null) {
            toast("اختر ملف الأول");
            return;
        }
        if (fileSize <= CHUNK) {
            toast("الملف صغير، ما يحتاجش تقسيم — ابعثو عادي");
            return;
        }
        split(false);
    }

    void split(final boolean shareAfter) {
        if (working) return;
        working = true;
        partUris.clear();
        partNames.clear();
        checksumUri = null;
        ui.post(new Runnable() {
            public void run() {
                bar.setVisibility(View.VISIBLE);
                bar.setProgress(0);
                tvParts.setText("");
                btnShareAll.setVisibility(View.GONE);
            }
        });
        new Thread(new Runnable() {
            public void run() {
                try {
                    keepScreenOn(true);
                    final ContentResolver cr = getContentResolver();
                    final String dir = "Download/RezzigSplitter/" + safe(fileName);
                    SpannedZip.Result res = SpannedZip.writeZip(
                            new SpannedZip.StreamSource() {
                                public InputStream open() throws IOException {
                                    return cr.openInputStream(fileUri);
                                }
                            },
                            fileSize, fileName, CHUNK, fileName,
                            new SpannedZip.VolSink() {
                                public OutputStream open(String volName, int idx) throws IOException {
                                    String disp = volName + ".txt";
                                    Uri u = insertDownload(disp, "text/plain", dir);
                                    if (u == null) throw new IOException("ما قدرش نسجل " + disp);
                                    partUris.add(u);
                                    partNames.add(disp);
                                    postPart(disp);
                                    OutputStream os = cr.openOutputStream(u);
                                    if (os == null) throw new IOException("ما قدرش نكتب " + disp);
                                    return os;
                                }
                            },
                            new SpannedZip.Progress() {
                                public void onBytes(long done, int phase) {
                                    postProgress(done, phase);
                                }
                            });

                    // checksum sidecar
                    String cs = "sha256: " + res.sha256 + "\nfile: " + fileName + "\nsize: " + fileSize
                            + "\nparts: " + res.volumeCount + "\napp: REZZIG Video Splitter v1.0\n";
                    checksumSha = res.sha256;
                    checksumUri = insertDownload(fileName + ".sha256.txt", "text/plain", dir);
                    if (checksumUri != null) {
                        OutputStream os = cr.openOutputStream(checksumUri);
                        if (os != null) {
                            os.write(cs.getBytes("UTF-8"));
                            os.close();
                        }
                    }

                    final int vols = res.volumeCount;
                    ui.post(new Runnable() {
                        public void run() {
                            bar.setProgress(1000);
                            tvStatus.setText("✓ كمل! " + vols + " أجزاء + التشيكسوم\nمحفوظين في Download/RezzigSplitter");
                            btnShareAll.setVisibility(View.VISIBLE);
                            toast("كمل التقسيم ✓");
                        }
                    });
                    if (shareAfter) ui.post(new Runnable() {
                        public void run() {
                            shareParts();
                        }
                    });
                } catch (final Exception e) {
                    ui.post(new Runnable() {
                        public void run() {
                            bar.setVisibility(View.GONE);
                            tvStatus.setText("❌ ما قدرش يقسم: " + errMsg(e));
                        }
                    });
                } finally {
                    keepScreenOn(false);
                    working = false;
                }
            }
        }).start();
    }

    void postProgress(final long done, final int phase) {
        ui.post(new Runnable() {
            public void run() {
                double total = (double) fileSize * 2.0;
                double acc = (phase == 1) ? done : fileSize + done;
                int p = (int) Math.min(1000, (long) (acc / total * 1000.0));
                bar.setProgress(p);
                int pct = p / 10;
                if (phase == 1) {
                    tvStatus.setText("جاري الفحص وحساب التشيكسوم… " + pct + "%");
                } else {
                    int cur = partNames.size() + 1;
                    tvStatus.setText("جاري التقسيم… " + pct + "% — الجزء " + Math.max(1, cur));
                }
            }
        });
    }

    void postPart(final String disp) {
        ui.post(new Runnable() {
            public void run() {
                String cur = tvParts.getText().toString();
                tvParts.setText(cur + (cur.isEmpty() ? "" : "\n") + "⏳ " + disp);
            }
        });
    }

    // ---------- share ----------

    void shareSmall() {
        Intent i = new Intent(Intent.ACTION_SEND);
        String type = getContentResolver().getType(fileUri);
        i.setType(type != null ? type : "application/octet-stream");
        i.putExtra(Intent.EXTRA_STREAM, fileUri);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        sendViaWhatsApp(i);
    }

    void shareParts() {
        if (partUris.isEmpty()) {
            toast("ما كاينش أجزاء بعد");
            return;
        }
        ArrayList<Uri> uris = new ArrayList<Uri>(partUris);
        if (checksumUri != null) uris.add(checksumUri);
        Intent i = new Intent(Intent.ACTION_SEND_MULTIPLE);
        i.setType("text/plain");
        i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        sendViaWhatsApp(i);
    }

    void sendViaWhatsApp(Intent i) {
        try {
            i.setPackage("com.whatsapp");
            startActivity(i);
        } catch (ActivityNotFoundException e) {
            i.setPackage(null);
            try {
                startActivity(Intent.createChooser(i, "ابعث عبر"));
            } catch (ActivityNotFoundException e2) {
                toast("ما لقيتش واتساب ولا تطبيق مشاركة");
            }
        }
    }

    // ---------- merge ----------

    static class Part {
        Uri uri;
        String name;
        long order;

        Part(Uri u, String n, long o) {
            uri = u;
            name = n;
            order = o;
        }
    }

    void mergeParts(List<Uri> uris) {
        if (working) return;
        final ArrayList<Part> parts = new ArrayList<Part>();
        Uri checksum = null;
        Pattern pVol = Pattern.compile(".*\\.z(\\d{2})(\\.txt)?$", Pattern.CASE_INSENSITIVE);
        Pattern pLast = Pattern.compile(".*\\.zip(\\.txt)?$", Pattern.CASE_INSENSITIVE);
        Pattern pSha = Pattern.compile(".*\\.sha256\\.txt$", Pattern.CASE_INSENSITIVE);
        for (Uri u : uris) {
            String n = queryName(u);
            if (n == null) n = u.getLastPathSegment();
            if (n == null) n = "";
            Matcher m = pVol.matcher(n);
            if (m.matches()) {
                parts.add(new Part(u, n, Long.parseLong(m.group(1))));
            } else if (pLast.matcher(n).matches()) {
                parts.add(new Part(u, n, Long.MAX_VALUE));
            } else if (pSha.matcher(n).matches()) {
                checksum = u;
            } else {
                toast("الملف «" + n + "» ماشي جزء (.z01.txt/.zip.txt)");
                return;
            }
        }
        if (parts.isEmpty()) {
            toast("اختار الأجزاء (.z01.txt … .zip.txt)");
            return;
        }
        Collections.sort(parts, new Comparator<Part>() {
            public int compare(Part a, Part b) {
                return Long.compare(a.order, b.order);
            }
        });
        doMerge(parts, checksum);
    }

    void doMerge(final ArrayList<Part> parts, final Uri checksum) {
        working = true;
        ui.post(new Runnable() {
            public void run() {
                bar.setVisibility(View.VISIBLE);
                bar.setProgress(0);
                tvStatus.setText("جاري اللصق…");
            }
        });
        new Thread(new Runnable() {
            public void run() {
                InputStream in = null;
                OutputStream out = null;
                try {
                    keepScreenOn(true);
                    ContentResolver cr = getContentResolver();

                    // parse local file header from first part
                    in = cr.openInputStream(parts.get(0).uri);
                    if (in == null) throw new IOException("ما قدرش نفتح " + parts.get(0).name);
                    byte[] lfh = readN(in, 30);
                    if (le32(lfh, 0) != 0x04034b50L) throw new IOException("الأجزاء هذو ماشي zip volumes تاع التطبيق");
                    long csize = le32(lfh, 18);
                    int nameLen = (int) le16(lfh, 26);
                    int extraLen = (int) le16(lfh, 28);
                    byte[] nameB = readN(in, nameLen);
                    String entryName = new String(nameB, "UTF-8");
                    byte[] extra = readN(in, extraLen);
                    long payload = csize;
                    int p = 0;
                    while (p + 4 <= extra.length) {
                        int id = (int) le16(extra, p);
                        int sz = (int) le16(extra, p + 2);
                        if (id == 0x0001 && sz >= 8) {
                            payload = le64(extra, p + 4); // uncompressed size first (STORED: same)
                            break;
                        }
                        p += 4 + sz;
                    }
                    if (payload <= 0) throw new IOException("ما قدرش نقرا حجم الملف داخل الـzip");

                    // expected sha from checksum file
                    String expected = null;
                    if (checksum != null) {
                        InputStream ci = cr.openInputStream(checksum);
                        if (ci != null) {
                            String txt = new String(readAll(ci), "UTF-8");
                            ci.close();
                            for (String line : txt.split("\n")) {
                                if (line.startsWith("sha256:")) expected = line.substring(7).trim();
                            }
                        }
                    }

                    // output
                    Uri outUri = insertDownload(entryName, "application/octet-stream", "Download/RezzigSplitter/merged");
                    if (outUri == null) throw new IOException("ما قدرش نسجل " + entryName);
                    out = cr.openOutputStream(outUri);
                    if (out == null) throw new IOException("ما قدرش نكتب " + entryName);

                    java.security.MessageDigest md = SpannedZip.sha();
                    byte[] buf = new byte[512 * 1024];
                    long remaining = payload;
                    long done = 0;
                    int partIdx = 0;
                    while (remaining > 0) {
                        int want = (int) Math.min(buf.length, remaining);
                        int r = in.read(buf, 0, want);
                        if (r == -1) {
                            in.close();
                            partIdx++;
                            if (partIdx >= parts.size()) throw new IOException("الأجزاء ناقصة — باقي " + fmt(remaining));
                            in = cr.openInputStream(parts.get(partIdx).uri);
                            if (in == null) throw new IOException("ما قدرش نفتح " + parts.get(partIdx).name);
                            continue;
                        }
                        out.write(buf, 0, r);
                        md.update(buf, 0, r);
                        remaining -= r;
                        done += r;
                        postMergeProgress(done, payload);
                    }
                    in.close();
                    out.close();
                    in = null;
                    out = null;

                    String got = SpannedZip.hex(md);
                    final String verdict;
                    if (expected != null) {
                        verdict = expected.equalsIgnoreCase(got) ? "✓ مطابق للتشيكسوم — الملف سليم 100%" : "❌ التشيكسوم مختلف! الأجزاء ماشي كاملة ولا تبدلو";
                    } else {
                        verdict = "تم اللصق (ماكانش ملف تشيكسوم للتحقق)";
                    }
                    final String fn = entryName;
                    final long sz = payload;
                    ui.post(new Runnable() {
                        public void run() {
                            bar.setProgress(1000);
                            tvStatus.setText(verdict + "\n" + fn + " (" + fmt(sz) + ")\nفي Download/RezzigSplitter/merged");
                            toast("كمل اللصق");
                        }
                    });
                } catch (final Exception e) {
                    try {
                        if (in != null) in.close();
                        if (out != null) out.close();
                    } catch (Exception ignored) {
                    }
                    ui.post(new Runnable() {
                        public void run() {
                            bar.setVisibility(View.GONE);
                            tvStatus.setText("❌ ما قدرش يلصق: " + errMsg(e));
                        }
                    });
                } finally {
                    keepScreenOn(false);
                    working = false;
                }
            }
        }).start();
    }

    void postMergeProgress(final long done, final long total) {
        ui.post(new Runnable() {
            public void run() {
                int p = (int) Math.min(1000, done * 1000 / Math.max(1, total));
                bar.setProgress(p);
                tvStatus.setText("جاري اللصق… " + (p / 10) + "%");
            }
        });
    }

    // ---------- helpers ----------

    Uri insertDownload(String name, String mime, String dir) {
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
        v.put(MediaStore.MediaColumns.RELATIVE_PATH, dir);
        return getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
    }

    String queryName(Uri u) {
        Cursor c = null;
        try {
            c = getContentResolver().query(u, null, null, null, null);
            if (c != null && c.moveToFirst()) {
                int i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (i >= 0) return c.getString(i);
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
        }
        return null;
    }

    long querySize(Uri u) {
        Cursor c = null;
        try {
            c = getContentResolver().query(u, null, null, null, null);
            if (c != null && c.moveToFirst()) {
                int i = c.getColumnIndex(OpenableColumns.SIZE);
                if (i >= 0 && !c.isNull(i)) return c.getLong(i);
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
        }
        return -1;
    }

    long statSize(Uri u) {
        try {
            android.os.ParcelFileDescriptor pfd = getContentResolver().openFileDescriptor(u, "r");
            if (pfd != null) {
                long s = pfd.getStatSize();
                pfd.close();
                return s;
            }
        } catch (Exception ignored) {
        }
        return -1;
    }

    static String safe(String s) {
        return s.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    static String fmt(long b) {
        if (b >= 1024 * 1024 * 1024) return String.format(Locale.US, "%.2f GB", b / 1073741824.0);
        return String.format(Locale.US, "%.1f MB", b / 1048576.0);
    }

    static String errMsg(Exception e) {
        String m = e.getMessage();
        return m != null ? m : e.getClass().getSimpleName();
    }

    void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    void keepScreenOn(final boolean on) {
        ui.post(new Runnable() {
            public void run() {
                if (on) getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                else getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            }
        });
    }

    // ---------- IO helpers ----------

    static byte[] readN(InputStream in, int n) throws IOException {
        byte[] b = new byte[n];
        int off = 0;
        while (off < n) {
            int r = in.read(b, off, n - off);
            if (r == -1) throw new IOException("الجزء مقطوع");
            off += r;
        }
        return b;
    }

    static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        int r;
        while ((r = in.read(b)) != -1) bos.write(b, 0, r);
        return bos.toByteArray();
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

    // ---------- view helpers ----------

    int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    void spacer(LinearLayout root, int h) {
        View v = new View(this);
        root.addView(v, new LinearLayout.LayoutParams(1, dp(h)));
    }

    TextView text(String s, float sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    TextView cardText(String s) {
        TextView t = text(s, 14, TXT);
        GradientDrawable g = new GradientDrawable();
        g.setColor(CARD);
        g.setCornerRadius(dp(14));
        t.setBackground(g);
        int p = dp(14);
        t.setPadding(p, p, p, p);
        return t;
    }

    Button button(String s, int bg, int fg, boolean outlined) {
        Button b = new Button(this);
        b.setText(s);
        b.setTextColor(fg);
        b.setTextSize(15);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setAllCaps(false);
        GradientDrawable g = new GradientDrawable();
        g.setColor(bg);
        g.setCornerRadius(dp(14));
        if (outlined) {
            g.setColor(CARD2);
            g.setStroke(dp(1), 0xFF2A3942);
        }
        b.setBackground(g);
        b.setMinHeight(dp(50));
        return b;
    }
}
