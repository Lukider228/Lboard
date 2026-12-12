package android.widget;
import android.content.Context;
import android.graphics.Typeface;
import android.view.View;
public class TextView extends View {
  public TextView(Context c) { super(c); }
  public void setText(CharSequence text) {}
  public CharSequence getText() { return ""; }
  public void setTextColor(int color) {}
  public void setTextSize(float size) {}
  public void setGravity(int g) {}
  public void setTypeface(Typeface t) {}
  public void setLineSpacing(float add, float mult) {}
  public void setAllCaps(boolean b) {}
  public void setHint(CharSequence hint) {}
  public void setLetterSpacing(float s) {}
  public void setMaxLines(int n) {}
  public void setHintTextColor(int color) {}
  public void setMinHeight(int h) {}
  public void setSingleLine() {}
  public void setInputType(int type) {}
  public void setImeOptions(int imeOptions) {}
  public void setTextIsSelectable(boolean b) {}
  public void setIncludeFontPadding(boolean b) {}
  public void setEllipsize(android.text.TextUtils.TruncateAt where) {}
  public void setMinWidth(int px) {}
  public void setShadowLayer(float radius, float dx, float dy, int color) {}
  public void setLines(int lines) {}
  public void setPaintFlags(int flags) {}
}
