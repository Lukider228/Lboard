package android.widget.inline;
import android.content.Context;
import android.view.ViewGroup;
public class InlineContentView extends ViewGroup {
  public InlineContentView(Context c) { super(c); }
  public boolean setZOrderedOnTop(boolean onTop) { return true; }
}
