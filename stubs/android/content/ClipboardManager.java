package android.content;
public class ClipboardManager {
  public interface OnPrimaryClipChangedListener { void onPrimaryClipChanged(); }
  public ClipData getPrimaryClip() { return null; }
  public void setPrimaryClip(ClipData clip) {}
  public void addPrimaryClipChangedListener(OnPrimaryClipChangedListener what) {}
}
