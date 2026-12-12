package android.graphics;
public class Path {
  public Path() {}
  public void moveTo(float x, float y) {}
  public void lineTo(float x, float y) {}
  public void quadTo(float x1, float y1, float x2, float y2) {}
  public void cubicTo(float x1, float y1, float x2, float y2, float x3, float y3) {}
  public void arcTo(RectF oval, float startAngle, float sweepAngle) {}
  public void addCircle(float x, float y, float radius, Direction dir) {}
  public void close() {}
  public enum Direction { CW, CCW }
  public enum FillType { WINDING, EVEN_ODD, INVERSE_WINDING, INVERSE_EVEN_ODD }
  public void setFillType(FillType ft) {}
  public void reset() {}
  public void addRoundRect(RectF rect, float rx, float ry, Path.Direction dir) {}
  public void addOval(RectF oval, Path.Direction dir) {}
}
