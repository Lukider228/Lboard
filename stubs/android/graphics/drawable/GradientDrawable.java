package android.graphics.drawable;
public class GradientDrawable extends Drawable {
  public static final int RECTANGLE = 0;
  public static final int OVAL = 1;
  public GradientDrawable() {}
  public GradientDrawable(Orientation orientation, int[] colors) {}
  public void setColors(int[] colors) {}
  public void setOrientation(Orientation orientation) {}
  public void setCornerRadii(float[] radii) {}
  public enum Orientation { TOP_BOTTOM, TR_BL, RIGHT_LEFT, BR_TL, BOTTOM_TOP, BL_TR, LEFT_RIGHT, TL_BR }
  public void setColor(int c) {}
  public void setCornerRadius(float r) {}
  public void setStroke(int w, int c) {}
  public void setShape(int s) {}
}
