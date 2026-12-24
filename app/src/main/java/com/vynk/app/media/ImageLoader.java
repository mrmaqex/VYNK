package com.vynk.app.media;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.widget.ImageView;

import com.vynk.app.networking.VynkApi;
import com.vynk.app.util.Task;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Lightweight image cache for private Supabase Storage objects.
 * Decodes with inSampleSize to protect old devices from running out of memory.
 */
public final class ImageLoader {
    private static final int MAX_MEMORY_BYTES = 10 * 1024 * 1024;
    private static final int MAX_DISK_AVATAR_BYTES = 20 * 1024 * 1024;
    private static final LinkedHashMap<String, Bitmap> MEMORY =
            new LinkedHashMap<String, Bitmap>(48, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Bitmap> eldest) {
                    // Never iterate MEMORY in here. On Android 2.2-2.3 the new entry is not linked
                    // yet while removeEldestEntry runs, and iterating the map throws
                    // NoSuchElementException (this crashed the app when a photo was opened).
                    if (size() > 80 || memoryBytes > MAX_MEMORY_BYTES) {
                        if (eldest != null) memoryBytes -= sizeOf(eldest.getValue());
                        return true;
                    }
                    return false;
                }
            };
    /** Running total of bitmap bytes in MEMORY; kept in sync by cachePut/clearMemory. */
    private static long memoryBytes = 0;

    private ImageLoader() {
    }

    private static long sizeOf(Bitmap b) {
        if (b == null || b.isRecycled()) return 0;
        return (long) b.getRowBytes() * b.getHeight();
    }

    public interface OnBitmap {
        void onBitmap(boolean ok);
    }

    public interface OnFile {
        void onFile(File file);
    }

    private static String key(String bucket, String path) {
        return bucket + ":" + path;
    }

    public static Bitmap getFromMemory(String bucket, String path) {
        synchronized (MEMORY) {
            return MEMORY.get(key(bucket, path));
        }
    }

    public static void putMemory(String bucket, String path, Bitmap bmp) {
        cachePut(key(bucket, path), bmp);
    }

    private static void cachePut(String k, Bitmap bmp) {
        if (bmp == null) return;
        synchronized (MEMORY) {
            Bitmap old = MEMORY.put(k, bmp);
            if (old != null && old != bmp) memoryBytes -= sizeOf(old);
            memoryBytes += sizeOf(bmp);
            // If the new bitmap pushed the cache over a limit, drop the oldest entries.
            try {
                java.util.Iterator<Map.Entry<String, Bitmap>> it = MEMORY.entrySet().iterator();
                while ((MEMORY.size() > 80 || memoryBytes > MAX_MEMORY_BYTES) && it.hasNext()) {
                    Map.Entry<String, Bitmap> e = it.next();
                    if (e.getValue() == bmp) continue;
                    long sz = sizeOf(e.getValue());
                    it.remove();
                    memoryBytes -= sz;
                }
            } catch (Throwable ignored) {
            }
            if (memoryBytes < 0) memoryBytes = 0;
        }
    }

    private static File cacheDir(Context c) {
        File dir = new File(c.getCacheDir(), "img");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    public static File mediaCacheDir(Context c) {
        File dir = new File(c.getCacheDir(), "media");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    private static File cacheFile(Context c, String bucket, String path) {
        String name = Integer.toHexString(key(bucket, path).hashCode()) + "_" + Math.abs(path.hashCode());
        return new File(cacheDir(c), name);
    }

    /** Local copy of a downloaded storage object (raw bytes, shared by thumbnails and viewers). */
    public static File mediaFile(Context c, String bucket, String path) {
        return cacheFile(c, bucket, path);
    }

    /** Drops all decoded thumbnails/avatars so a memory-hungry decode can retry. */
    public static void clearMemory() {
        synchronized (MEMORY) {
            MEMORY.clear();
            memoryBytes = 0;
        }
    }

    public static File cachedFile(Context c, String keyName) {
        String name = Integer.toHexString(keyName.hashCode()) + "_" + Math.abs(keyName.hashCode());
        return new File(mediaCacheDir(c), name);
    }

    /**
     * Safe file extension (with dot) from a storage path, or "" when there is none.
     * Old Android media players pick their parser from the file extension, so downloaded
     * voice notes, audio and video must keep it (for example ".amr" or ".mp4").
     */
    public static String extensionOf(String path) {
        if (path == null) return "";
        int slash = path.lastIndexOf('/');
        int dot = path.lastIndexOf('.');
        if (dot < 0 || dot <= slash || dot == path.length() - 1) return "";
        String ext = path.substring(dot + 1);
        if (ext.length() > 5) return "";
        for (int i = 0; i < ext.length(); i++) {
            char ch = ext.charAt(i);
            boolean ok = (ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z') || (ch >= '0' && ch <= '9');
            if (!ok) return "";
        }
        return "." + ext.toLowerCase(java.util.Locale.US);
    }

    /** Cache file for a storage object, keeping its extension (see extensionOf). */
    public static File cachedMediaFile(Context c, String bucket, String path) {
        String keyName = bucket + "/" + path;
        String name = Integer.toHexString(keyName.hashCode()) + "_" + Math.abs(keyName.hashCode()) + extensionOf(path);
        return new File(mediaCacheDir(c), name);
    }

    public static void loadAvatar(final Context c, final ImageView view, final int targetPx,
                                  final String bucket, final String path, final OnBitmap cb) {
        loadBitmap(c, view, targetPx, bucket, path, cb);
    }

    public static void loadBitmap(final Context c, final ImageView view, final int targetPx,
                                  final String bucket, final String path, final OnBitmap cb) {
        if (path == null || path.length() == 0) {
            if (cb != null) cb.onBitmap(false);
            return;
        }
        final String k = key(bucket, path);
        view.setTag(com.vynk.app.R.id.vynk_image_key, k);
        Bitmap cached = MEMORY.get(k);
        if (cached != null && !cached.isRecycled()) {
            view.setImageBitmap(cached);
            if (cb != null) cb.onBitmap(true);
            return;
        }
        final Context app = c.getApplicationContext();
        Task.run(new Task.Work<Bitmap>() {
            public Bitmap run() throws Exception {
                File f = cacheFile(app, bucket, path);
                byte[] data = null;
                if (f.exists() && f.length() > 0) {
                    data = readFile(f);
                } else {
                    data = VynkApi.download(bucket, path);
                    if (bucket.equals("avatars")) {
                        trimDiskCache(app, MAX_DISK_AVATAR_BYTES);
                    }
                    writeFile(f, data);
                }
                return decodeSampled(data, targetPx);
            }
        }, new Task.Done<Bitmap>() {
            public void onSuccess(Bitmap value) {
                if (value == null) {
                    if (cb != null) cb.onBitmap(false);
                    return;
                }
                cachePut(k, value);
                Object tag = view.getTag(com.vynk.app.R.id.vynk_image_key);
                if (k.equals(tag)) {
                    view.setImageBitmap(value);
                }
                if (cb != null) cb.onBitmap(true);
            }

            public void onError(String message) {
                if (cb != null) cb.onBitmap(false);
            }
        });
    }

    /** Downloads a storage object to the local media cache (for voice, video and files). */
    public static void loadFile(final Context c, final String bucket, final String path, final OnFile cb) {
        final Context app = c.getApplicationContext();
        Task.run(new Task.Work<File>() {
            public File run() throws Exception {
                File f = cachedMediaFile(app, bucket, path);
                if (f.exists() && f.length() > 0) return f;
                // Older builds cached files without an extension. Move such a file to the new
                // name so MediaPlayer can play it on Android 2.2 - 2.3.
                File legacy = cachedFile(app, bucket + "/" + path);
                if (legacy.exists() && legacy.length() > 0 && !legacy.getAbsolutePath().equals(f.getAbsolutePath())) {
                    try {
                        if (legacy.renameTo(f)) return f;
                        writeFile(f, readFile(legacy));
                        legacy.delete();
                        return f;
                    } catch (Throwable ignored) {
                    }
                }
                byte[] data = VynkApi.download(bucket, path);
                writeFile(f, data);
                return f;
            }
        }, new Task.Done<File>() {
            public void onSuccess(File value) {
                if (cb != null) cb.onFile(value);
            }

            public void onError(String message) {
                if (cb != null) cb.onFile(null);
            }
        });
    }

    public static Bitmap decodeSampled(byte[] data, int reqSize) {
        return decodeSampled(data, reqSize, false);
    }

    /**
     * Decodes a JPEG/PNG so that its larger side is at most reqSize (power-of-two sampling).
     * lowMemory uses RGB_565, which halves the bitmap memory and is fine for photos.
     * Returns null on bad data or when the device runs out of memory.
     */
    public static Bitmap decodeSampled(byte[] data, int reqSize, boolean lowMemory) {
        if (data == null || data.length == 0) return null;
        int sample = 1;
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, opts);
            if (reqSize > 0 && opts.outWidth > 0 && opts.outHeight > 0) {
                while (opts.outWidth / sample > reqSize || opts.outHeight / sample > reqSize) {
                    sample *= 2;
                }
            }
        } catch (Throwable t) {
            return null;
        }
        Bitmap bmp = decodeAt(data, sample, lowMemory);
        if (bmp == null) {
            // Out of memory or a very small heap: clear caches and try a smaller decode once.
            MEMORY.clear();
            bmp = decodeAt(data, sample * 2, true);
        }
        return bmp;
    }

    private static Bitmap decodeAt(byte[] data, int sample, boolean lowMemory) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = Math.max(1, sample);
            if (lowMemory) o.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeByteArray(data, 0, data.length, o);
        } catch (OutOfMemoryError e) {
            return null;
        } catch (Throwable t) {
            return null;
        }
    }

    public static byte[] readFile(File f) throws Exception {
        FileInputStream in = new FileInputStream(f);
        try {
            return readAll(in);
        } finally {
            try {
                in.close();
            } catch (Throwable ignored) {
            }
        }
    }

    public static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
        return bos.toByteArray();
    }

    public static void writeFile(File f, byte[] data) throws Exception {
        File parent = f.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        FileOutputStream out = new FileOutputStream(f);
        try {
            out.write(data);
            out.flush();
        } finally {
            try {
                out.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private static void trimDiskCache(Context c, long maxBytes) {
        try {
            File[] files = cacheDir(c).listFiles();
            if (files == null) return;
            long total = 0;
            for (File f : files) total += f.length();
            if (total <= maxBytes) return;
            java.util.Arrays.sort(files, new java.util.Comparator<File>() {
                public int compare(File a, File b) {
                    long x = a.lastModified();
                    long y = b.lastModified();
                    return x < y ? -1 : (x > y ? 1 : 0);
                }
            });
            for (File f : files) {
                total -= f.length();
                f.delete();
                if (total <= maxBytes) break;
            }
        } catch (Throwable ignored) {
        }
    }

    public static long cacheSize(Context c) {
        long total = 0;
        File[] a = cacheDir(c).listFiles();
        if (a != null) for (File f : a) total += f.length();
        File[] b = mediaCacheDir(c).listFiles();
        if (b != null) for (File f : b) total += f.length();
        return total;
    }

    public static void clearCache(Context c) {
        clearMemory();
        deleteChildren(cacheDir(c));
        deleteChildren(mediaCacheDir(c));
    }

    private static void deleteChildren(File dir) {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isDirectory()) deleteChildren(f);
            f.delete();
        }
    }
}
