package com.taiyeb.daysleft;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Comparator;

/**
 * Sentences the voice has already made, kept on the phone: reading the same place again (or after the app was closed) costs no synthesis at all.
 * One raw 16-bit file per sentence, named by a hash of everything that changes the sound (voice, liveliness, pace, the text). When the folder
 * grows past the limit the least recently used files go. Pure Java, tested on the host.
 */
final class VoiceCache {
    private final File dir;
    private final long max;

    VoiceCache(File dir, long maxBytes) { this.dir = dir; this.max = maxBytes; dir.mkdirs(); }

    static String key(String... parts) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            for (String p : parts) { md.update(p.getBytes("UTF-8")); md.update((byte) 1); }
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest()) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) { return Integer.toHexString(Arrays.hashCode(parts)); }
    }

    short[] get(String key) {
        File f = new File(dir, key + ".pcm");
        try {
            if (!f.isFile() || f.length() % 2 != 0 || f.length() == 0) return null;
            byte[] b = Files.readAllBytes(f.toPath());
            short[] out = new short[b.length / 2];
            ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(out);
            f.setLastModified(System.currentTimeMillis());
            return out;
        } catch (Throwable e) { return null; }
    }

    void put(String key, short[] pcm) {
        if (pcm == null || pcm.length == 0) return;
        File tmp = new File(dir, key + ".tmp"), f = new File(dir, key + ".pcm");
        try {
            dir.mkdirs();   // the system may have emptied the cache folder while the app ran
            ByteBuffer bb = ByteBuffer.allocate(pcm.length * 2).order(ByteOrder.LITTLE_ENDIAN);
            bb.asShortBuffer().put(pcm);
            try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(bb.array()); }
            if (!tmp.renameTo(f)) tmp.delete();
        } catch (Throwable e) { tmp.delete(); }
    }

    /** Keeps the folder under the limit (down to 80% when it is over): oldest use first. */
    void prune() {
        File[] fs = dir.listFiles();
        if (fs == null) return;
        long total = 0;
        for (File f : fs) { if (f.getName().endsWith(".tmp")) { f.delete(); continue; } total += f.length(); }
        if (total <= max) return;
        Arrays.sort(fs, Comparator.comparingLong(File::lastModified));
        long goal = (long) (max * 0.8);
        for (File f : fs) {
            if (total <= goal) break;
            long l = f.length();
            if (f.delete()) total -= l;
        }
    }

    long size() {
        File[] fs = dir.listFiles();
        long t = 0;
        if (fs != null) for (File f : fs) t += f.length();
        return t;
    }
}
