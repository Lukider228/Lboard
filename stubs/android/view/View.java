package android.view;
import android.content.Context;
import android.graphics.drawable.Drawable;
public class View implements Drawable.Callback {
  public final boolean requestFocus() { return false; }
  public boolean isShown() { return false; }
  public static final int VISIBLE = 0;
  public static final int GONE = 8;
  // встраивается компилятором: значение настоящее
  public static final int INVISIBLE = 4;
  public View(Context c) {}
  protected void onAttachedToWindow() {}
  public void postOnAnimation(Runnable action) {}

  protected boolean verifyDrawable(Drawable who) { return false; }
  public void invalidateDrawable(Drawable drawable) {}
  public void scheduleDrawable(Drawable who, Runnable what, long when) {}
  public void unscheduleDrawable(Drawable who, Runnable what) {}
  public void setVisibility(int v) {}
  public int getVisibility() { return 0; }
  public void setBackgroundColor(int c) {}
  public void setBackground(Drawable d) {}
  public void setPadding(int l, int t, int r, int b) {}
  public void setAlpha(float a) {}
  public void setHorizontalScrollBarEnabled(boolean e) {}
  public void setVerticalScrollBarEnabled(boolean e) {}
  public void setScaleX(float s) {}
  public void setPivotX(float p) {}
  public void setEnabled(boolean e) {}
  public void setMinimumWidth(int w) {}
  public void setStateListAnimator(android.animation.StateListAnimator a) {}
  public void setMinimumHeight(int h) {}
  public boolean isEnabled() { return true; }
  public void setLayoutParams(ViewGroup.LayoutParams p) {}
  public void setOnClickListener(OnClickListener l) {}
  public boolean post(Runnable r) { return true; }
  public interface OnClickListener { void onClick(View v); }
  public interface OnFocusChangeListener { void onFocusChange(View v, boolean hasFocus); }
  public void setOnFocusChangeListener(OnFocusChangeListener l) {}
  public void clearFocus() {}
  // встраивается компилятором: значение настоящее
  public static final int LAYER_TYPE_SOFTWARE = 1;
  protected void onDraw(android.graphics.Canvas canvas) {}
  protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {}
  protected final void setMeasuredDimension(int measuredWidth, int measuredHeight) {}
  public void invalidate() {}
  public void scrollTo(int x, int y) {}
  public void postInvalidateOnAnimation() {}
  public void postInvalidateDelayed(long delayMilliseconds) {}
  public void setScaleY(float s) {}
  public void setTranslationX(float t) {}
  public void setTranslationY(float t) {}
  public float getTranslationY() { return 0; }
  public void setTranslationZ(float z) {}
  public final int getTop() { return 0; }
  public WindowInsets getRootWindowInsets() { return null; }
  public void getLocationOnScreen(int[] out) {}
  public final int getBottom() { return 0; }
  public final int getRight() { return 0; }
  public final int getLeft() { return 0; }
  public float getAlpha() { return 1f; }
  public void setPivotY(float p) {}
  public ViewPropertyAnimator animate() { return null; }
  public interface OnTouchListener { boolean onTouch(View v, MotionEvent event); }
  public void setOnTouchListener(OnTouchListener l) {}
  public void setClickable(boolean c) {}
  public boolean performClick() { return false; }
  public void bringToFront() {}
  public void setLayerType(int layerType, android.graphics.Paint paint) {}

  public final int getWidth() { return 0; }
  public final int getHeight() { return 0; }
  public boolean postDelayed(Runnable action, long delayMillis) { return true; }
  public boolean removeCallbacks(Runnable action) { return true; }
  protected void onWindowVisibilityChanged(int visibility) { }
  public int getWindowVisibility() { return VISIBLE; }
  public void setTag(Object tag) {}
  public Object getTag() { return null; }
  public void setContentDescription(CharSequence contentDescription) {}
  public static class MeasureSpec {
    public static int getSize(int measureSpec) { return 0; }
    public static int getMode(int measureSpec) { return 0; }
  }
  public android.content.Context getContext() { return null; }
  public boolean onTouchEvent(MotionEvent event) { return false; }
  protected void onSizeChanged(int w, int h, int oldw, int oldh) {}
  public void requestLayout() {}
  public boolean performHapticFeedback(int feedbackConstant) { return false; }
  public android.content.res.Resources getResources() { return null; }
  public void setKeepScreenOn(boolean b) {}
  protected void onDetachedFromWindow() {}
}
