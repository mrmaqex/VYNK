package com.vynk.app.media;

import android.app.Activity;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.webkit.MimeTypeMap;

import com.vynk.app.BuildConfig;
import com.vynk.app.networking.VynkApi;
import com.vynk.app.ui.Ui;
import com.vynk.app.util.Errors;
import com.vynk.app.util.Task;

import java.io.File;

/** Opens and downloads shared documents with the apps already on the device. */
public final class FileActions {
    private FileActions() {
    }

    public static File downloadsDir(Context c) {
        File dir = null;
        try {
            dir = c.getExternalFilesDir("downloads");
        } catch (Throwable ignored) {
        }
        if (dir == null) dir = new File(c.getCacheDir(), "downloads");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    public static String sanitize(String name) {
        if (name == null) return "file.bin";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < name.length() && sb.length() < 90; i++) {
            char ch = name.charAt(i);
            if ((ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z') || (ch >= '0' && ch <= '9') || ch == '.' || ch == '_' || ch == '-' || ch == ' ') {
                sb.append(ch);
            } else {
                sb.append('_');
            }
        }
        String s = sb.toString().trim();
        return s.length() == 0 || s.equals(".") || s.equals("..") ? "file.bin" : s;
    }

    public static String mimeOf(Context c, String name, String fallback) {
        String result = null;
        try {
            if (name != null) {
                int dot = name.lastIndexOf('.');
                if (dot >= 0 && dot < name.length() - 1) {
                    String ext = name.substring(dot + 1).toLowerCase();
                    result = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
                }
            }
        } catch (Throwable ignored) {
        }
        if (result == null || result.length() == 0) {
            return fallback == null || fallback.length() == 0 ? "*/*" : fallback;
        }
        return result;
    }

    /** Downloads a storage object into the app's Downloads folder using its original name. */
    public static File downloadToDownloads(Context c, String bucket, String path, String fileName) throws Exception {
        File cached = ImageLoader.cachedFile(c, bucket + "/" + path);
        if (!cached.exists() || cached.length() == 0) {
            byte[] data = VynkApi.download(bucket, path);
            ImageLoader.writeFile(cached, data);
        }
        File dest = new File(downloadsDir(c), sanitize(fileName));
        if (!dest.exists() || dest.length() != cached.length()) {
            ImageLoader.writeFile(dest, ImageLoader.readFile(cached));
        }
        return dest;
    }

    /** Opens a file that is already on this device (copies private files to Downloads first). */
    public static void openLocal(final Activity a, final File f, final String name, final String mime) {
        if (f == null || !f.exists()) {
            Ui.toast(a, "File is missing");
            return;
        }
        final Context app = a.getApplicationContext();
        final String useName = name != null ? name : f.getName();
        Task.runBackground(new Runnable() {
            public void run() {
                try {
                    final File dest = new File(downloadsDir(app), sanitize(useName));
                    if (!dest.getAbsolutePath().equals(f.getAbsolutePath())) {
                        ImageLoader.writeFile(dest, ImageLoader.readFile(f));
                    }
                    // startActivity and Toast must run on the main thread.
                    Task.post(new Runnable() {
                        public void run() {
                            fire(a, dest, useName, mime);
                        }
                    });
                } catch (final Throwable t) {
                    Task.post(new Runnable() {
                        public void run() {
                            Ui.toast(a, Errors.friendly(t));
                        }
                    });
                }
            }
        });
    }

    public static void openFile(Activity a, File f, String name, String mime) {
        fire(a, f, name != null ? name : f.getName(), mime);
    }

    private static void fire(final Activity a, final File f, final String name, final String mime) {
        try {
            // Android 7+ blocks file:// URIs between apps for targetSdk 24+, so the modern app
            // shares files through its content provider. The old-phone app keeps file:// URIs.
            android.net.Uri uri = BuildConfig.MODERN ? LocalFileProvider.uriFor(a, f) : android.net.Uri.fromFile(f);
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, mimeOf(a, name, mime));
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if (Build.VERSION.SDK_INT >= 16) {
                try {
                    i.setClipData(ClipData.newRawUri(name == null ? "" : name, uri));
                } catch (Throwable ignored) {
                }
            }
            a.startActivity(i);
        } catch (Throwable t) {
            Task.post(new Runnable() {
                public void run() {
                    Ui.toast(a, "No app on this device can open this file.");
                }
            });
        }
    }
}
