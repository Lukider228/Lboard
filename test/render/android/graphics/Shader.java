package android.graphics;
public abstract class Shader {
  public enum TileMode { CLAMP, REPEAT, MIRROR }
  abstract java.awt.Paint awt();
  static java.awt.Color col(int c) { return new java.awt.Color((c >> 16) & 255, (c >> 8) & 255, c & 255, (c >>> 24)); }
  static float[] fr(float[] pos, int n) {
    float[] f = new float[n];
    for (int i = 0; i < n; i++) f[i] = pos != null ? pos[i] : (n == 1 ? 0 : i / (float) (n - 1));
    for (int i = 1; i < n; i++) if (f[i] <= f[i - 1]) f[i] = Math.min(1f, f[i - 1] + 1e-4f);
    return f;
  }
}
