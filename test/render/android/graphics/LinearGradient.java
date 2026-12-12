package android.graphics;
import java.awt.MultipleGradientPaint;
public class LinearGradient extends Shader {
  final float x0, y0, x1, y1; final int[] cols; final float[] pos;
  public LinearGradient(float x0, float y0, float x1, float y1, int c0, int c1, TileMode m) { this(x0, y0, x1, y1, new int[] { c0, c1 }, null, m); }
  public LinearGradient(float x0, float y0, float x1, float y1, int[] c, float[] p, TileMode m) { this.x0 = x0; this.y0 = y0; this.x1 = x1; this.y1 = y1; cols = c; pos = p; }
  java.awt.Paint awt() {
    java.awt.Color[] cs = new java.awt.Color[cols.length];
    for (int i = 0; i < cs.length; i++) cs[i] = col(cols[i]);
    float ex = x1, ey = y1; if (ex == x0 && ey == y0) ex += 0.01f;
    return new java.awt.LinearGradientPaint(x0, y0, ex, ey, fr(pos, cols.length), cs, MultipleGradientPaint.CycleMethod.NO_CYCLE);
  }
}
