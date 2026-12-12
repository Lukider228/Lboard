package android.view;
import android.content.Context;
import android.graphics.Canvas;
public class View {
  public int w, h; final Context ctx; public Runnable posted;
  public View(Context c) { ctx = c; }
  public int getWidth() { return w; } public int getHeight() { return h; }
  public boolean isShown() { return true; }
  public void invalidate() {} public void postInvalidateOnAnimation() {} public void postInvalidateDelayed(long d) {}
  public boolean post(Runnable r) { posted = r; return true; }
  public android.content.res.Resources getResources() { return ctx.getResources(); }
  public Context getContext() { return ctx; }
  protected void onDraw(Canvas c) {}
  public void draw(Canvas c) { onDraw(c); }
  public boolean onTouchEvent(MotionEvent e) { return false; }
  protected void onMeasure(int a, int b) {}
  protected void setMeasuredDimension(int a, int b) { w = a; h = b; }
  public static class MeasureSpec { public static int getSize(int s) { return s; } }
  public interface OnTouchListener { boolean onTouch(View v, MotionEvent e); }
  public void setOnTouchListener(OnTouchListener l) {}
  public ViewPropertyAnimator animate() { return new ViewPropertyAnimator(); }
  public void setAlpha(float a) {} public void setTranslationY(float a) {} public void setTranslationX(float a) {} public void setScaleX(float a) {} public void setScaleY(float a) {}
}
