package android.graphics;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.*;
import java.util.ArrayList;
public class Canvas {
  public final Graphics2D g;
  final ArrayList<Object[]> stack = new ArrayList<>();
  public Canvas(BufferedImage b) {
    g = b.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
    g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
  }
  public int save() { stack.add(new Object[] { g.getTransform(), g.getClip() }); return stack.size(); }
  public void restore() { Object[] s = stack.remove(stack.size() - 1); g.setTransform((AffineTransform) s[0]); g.setClip((Shape) s[1]); }
  public void restoreToCount(int n) { while (stack.size() >= n && !stack.isEmpty()) restore(); }
  public void scale(float sx, float sy, float px, float py) { g.translate(px, py); g.scale(sx, sy); g.translate(-px, -py); }
  public void scale(float sx, float sy) { g.scale(sx, sy); }
  public void translate(float x, float y) { g.translate(x, y); }
  public void rotate(float d, float px, float py) { g.rotate(Math.toRadians(d), px, py); }
  public void rotate(float d) { g.rotate(Math.toRadians(d)); }
  public boolean clipPath(Path p) { g.clip(p.p); return true; }
  public boolean clipRect(float l, float t, float r, float b) { g.clip(new Rectangle2D.Float(l, t, r - l, b - t)); return true; }
  public boolean clipRect(RectF r) { return clipRect(r.left, r.top, r.right, r.bottom); }
  void fill(Shape s, Paint p) {
    Composite oc = g.getComposite();
    float a = (p.color >>> 24) / 255f;
    if (p.shR > 0) {                                   // тень: размытая копия формы со сдвигом
      int sa = p.shC >>> 24; java.awt.Color sc = new java.awt.Color((p.shC >> 16) & 255, (p.shC >> 8) & 255, p.shC & 255);
      int steps = 6;
      for (int i = steps; i >= 1; i--) {
        float grow = p.shR * i / steps;
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.min(1f, sa / 255f * a / steps * 1.3f)));
        g.setColor(sc);
        AffineTransform at = AffineTransform.getTranslateInstance(p.shDx, p.shDy);
        g.setStroke(new BasicStroke(grow * 2, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        Shape sh = at.createTransformedShape(s);
        g.fill(sh); g.draw(sh);
      }
    }
    if (p.shader != null) { g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, a)); g.setPaint(p.shader.awt()); }
    else { g.setComposite(AlphaComposite.SrcOver); g.setColor(new java.awt.Color((p.color >> 16) & 255, (p.color >> 8) & 255, p.color & 255, p.color >>> 24)); }
    if (p.style == Paint.Style.STROKE) {
      g.setStroke(new BasicStroke(Math.max(0.0001f, p.stroke), p.cap == Paint.Cap.ROUND ? BasicStroke.CAP_ROUND : BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
      g.draw(s);
    } else g.fill(s);
    g.setComposite(oc);
  }
  public void drawRect(float l, float t, float r, float b, Paint p) { fill(new Rectangle2D.Float(l, t, r - l, b - t), p); }
  public void drawRect(RectF r, Paint p) { drawRect(r.left, r.top, r.right, r.bottom, p); }
  public void drawRoundRect(RectF r, float rx, float ry, Paint p) { fill(new RoundRectangle2D.Float(r.left, r.top, r.width(), r.height(), 2 * rx, 2 * ry), p); }
  public void drawCircle(float x, float y, float r, Paint p) { fill(new Ellipse2D.Float(x - r, y - r, 2 * r, 2 * r), p); }
  public void drawLine(float a, float b, float c, float d, Paint p) { Paint.Style s = p.style; p.style = Paint.Style.STROKE; fill(new Line2D.Float(a, b, c, d), p); p.style = s; }
  public void drawPath(Path path, Paint p) { fill(path.p, p); }
  public void drawText(String s, float x, float y, Paint p) {
    Font f = p.font();
    float w = p.measureText(s);
    float x0 = p.align == Paint.Align.CENTER ? x - w / 2 : p.align == Paint.Align.RIGHT ? x - w : x;
    Shape glyphs = f.createGlyphVector(g.getFontRenderContext(), s).getOutline(x0, y);
    fill(glyphs, p);
  }
}
