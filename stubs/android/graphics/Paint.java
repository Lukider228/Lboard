package android.graphics;
public class Paint {
  // встраивается компилятором: значение настоящее
  public static final int ANTI_ALIAS_FLAG = 1;
  public Paint() {}
  public Paint(int flags) {}
  public void setColor(int color) {}
  public void setAlpha(int a) {}
  public void setStyle(Style style) {}
  public void setStrokeWidth(float width) {}
  public void setStrokeCap(Cap cap) {}
  public void setStrokeJoin(Join join) {}
  public void setTextSize(float textSize) {}
  public void setTextAlign(Align align) {}
  public Typeface setTypeface(Typeface typeface) { return typeface; }
  public Shader setShader(Shader shader) { return shader; }
  public MaskFilter setMaskFilter(MaskFilter maskfilter) { return maskfilter; }
  public Xfermode setXfermode(Xfermode xfermode) { return xfermode; }
  public void setFakeBoldText(boolean fakeBoldText) {}
  public void setLetterSpacing(float letterSpacing) {}
  public float getLetterSpacing() { return 0; }
  public float getTextSize() { return 0; }
  public int breakText(String text, boolean measureForwards, float maxWidth, float[] measuredWidth) { return 0; }
  public float measureText(String text) { return 0; }
  public float descent() { return 0; }
  public float ascent() { return 0; }
  public enum Style { FILL, STROKE, FILL_AND_STROKE }
  public enum Cap { BUTT, ROUND, SQUARE }
  public enum Join { MITER, ROUND, BEVEL }
  public enum Align { LEFT, CENTER, RIGHT }
  public void setAntiAlias(boolean aa) {}
  public void setShadowLayer(float radius, float dx, float dy, int color) {}
  public void clearShadowLayer() {}
  public void getTextBounds(String text, int start, int end, Rect bounds) {}
  public float measureText(String text, int start, int end) { return 0; }
}
