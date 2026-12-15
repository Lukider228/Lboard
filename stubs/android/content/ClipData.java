package android.content;
public class ClipData {
  public static class Item {
    public CharSequence coerceToText(Context context) { return null; }
    public android.net.Uri getUri() { return null; }
    public CharSequence getText() { return null; }
  }
  public int getItemCount() { return 0; }
  public Item getItemAt(int index) { return null; }
  public ClipDescription getDescription() { return null; }
  public static ClipData newPlainText(CharSequence label, CharSequence text) { return null; }
  public static ClipData newUri(ContentResolver resolver, CharSequence label, android.net.Uri uri) { return null; }
}
