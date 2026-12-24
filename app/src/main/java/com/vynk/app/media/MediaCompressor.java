package com.vynk.app.media;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;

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
        int sample = 1;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
            int w = bounds.outWidth;
            int h = bounds.outHeight;
            if (maxDim > 0 && w > 0 && h > 0) {
                while (w / sample > maxDim || h / sample > maxDim) {
                    sample *= 2;
                }
            }
        } catch (Throwable t) {
            return null;
        }
        Bitmap bmp = decodeScaledAt(data, sample, maxDim);
        if (bmp == null) bmp = decodeScaledAt(data, sample * 2, maxDim);
        return bmp;
    }

    private static Bitmap decodeScaledAt(byte[] data, int sample, int maxDim) {
        Bitmap bmp = null;
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = Math.max(1, sample);
            // Photos are re-encoded as JPEG, so 16-bit colour is enough and halves memory use.
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            bmp = BitmapFactory.decodeByteArray(data, 0, data.length, opts);
            if (bmp == null) return null;
            int cw = bmp.getWidth();
            int ch = bmp.getHeight();
            if (maxDim > 0 && (cw > maxDim || ch > maxDim)) {
                float scale = Math.min((float) maxDim / cw, (float) maxDim / ch);
                int nw = Math.max(1, Math.round(cw * scale));
                int nh = Math.max(1, Math.round(ch * scale));
                Bitmap scaled = Bitmap.createScaledBitmap(bmp, nw, nh, true);
                if (scaled != bmp) {
                    bmp.recycle();
                    bmp = scaled;
                }
            }
            return bmp;
        } catch (Throwable t) {
            if (bmp != null && !bmp.isRecycled()) {
                try {
                    bmp.recycle();
                } catch (Throwable ignored) {
                }
            }
            return null;
        }
    }

    /** Compresses an image to JPEG, shrinking quality until it fits under maxBytes when possible. */
    public static byte[] compressToJpeg(byte[] data, int maxDim, int quality, int maxBytes) {
        return compressToJpeg(data, maxDim, quality, maxBytes, null);
    }

    /**
     * Same as compressToJpeg, but also applies the camera rotation stored in the EXIF header of
     * the original file at exifPath. Gallery photos from phone cameras often carry this tag, so
     * without it a portrait photo would be saved and shown lying on its side.
     */
    public static byte[] compressToJpeg(byte[] data, int maxDim, int quality, int maxBytes, String exifPath) {
        Bitmap bmp = decodeScaled(data, maxDim);
        if (bmp == null) return null;
        bmp = applyExifRotation(bmp, exifPath);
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

    public static byte[] compressChatImage(byte[] data, String exifPath) {
        byte[] out = compressToJpeg(data, 1280, 80, MAX_IMAGE_BYTES, exifPath);
        return out != null ? out : data;
    }

    private static Bitmap applyExifRotation(Bitmap bmp, String path) {
        if (bmp == null || path == null || path.length() == 0) return bmp;
        Matrix m = new Matrix();
        try {
            ExifInterface exif = new ExifInterface(path);
            int o = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            if (o == ExifInterface.ORIENTATION_ROTATE_90) m.postRotate(90);
            else if (o == ExifInterface.ORIENTATION_ROTATE_180) m.postRotate(180);
            else if (o == ExifInterface.ORIENTATION_ROTATE_270) m.postRotate(270);
            else if (o == ExifInterface.ORIENTATION_FLIP_HORIZONTAL) m.postScale(-1f, 1f);
            else if (o == ExifInterface.ORIENTATION_FLIP_VERTICAL) m.postScale(1f, -1f);
            else if (o == ExifInterface.ORIENTATION_TRANSPOSE) m.setValues(new float[]{0f, 1f, 0f, 1f, 0f, 0f, 0f, 0f, 1f});
            else if (o == ExifInterface.ORIENTATION_TRANSVERSE) m.setValues(new float[]{0f, -1f, 0f, -1f, 0f, 0f, 0f, 0f, 1f});
            else return bmp;
        } catch (Throwable t) {
            return bmp;
        }
        try {
            Bitmap rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
            if (rotated != null && rotated != bmp) {
                bmp.recycle();
                return rotated;
            }
        } catch (Throwable ignored) {
        }
        return bmp;
    }
}
