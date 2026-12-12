package dev.lukider.lboard;
import android.content.Context;
import android.graphics.Canvas;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Стенд: рисует кадры интро и выбора из нескольких тем же кодом, что в приложении. */
public class Render {
  static BufferedImage frame(android.view.View v, int w, int h, int bg) {
    BufferedImage b = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
    Graphics2D g = b.createGraphics(); g.setColor(new Color(bg, true)); g.fillRect(0, 0, w, h); g.dispose();
    v.w = w; v.h = h;
    v.draw(new Canvas(b));
    return b;
  }
  static void tile(java.util.List<BufferedImage> fr, java.util.List<String> labels, int cols, float scale, String out) throws Exception {
    int fw = Math.round(fr.get(0).getWidth() * scale), fh = Math.round(fr.get(0).getHeight() * scale);
    int rows = (fr.size() + cols - 1) / cols;
    BufferedImage t = new BufferedImage(cols * (fw + 4), rows * (fh + 4), BufferedImage.TYPE_INT_RGB);
    Graphics2D g = t.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    g.setColor(new Color(0x303030)); g.fillRect(0, 0, t.getWidth(), t.getHeight());
    for (int i = 0; i < fr.size(); i++) {
      int x = (i % cols) * (fw + 4), y = (i / cols) * (fh + 4);
      g.drawImage(fr.get(i), x, y, fw, fh, null);
      g.setColor(Color.YELLOW); g.setFont(new Font("DejaVu Sans", Font.PLAIN, 12)); g.drawString(labels.get(i), x + 3, y + 13);
    }
    ImageIO.write(t, "png", new File(out));
  }
  public static void main(String[] a) throws Exception {
    String what = a[0];
    Context ctx = new Context();
    if (what.equals("intro")) {
      float from = Float.parseFloat(a[1]), to = Float.parseFloat(a[2]), step = Float.parseFloat(a[3]);
      int W = 1220 / 2, H = 2712 / 2; Context.DENSITY = 2.75f / 2;
      IntroView iv = new IntroView(ctx, true, () -> {});
      Clock.t = 1_000_000_000L;
      frame(iv, W, H, 0xFF0A0907);                      // первый кадр ставит начало
      java.util.List<BufferedImage> fr = new java.util.ArrayList<>(); java.util.List<String> lb = new java.util.ArrayList<>();
      for (float T = from; T <= to + 1e-4f; T += step) {
        Clock.t = 1_000_000_000L + (long) (T * 1e9);
        BufferedImage f = frame(iv, W, H, 0xFF20201C);
        if (a.length > 7) f = f.getSubimage(Math.round(W * 0.22f), Math.round(H * 0.27f), Math.round(W * 0.56f), Math.round(H * 0.33f));
        fr.add(f); lb.add(String.format("%.2f", T));
      }
      tile(fr, lb, Integer.parseInt(a[4]), Float.parseFloat(a[5]), a[6]);
    } else if (what.equals("demos")) {
      Context.DENSITY = 2.75f * 2;
      int W = Math.round(74 * Context.DENSITY), H = Math.round(40 * Context.DENSITY);
      String[] kinds = { "auto", "sugg", "next", "phrase", "forms", "touch", "caps", "capsDot", "dot", "pairs", "brackets", "holdWords" };
      java.util.List<BufferedImage> fr = new java.util.ArrayList<>(); java.util.List<String> lb = new java.util.ArrayList<>();
      for (String k : kinds) {
        Clock.t = 1_000_000_000L;
        Ui.Toggle tg = new Ui.Toggle(ctx, true);
        Demos d = new Demos(ctx, k, tg);
        for (int ms = 0; ms < 3200; ms += 400) {
          Clock.t = 1_000_000_000L + ms * 1_000_000L;
          fr.add(frame(d, W, H, 0xFF15130F)); lb.add(k + " " + ms);
        }
        tg.on = false;
        fr.add(frame(d, W, H, 0xFF15130F)); lb.add(k + " выкл");
      }
      tile(fr, lb, 9, 0.6f, a[1]);
    } else if (what.equals("toggle")) {
      Context.DENSITY = 2.75f * 3;                       // крупно: видно каждую точку
      int W = Math.round(54 * Context.DENSITY), H = Math.round(32 * Context.DENSITY);
      Ui.Toggle tg = new Ui.Toggle(ctx, a[1].equals("on"));
      Clock.t = 1_000_000_000L;
      frame(tg, W, H, 0xFF0A0907);
      tg.set(!tg.on);
      long t0 = Clock.t;
      java.util.List<BufferedImage> fr = new java.util.ArrayList<>(); java.util.List<String> lb = new java.util.ArrayList<>();
      for (int ms = 0; ms <= 400; ms += 25) {
        Clock.t = t0 + ms * 1_000_000L;
        fr.add(frame(tg, W, H, 0xFF0A0907)); lb.add(ms + " мс");
      }
      tile(fr, lb, 6, 0.5f, a[2]);
    } else if (what.equals("seg")) {
      Context.DENSITY = 2.75f;
      int W = 1100, H = Math.round(44 * 2.75f) + 0;
      Ui.Seg s = new Ui.Seg(ctx, new String[] { "10", "30", "50", "100" }, Integer.parseInt(a[1]), i -> {});
      Clock.t = 1_000_000_000L;
      frame(s, W, H, 0xFF0A0907);
      s.select(Integer.parseInt(a[2]));
      long t0 = Clock.t;
      java.util.List<BufferedImage> fr = new java.util.ArrayList<>(); java.util.List<String> lb = new java.util.ArrayList<>();
      for (int ms = 0; ms <= 400; ms += 25) {
        Clock.t = t0 + ms * 1_000_000L;
        BufferedImage pad = new BufferedImage(W + 80, H + 40, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = pad.createGraphics(); g.setColor(new Color(0xFF0A0907, true)); g.fillRect(0, 0, pad.getWidth(), pad.getHeight());
        g.drawImage(frame(s, W, H, 0x00000000), 40, 20, null); g.dispose();
        fr.add(pad); lb.add(ms + " мс");
      }
      tile(fr, lb, 1, 0.45f, a[3]);
    }
  }
}
