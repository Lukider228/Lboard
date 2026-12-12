package android.graphics;
public class RectF {
  public float left;
  public float top;
  public float right;
  public float bottom;
  public RectF() {}
  public RectF(float left, float top, float right, float bottom) {}
  public RectF(RectF r) {}
  public void set(RectF src) {}
  public final boolean isEmpty() { return false; }
  public void setEmpty() {}
  public void set(float left, float top, float right, float bottom) {}
  public final float width() { return 0; }
  public final float height() { return 0; }
  public final float centerX() { return 0; }
  public final float centerY() { return 0; }
  public boolean contains(float x, float y) { return false; }
  public void inset(float dx, float dy) {}
  public void offset(float dx, float dy) {}
}
