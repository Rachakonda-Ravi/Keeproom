package in.omkar.merge;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.*;
import java.io.*;

public class Files extends ContentProvider {
  public boolean onCreate() {
    return true;
  }

  static Uri uri(File f) {
    return Uri.parse("content://in.omkar.merge.files/" + f.getName());
  }

  File file(Uri u) {
    String n = u.getLastPathSegment();
    if (n == null || !n.matches("[a-f0-9-]{36}\\.[a-z0-9]{2,6}")) throw new SecurityException();
    return new File(getContext().getFilesDir(), n);
  }

  public String getType(Uri u) {
    String s = file(u).getName();
    String mime =
        android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(s.substring(37));
    return mime == null ? "application/octet-stream" : mime;
  }

  public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
    if (!"r".equals(mode)) throw new SecurityException();
    return ParcelFileDescriptor.open(file(u), ParcelFileDescriptor.MODE_READ_ONLY);
  }

  public Cursor query(Uri u, String[] p, String s, String[] a, String o) {
    File f = file(u);
    MatrixCursor m = new MatrixCursor(new String[] {"_display_name", "_size"});
    m.addRow(new Object[] {"Keeproom-" + f.getName(), f.length()});
    return m;
  }

  public Uri insert(Uri u, ContentValues v) {
    throw new UnsupportedOperationException();
  }

  public int delete(Uri u, String s, String[] a) {
    return 0;
  }

  public int update(Uri u, ContentValues v, String s, String[] a) {
    return 0;
  }
}
