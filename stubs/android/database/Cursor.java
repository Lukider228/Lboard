package android.database;
public interface Cursor extends java.io.Closeable {
  boolean moveToFirst();
  long getLong(int columnIndex);
  String getString(int columnIndex);
  void close();
}
