package com.lumalink.transfer;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import com.lumalink.transfer.core.StoredFile;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * 只读 ContentProvider：把收件箱里的文件以 content:// 形式授权给系统安装器/播放器（Android 7+ 禁止 file:// 跨应用）。
 * URI 形如 content://com.lumalink.transfer.files/<文件名>，只允许访问收件箱里确实存在的普通文件。
 */
public final class LocalFileProvider extends ContentProvider {
    public static final String AUTHORITY = "com.lumalink.transfer.files";

    @Override
    public boolean onCreate() {
        return true;
    }

    private StoredFile resolve(Uri uri) throws FileNotFoundException {
        String name = uri.getLastPathSegment();
        if (name == null || name.length() == 0) throw new FileNotFoundException("empty name");
        AppServer server = AppServer.get(getContext());
        StoredFile f = server.getStore().findByName(name);
        if (f == null) throw new FileNotFoundException(name);
        return f;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (mode != null && mode.indexOf('r') < 0) throw new FileNotFoundException("read-only");
        StoredFile f = resolve(uri);
        File file = AppServer.get(getContext()).getStore().fileOf(f);
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri uri) {
        String name = uri.getLastPathSegment();
        if (name == null) return "application/octet-stream";
        return FileOpener.mimeOf(name, StoredFile.kindOf(name));
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        String name = uri.getLastPathSegment();
        if (name == null) return null;
        StoredFile f = AppServer.get(getContext()).getStore().findByName(name);
        if (f == null) return null;
        String[] cols = projection != null ? projection
                : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor c = new MatrixCursor(cols, 1);
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) row[i] = f.name;
            else if (OpenableColumns.SIZE.equals(cols[i])) row[i] = f.size;
        }
        c.addRow(row);
        return c;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}