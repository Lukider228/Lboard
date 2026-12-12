package android.graphics;
public class RadialGradient extends Shader {
  final float cx, cy, r; final int[] cols; final float[] pos;
  public RadialGradient(float cx, float cy, float r, int c0, int c1, TileMode m) { this(cx, cy, r, new int[] { c0, c1 }, null, m); }
  public RadialGradient(float cx, float cy, float r, int[] c, float[] p, TileMode m) { this.cx = cx; this.cy = cy; this.r = Math.max(0.01f, r); cols = c; pos = p; }
  java.awt.Paint awt() {
    java.awt.Color[] cs = new java.awt.Color[cols.length];
    for (int i = 0; i < cs.length; i++) cs[i] = col(cols[i]);
    return new java.awt.RadialGradientPaint(cx, cy, r, fr(pos, cols.length), cs);
  }
}
