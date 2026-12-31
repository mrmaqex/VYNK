package com.vynk.app.media;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.List;

/**
 * Serves downloaded attachments as content:// URIs so that other apps on Android 7 and newer
 * can open them (file:// URIs are blocked for targetSdkVersion 24 and higher).
 */
public class LocalFileProvider extends ContentProvider {
    public static Uri uriFor(Context c, File f) {
        // The manifest registers ${applicationId}.files, so the two apps never share an authority.
        return new Uri.Builder().scheme("content").authority(c.getPackageName() + ".files")
                .appendPath("downloads").appendPath(f.getName()).build();
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    private File fileFor(Uri uri) throws FileNotFoundException {
        Context c = getContext();
        if (c == null) throw new FileNotFoundException("No context");
        List<String> segs = uri == null ? null : uri.getPathSegments();
        if (segs == null || segs.size() != 2 || !"downloads".equals(segs.get(0))) {
            throw new FileNotFoundException("Unknown file");
        }
        File dir = FileActions.downloadsDir(c);
        File f = new File(dir, FileActions.sanitize(segs.get(1)));
        try {
            String base = dir.getCanonicalPath() + File.separator;
            if (!f.getCanonicalPath().startsWith(base)) throw new FileNotFoundException("Invalid path");
        } catch (IOException e) {
            throw new FileNotFoundException("Invalid path");
        }
        if (!f.exists() || !f.isFile()) throw new FileNotFoundException("File is missing");
        return f;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (mode != null && !"r".equals(mode)) throw new SecurityException("Read only");
        File f = fileFor(uri);
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri uri) {
        try {
            String name = fileFor(uri).getName();
            int dot = name.lastIndexOf('.');
            if (dot >= 0 && dot < name.length() - 1) {
                String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substring(dot + 1).toLowerCase());
                if (mime != null && mime.length() > 0) return mime;
            }
        } catch (Throwable ignored) {
        }
        return "application/octet-stream";
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        try {
            File f = fileFor(uri);
            if (projection == null || projection.length == 0) {
                projection = new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
            }
            MatrixCursor cur = new MatrixCursor(projection);
            Object[] row = new Object[projection.length];
            for (int i = 0; i < projection.length; i++) {
                if (OpenableColumns.DISPLAY_NAME.equals(projection[i])) row[i] = f.getName();
                else if (OpenableColumns.SIZE.equals(projection[i])) row[i] = f.length();
                else row[i] = null;
            }
            cur.addRow(row);
            return cur;
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException("Read only");
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("Read only");
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("Read only");
    }
}
