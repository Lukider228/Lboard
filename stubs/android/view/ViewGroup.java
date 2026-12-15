package android.view;
import android.content.Context;
public class ViewGroup extends View {
  public void requestDisallowInterceptTouchEvent(boolean b) {}
  public void addView(View child, int index) {}
  public ViewGroup(Context c) { super(c); }
  public void addView(View v) {}
  public void addView(View v, LayoutParams p) {}
  public void addView(View v, int index, LayoutParams p) {}
  public void removeAllViews() {}
  public void removeView(View v) {}
  public View getChildAt(int index) { return null; }
  public int getChildCount() { return 0; }
  public static class LayoutParams {
    public static final int MATCH_PARENT = -1;
    public static final int WRAP_CONTENT = -2;
    public int width, height;
    public LayoutParams(int w, int h) {}
  }
  public static class MarginLayoutParams extends LayoutParams {
    public int topMargin;
    public int bottomMargin;
    public int leftMargin;
    public int rightMargin;
    public MarginLayoutParams(int w, int h) { super(w, h); }
    public void setMargins(int l, int t, int r, int b) {}
  }
}
