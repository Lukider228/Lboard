package android.graphics;
public class Typeface {
  public static final int NORMAL = 0, BOLD = 1, ITALIC = 2, BOLD_ITALIC = 3;
  public static final Typeface DEFAULT = new Typeface("Inter", 0), DEFAULT_BOLD = new Typeface("Inter", 1);
  final String fam; final int style;
  Typeface(String f, int s) { fam = f; style = s; }
  public static Typeface create(String family, int style) {
    int s = style; String f = "Inter";
    if (family != null && family.contains("medium")) { f = "Inter Medium"; }
    return new Typeface(f, s);
  }
}
