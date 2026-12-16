package org.saplingagent.android;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Read-only access to packaged derived apps (files/derived/*.apk) for the share sheet. Not
 * exported: other apps can open a file only through a URI this app grants them when sharing.
 */
public final class ShareProvider extends ContentProvider {
    static final String TYPE = "application/vnd.android.package-archive";

    static Uri uri(android.content.Context context, File file) {
        return new Uri.Builder().scheme("content").authority(context.getPackageName() + AxmlPatcher.SHARE_SUFFIX)
            .appendPath(file.getName()).build();
    }

    static File directory(android.content.Context context) {
        return new File(context.getFilesDir(), "derived");
    }

    private File file(Uri uri) throws FileNotFoundException {
        String name = uri.getLastPathSegment();
        if (name == null || uri.getPathSegments().size() != 1 || !name.matches("[^/\\\\]+\\.apk") || name.startsWith(".")) {
            throw new FileNotFoundException("Unknown file");
        }
        File file = new File(directory(getContext()), name);
        if (!file.isFile()) throw new FileNotFoundException("Unknown file");
        return file;
    }

    @Override public boolean onCreate() {
        return true;
    }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("Read-only");
        return ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] arguments, String order) {
        try {
            File file = file(uri);
            MatrixCursor cursor = new MatrixCursor(new String[] { OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE });
            cursor.addRow(new Object[] { file.getName(), file.length() });
            return cursor;
        } catch (FileNotFoundException missing) {
            return null;
        }
    }

    @Override public String getType(Uri uri) {
        return TYPE;
    }

    @Override public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException("Read-only");
    }

    @Override public int delete(Uri uri, String selection, String[] arguments) {
        throw new UnsupportedOperationException("Read-only");
    }

    @Override public int update(Uri uri, ContentValues values, String selection, String[] arguments) {
        throw new UnsupportedOperationException("Read-only");
    }
}
