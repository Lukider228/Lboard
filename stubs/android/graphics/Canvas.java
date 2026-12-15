package android.graphics;
public class Canvas {
  public void drawArc(RectF oval, float startAngle, float sweepAngle, boolean useCenter, Paint paint) {}
  public void drawCircle(float cx, float cy, float radius, Paint paint) {}
  public void drawPath(Path path, Paint paint) {}
  public void drawLine(float startX, float startY, float stopX, float stopY, Paint paint) {}
  public void drawText(String text, float x, float y, Paint paint) {}
  public void drawRoundRect(RectF rect, float rx, float ry, Paint paint) {}
  public int saveLayer(float left, float top, float right, float bottom, Paint paint) { return 0; }
  public void restoreToCount(int saveCount) {}
  public int save() { return 0; }
  public void restore() {}
  public void rotate(float degrees, float px, float py) {}
  public void rotate(float degrees) {}
  public void translate(float dx, float dy) {}
  public void scale(float sx, float sy) {}
  public final void scale(float sx, float sy, float px, float py) {}
  public Canvas() {}
  public Canvas(Bitmap bitmap) {}
  public void drawRect(RectF rect, Paint paint) {}
  public void drawRect(float l, float t, float r, float b, Paint paint) {}
  public void drawOval(RectF oval, Paint paint) {}
  public void drawBitmapMesh(Bitmap bitmap, int meshWidth, int meshHeight, float[] verts, int vertOffset, int[] colors, int colorOffset, Paint paint) {}
  public boolean clipPath(Path path) { return true; }
  public boolean clipRect(RectF rect) { return true; }
  public boolean clipRect(float left, float top, float right, float bottom) { return true; }
  public void drawColor(int color) {}
  public void drawBitmap(Bitmap bitmap, float left, float top, Paint paint) {}
  public void drawBitmap(Bitmap bitmap, Rect src, RectF dst, Paint paint) {}
  public void drawText(String text, int start, int end, float x, float y, Paint paint) {}
}
