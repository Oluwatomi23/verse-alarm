package com.danielokedara.versealarm;

import android.content.Context;
import android.util.Log;

import org.apache.commons.compress.archivers.ArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/**
 * Verse Alarm's own voices: free Piper voices run by the built-in sherpa-onnx engine.
 * Each voice pack downloads once (about 20 MB) from the sherpa-onnx project's releases and works offline.
 * Only voices whose licences allow sharing are listed.
 */
public final class BuiltInVoices {
    private BuiltInVoices() {}

    private static final String TAG = "VerseAlarm";
    private static final String BASE = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/";
    private static final String ESPEAK = "espeak-ng-data";

    public static final class Voice {
        public final String id;       // stable id, saved in settings
        public final String label;    // shown to the user
        public final String pack;     // e.g. en_US-john-medium
        public final int sid;         // speaker id inside multi-speaker packs
        public final int sizeMb;
        public final String credit;

        Voice(String id, String label, String pack, int sid, int sizeMb, String credit) {
            this.id = id;
            this.label = label;
            this.pack = pack;
            this.sid = sid;
            this.sizeMb = sizeMb;
            this.credit = credit;
        }
    }

    private static final String VCTK = "en_GB-vctk-medium";
    private static final String LIBRITTS = "en_US-libritts_r-medium";
    private static final List<Voice> ALL = new ArrayList<>();

    static {
        ALL.add(new Voice("john", "John · American man", "en_US-john-medium", 0, 20, "John (LibriVox, public domain)"));
        ALL.add(new Voice("norman", "Norman · American man", "en_US-norman-medium", 0, 20, "Norman (LibriVox, public domain)"));
        ALL.add(new Voice("joe", "Joe · American man", "en_US-joe-medium", 0, 20, "Joe (CC0)"));
        ALL.add(new Voice("ljspeech", "Linda · American woman", "en_US-ljspeech-medium", 0, 20, "LJ Speech (public domain)"));
        ALL.add(new Voice("cori", "Cori · British woman", "en_GB-cori-medium", 0, 20, "Cori (LibriVox, public domain)"));
        ALL.add(new Voice("alba", "Alba · Scottish woman", "en_GB-alba-medium", 0, 20, "Alba (CC BY 4.0)"));
        ALL.add(new Voice("northern_male", "Arthur · Northern English man", "en_GB-northern_english_male-medium", 0, 20,
                "Northern English Male (CC BY-SA 4.0)"));
        ALL.add(new Voice("southern_female", "Grace · Southern English woman", "en_GB-southern_english_female-medium", 0, 23,
                "Southern English Female (CC BY-SA 4.0)"));
        ALL.add(new Voice("jenny", "Jenny · Irish/British woman", "en_GB-jenny_dioco-medium", 0, 20, "Jenny (Dioco)"));
        // Multi-speaker packs: one download, many voices.
        int[] vctk = {0, 3, 7, 12, 18, 25, 33, 41, 52, 64, 77, 90};
        for (int i = 0; i < vctk.length; i++) {
            ALL.add(new Voice("vctk_" + vctk[i], "British voice " + (char) ('A' + i), VCTK, vctk[i], 22,
                    "VCTK corpus, University of Edinburgh (CC BY 4.0)"));
        }
        int[] libri = {0, 14, 37, 66, 120, 199, 287, 365, 448, 530, 640, 777};
        for (int i = 0; i < libri.length; i++) {
            ALL.add(new Voice("libri_" + libri[i], "American voice " + (i + 1), LIBRITTS, libri[i], 22,
                    "LibriTTS-R (CC BY 4.0)"));
        }
    }

    public static List<Voice> all() { return ALL; }

    public static Voice byId(String id) {
        for (Voice v : ALL) if (v.id.equals(id)) return v;
        return null;
    }

    /** The built-in voice chosen in Settings, if it has been downloaded; otherwise null. */
    public static Voice selected(Context ctx) {
        Voice v = byId(Prefs.builtInVoice(ctx));
        return v != null && isDownloaded(ctx, v) ? v : null;
    }

    // ------------------------------------------------------------------ Files

    static File root(Context ctx) {
        File d = new File(ctx.getFilesDir(), "tts");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    static File packDir(Context ctx, String pack) { return new File(root(ctx), pack); }

    static File model(Context ctx, Voice v) { return new File(packDir(ctx, v.pack), "model.onnx"); }

    static File tokens(Context ctx, Voice v) { return new File(packDir(ctx, v.pack), "tokens.txt"); }

    static File espeakDir(Context ctx) { return new File(root(ctx), ESPEAK); }

    public static boolean isDownloaded(Context ctx, Voice v) {
        return new File(packDir(ctx, v.pack), ".ready").exists() && new File(espeakDir(ctx), ".ready").exists();
    }

    public static void delete(Context ctx, Voice v) {
        deleteTree(packDir(ctx, v.pack));
    }

    /** Bytes used by downloaded voices. */
    public static long usedBytes(Context ctx) {
        return size(root(ctx));
    }

    // ------------------------------------------------------------------ Download

    public interface Progress {
        void update(int percent, String what);
    }

    /** Downloads the shared pronunciation data (once) and the voice's pack. Call off the main thread. */
    public static void download(Context ctx, Voice v, Progress progress) throws IOException {
        if (!new File(espeakDir(ctx), ".ready").exists()) {
            File tmp = new File(root(ctx), "espeak.tar.bz2.part");
            fetch(BASE + "espeak-ng-data.tar.bz2", tmp, p -> progress.update(p / 5, "pronunciation data"));
            deleteTree(espeakDir(ctx));
            extract(tmp, root(ctx), null);
            tmp.delete();
            if (!espeakDir(ctx).isDirectory()) throw new IOException("pronunciation data missing after download");
            new File(espeakDir(ctx), ".ready").createNewFile();
        }
        if (new File(packDir(ctx, v.pack), ".ready").exists()) return;
        File tmp = new File(root(ctx), v.pack + ".tar.bz2.part");
        fetch(BASE + "vits-piper-" + v.pack + "-int8.tar.bz2", tmp, p -> progress.update(20 + p * 3 / 4, "voice"));
        File dir = packDir(ctx, v.pack);
        deleteTree(dir);
        dir.mkdirs();
        extract(tmp, dir, v.pack);
        tmp.delete();
        if (!model(ctx, v).exists() || !tokens(ctx, v).exists()) {
            deleteTree(dir);
            throw new IOException("the voice download was incomplete");
        }
        new File(dir, ".ready").createNewFile();
        progress.update(100, "done");
    }

    private interface Percent {
        void at(int p);
    }

    private static void fetch(String url, File to, Percent percent) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setInstanceFollowRedirects(true);
        c.setConnectTimeout(15000);
        c.setReadTimeout(60000);
        c.setRequestProperty("User-Agent", "VerseAlarm/1.0 (Android)");
        try {
            int code = c.getResponseCode();
            // follow a redirect to another host by hand if the system didn't
            for (int hops = 0; (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) && hops < 5; hops++) {
                String next = c.getHeaderField("Location");
                c.disconnect();
                c = (HttpURLConnection) new URL(new URL(url), next).openConnection();
                c.setConnectTimeout(15000);
                c.setReadTimeout(60000);
                c.setRequestProperty("User-Agent", "VerseAlarm/1.0 (Android)");
                code = c.getResponseCode();
            }
            if (code >= 400) throw new IOException("server replied " + code);
            long total = c.getContentLengthLong();
            try (InputStream in = new BufferedInputStream(c.getInputStream());
                 OutputStream out = new FileOutputStream(to)) {
                byte[] buf = new byte[64 * 1024];
                long done = 0;
                int n, last = -1;
                while ((n = in.read(buf)) != -1) {
                    out.write(buf, 0, n);
                    done += n;
                    if (total > 0) {
                        int p = (int) (done * 100 / total);
                        if (p != last) {
                            last = p;
                            percent.at(p);
                        }
                    }
                }
            }
        } finally {
            c.disconnect();
        }
    }

    /**
     * Extracts a .tar.bz2. For voice packs ({@code pack} != null) only the .onnx model (saved as model.onnx) and
     * tokens.txt are kept; the per-pack espeak-ng-data copy is skipped because a shared one is used.
     */
    private static void extract(File archive, File dest, String pack) throws IOException {
        try (InputStream fin = new BufferedInputStream(new FileInputStream(archive));
             TarArchiveInputStream tar = new TarArchiveInputStream(new BZip2CompressorInputStream(fin))) {
            ArchiveEntry e;
            while ((e = tar.getNextEntry()) != null) {
                String name = e.getName();
                if (name.contains("..")) continue;
                File out;
                if (pack != null) {
                    if (e.isDirectory() || name.contains("/" + ESPEAK + "/") || name.startsWith(ESPEAK + "/")) continue;
                    String base = name.substring(name.lastIndexOf('/') + 1);
                    if (base.endsWith(".onnx")) out = new File(dest, "model.onnx");
                    else if (base.equals("tokens.txt")) out = new File(dest, "tokens.txt");
                    else continue;
                } else {
                    out = new File(dest, name);
                    if (e.isDirectory()) {
                        out.mkdirs();
                        continue;
                    }
                }
                File parent = out.getParentFile();
                if (parent != null && !parent.exists()) parent.mkdirs();
                try (OutputStream os = new FileOutputStream(out)) {
                    byte[] buf = new byte[64 * 1024];
                    int n;
                    while ((n = tar.read(buf)) != -1) os.write(buf, 0, n);
                }
            }
        }
    }

    private static void deleteTree(File f) {
        if (f == null || !f.exists()) return;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        if (!f.delete()) Log.w(TAG, "Couldn't delete " + f);
    }

    private static long size(File f) {
        if (f.isFile()) return f.length();
        long s = 0;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) s += size(k);
        return s;
    }

    /** Credits shown in Settings → About. */
    public static String credits() {
        StringBuilder sb = new StringBuilder();
        sb.append("Built-in voices are powered by sherpa-onnx (Apache 2.0, k2-fsa), ONNX Runtime (MIT) and ")
                .append("eSpeak NG (GPL 3.0), using Piper voices (rhasspy/piper-voices).\n\nVoices:\n");
        java.util.LinkedHashSet<String> seen = new java.util.LinkedHashSet<>();
        for (Voice v : ALL) seen.add(v.credit);
        for (String c : seen) sb.append("• ").append(c).append('\n');
        sb.append("\nVerse Alarm is free software under the GNU General Public License v3.");
        return sb.toString();
    }
}
