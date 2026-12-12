package android.graphics.drawable;
public class Drawable {
  public interface Callback {
    void invalidateDrawable(Drawable who);
    void scheduleDrawable(Drawable who, Runnable what, long when);
    void unscheduleDrawable(Drawable who, Runnable what);
  }
  public void setBounds(int left, int top, int right, int bottom) {}
  public void draw(android.graphics.Canvas canvas) {}
  public final void setCallback(Callback cb) {}
  public int getIntrinsicWidth() { return -1; }
  public int getIntrinsicHeight() { return -1; }
  public void setAlpha(int alpha) {}
}
