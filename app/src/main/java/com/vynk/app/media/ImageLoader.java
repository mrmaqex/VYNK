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
import java.util.ArrayList;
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
                    return size() > 80 || memoryBytes() > MAX_MEMORY_BYTES;
                }
            };
    private static long bytes = 0;

    private ImageLoader() {
    }

    private static long memoryBytes() {
        long total = 0;
        ArrayList<Bitmap> list = new ArrayList<Bitmap>(MEMORY.values());
        for (Bitmap b : list) {
            if (b != null && !b.isRecycled()) total += b.getRowBytes() * b.getHeight();
        }
        bytes = total;
        return total;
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
        return MEMORY.get(key(bucket, path));
    }

    public static void putMemory(String bucket, String path, Bitmap bmp) {
        if (bmp != null) MEMORY.put(key(bucket, path), bmp);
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

    public static File cachedFile(Context c, String keyName) {
        String name = Integer.toHexString(keyName.hashCode()) + "_" + Math.abs(keyName.hashCode());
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
                MEMORY.put(k, value);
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
                File f = cachedFile(app, bucket + "/" + path);
                if (f.exists() && f.length() > 0) return f;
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
        if (data == null || data.length == 0) return null;
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, opts);
            int sample = 1;
            if (reqSize > 0 && opts.outWidth > 0 && opts.outHeight > 0) {
                while (opts.outWidth / (sample * 2) >= reqSize && opts.outHeight / (sample * 2) >= reqSize) {
                    sample *= 2;
                }
            }
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            return BitmapFactory.decodeByteArray(data, 0, data.length, o2);
        } catch (OutOfMemoryError e) {
            MEMORY.clear();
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
        MEMORY.clear();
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
