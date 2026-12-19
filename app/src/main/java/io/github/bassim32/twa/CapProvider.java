package io.github.bassim32.twa;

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
 * v1.68.0: يقدّم ملف صورة الكاميرا المؤقت فقط (cache/cap/cap_<رقم>.jpg) لتطبيق الكاميرا ليكتب فيه ولصفحة الويب لتقرأه.
 * بدون مكتبة androidx. غير مصدَّر: الوصول فقط عبر منح مؤقت للرابط نفسه.
 */
public class CapProvider extends ContentProvider {
    private File fileOf(Uri u) throws FileNotFoundException {
        String n = u.getLastPathSegment();
        if (n == null || !n.matches("cap_\\d{1,20}\\.jpg")) throw new FileNotFoundException();
        return new File(new File(getContext().getCacheDir(), "cap"), n);
    }
    @Override public boolean onCreate() { return true; }
    @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
        File f = fileOf(u);
        if (mode.contains("w")) { File d = f.getParentFile(); if (d != null) d.mkdirs(); }
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.parseMode(mode));
    }
    @Override public String getType(Uri u) { return "image/jpeg"; }
    @Override public Cursor query(Uri u, String[] proj, String sel, String[] args, String sort) {
        try {
            File f = fileOf(u);
            String[] cols = proj != null ? proj : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
            MatrixCursor c = new MatrixCursor(cols, 1);
            Object[] row = new Object[cols.length];
            for (int i = 0; i < cols.length; i++) row[i] = OpenableColumns.SIZE.equals(cols[i]) ? (Object) f.length() : (OpenableColumns.DISPLAY_NAME.equals(cols[i]) ? f.getName() : null);
            c.addRow(row);
            return c;
        } catch (Exception e) { return null; }
    }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
