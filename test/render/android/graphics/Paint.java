package android.graphics;
import java.awt.*;
import java.awt.font.TextAttribute;
import java.util.HashMap;
public class Paint {
  public enum Style { FILL, STROKE, FILL_AND_STROKE }
  public enum Align { LEFT, CENTER, RIGHT }
  public enum Cap { BUTT, ROUND, SQUARE }
  public enum Join { MITER, ROUND, BEVEL }
  int color = 0xFF000000; Shader shader; Style style = Style.FILL; float stroke = 0; Align align = Align.LEFT;
  Typeface tf = Typeface.DEFAULT; float size = 12, spacing = 0; float shR, shDx, shDy; int shC; Cap cap = Cap.BUTT;
  public Paint() {} public Paint(int flags) {}
  public void setColor(int c) { color = c; }
  public int getColor() { return color; }
  public void setAlpha(int a) { color = (color & 0x00FFFFFF) | ((Math.max(0, Math.min(255, a))) << 24); }
  public int getAlpha() { return color >>> 24; }
  public Shader setShader(Shader s) { shader = s; return s; }
  public void setStyle(Style s) { style = s; }
  public void setStrokeWidth(float w) { stroke = w; }
  public void setStrokeCap(Cap c) { cap = c; }
  public void setStrokeJoin(Join j) {}
  public void setShadowLayer(float r, float dx, float dy, int c) { shR = r; shDx = dx; shDy = dy; shC = c; }
  public void clearShadowLayer() { shR = 0; }
  public void setTextAlign(Align a) { align = a; }
  public void setTypeface(Typeface t) { tf = t; }
  public void setTextSize(float s) { size = s; }
  public float getTextSize() { return size; }
  public void setLetterSpacing(float s) { spacing = s; }
  public float getLetterSpacing() { return spacing; }
  public void setAntiAlias(boolean b) {}
  Font font() {
    HashMap<TextAttribute, Object> m = new HashMap<>();
    m.put(TextAttribute.FAMILY, tf.fam);
    m.put(TextAttribute.SIZE, size);
    m.put(TextAttribute.WEIGHT, (tf.style & 1) != 0 ? TextAttribute.WEIGHT_BOLD : (tf.fam.contains("Medium") ? TextAttribute.WEIGHT_MEDIUM : TextAttribute.WEIGHT_REGULAR));
    m.put(TextAttribute.TRACKING, spacing);
    return new Font(m);
  }
  static final java.awt.image.BufferedImage SCR = new java.awt.image.BufferedImage(4, 4, java.awt.image.BufferedImage.TYPE_INT_ARGB);
  public float measureText(String s) {
    Graphics2D g = SCR.createGraphics(); g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
    float w = (float) font().getStringBounds(s, g.getFontRenderContext()).getWidth(); g.dispose(); return w;
  }
  public float ascent() { Graphics2D g = SCR.createGraphics(); float a = -g.getFontMetrics(font()).getAscent(); g.dispose(); return a; }
  public float descent() { Graphics2D g = SCR.createGraphics(); float a = g.getFontMetrics(font()).getDescent(); g.dispose(); return a; }
}
