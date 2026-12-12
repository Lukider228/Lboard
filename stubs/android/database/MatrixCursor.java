package android.database;
public class MatrixCursor implements Cursor {
  public MatrixCursor(String[] columnNames) {}
  public void addRow(Object[] columnValues) {}
  public boolean moveToFirst() { return false; }
  public long getLong(int columnIndex) { return 0; }
  public String getString(int columnIndex) { return null; }
  public void close() {}
}
