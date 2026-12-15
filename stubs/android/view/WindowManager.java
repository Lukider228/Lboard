package android.view;
public interface WindowManager {
  Display getDefaultDisplay();
  class LayoutParams extends ViewGroup.LayoutParams {
    public int layoutInDisplayCutoutMode;
    public final void setFitInsetsSides(int sides) {}
    public LayoutParams() { super(-1, -1); }
  }
}
