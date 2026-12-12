package android.graphics;
public final class Bitmap {
  public enum Config { ARGB_8888 }
  public static Bitmap createBitmap(int w, int h, Bitmap.Config c) { return null; }
  public void recycle() {}
  public final boolean isRecycled() { return false; }
  public final int getWidth() { return 0; }
  public final int getHeight() { return 0; }
  public void eraseColor(int c) {}
  public Bitmap copy(Bitmap.Config config, boolean isMutable) { return null; }
  public int getPixel(int x, int y) { return 0; }
  public enum CompressFormat { JPEG, PNG, WEBP }
  public boolean compress(CompressFormat format, int quality, java.io.OutputStream stream) { return false; }
  public static Bitmap createBitmap(Bitmap source, int x, int y, int width, int height) { return null; }
  public static Bitmap createScaledBitmap(Bitmap src, int dstWidth, int dstHeight, boolean filter) { return null; }
  public static Bitmap createBitmap(Bitmap source, int x, int y, int width, int height, Matrix m, boolean filter) { return null; }
}
