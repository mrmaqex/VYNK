package com.vynk.app.media;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/** Image downscaling and JPEG compression to keep uploads small on old phones. */
public final class MediaCompressor {
    public static final int MAX_IMAGE_BYTES = 1600 * 1024;

    private MediaCompressor() {
    }

    public static byte[] readLimited(InputStream in, int maxBytes) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        int total = 0;
        while ((n = in.read(buf)) != -1) {
            total += n;
            if (total > maxBytes) throw new Exception("File is too large");
            bos.write(buf, 0, n);
        }
        return bos.toByteArray();
    }

    public static Bitmap decodeScaled(byte[] data, int maxDim) {
        if (data == null || data.length == 0) return null;
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
        int w = bounds.outWidth;
        int h = bounds.outHeight;
        int sample = 1;
        while (w / (sample * 2) > maxDim || h / (sample * 2) > maxDim) {
            sample *= 2;
        }
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        Bitmap bmp = BitmapFactory.decodeByteArray(data, 0, data.length, opts);
        if (bmp == null) return null;
        int cw = bmp.getWidth();
        int ch = bmp.getHeight();
        float scale = 1f;
        if (cw > maxDim || ch > maxDim) {
            scale = Math.min((float) maxDim / cw, (float) maxDim / ch);
        }
        if (scale < 1f) {
            int nw = Math.max(1, Math.round(cw * scale));
            int nh = Math.max(1, Math.round(ch * scale));
            Bitmap scaled = Bitmap.createScaledBitmap(bmp, nw, nh, true);
            if (scaled != bmp) bmp.recycle();
            bmp = scaled;
        }
        return bmp;
    }

    /** Compresses an image to JPEG, shrinking quality until it fits under maxBytes when possible. */
    public static byte[] compressToJpeg(byte[] data, int maxDim, int quality, int maxBytes) {
        Bitmap bmp = decodeScaled(data, maxDim);
        if (bmp == null) return null;
        try {
            int q = quality;
            byte[] out = encode(bmp, q);
            int dim = Math.max(bmp.getWidth(), bmp.getHeight());
            while (out != null && out.length > maxBytes && q > 45) {
                q -= 10;
                out = encode(bmp, q);
            }
            while (out != null && out.length > maxBytes && dim > 480) {
                dim = (int) (dim * 0.75f);
                Bitmap smaller = Bitmap.createScaledBitmap(bmp, Math.max(1, bmp.getWidth() * dim / Math.max(bmp.getWidth(), bmp.getHeight())),
                        Math.max(1, bmp.getHeight() * dim / Math.max(bmp.getWidth(), bmp.getHeight())), true);
                if (smaller != bmp) {
                    bmp.recycle();
                    bmp = smaller;
                }
                out = encode(bmp, Math.max(50, q));
            }
            return out;
        } finally {
            if (bmp != null && !bmp.isRecycled()) bmp.recycle();
        }
    }

    private static byte[] encode(Bitmap bmp, int quality) {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        bmp.compress(Bitmap.CompressFormat.JPEG, quality, bos);
        return bos.toByteArray();
    }

    public static byte[] compressAvatar(byte[] data) {
        byte[] out = compressToJpeg(data, 512, 82, 900 * 1024);
        return out != null ? out : data;
    }

    public static byte[] compressChatImage(byte[] data) {
        byte[] out = compressToJpeg(data, 1280, 80, MAX_IMAGE_BYTES);
        return out != null ? out : data;
    }
}
