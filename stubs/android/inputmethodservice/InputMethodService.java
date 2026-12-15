package android.inputmethodservice;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
public class InputMethodService extends AbstractInputMethodService {
  public void onCreate() {}
  public void onDestroy() {}
  public View onCreateInputView() { return null; }
  public void onStartInput(EditorInfo attribute, boolean restarting) {}
  public void onStartInputView(EditorInfo info, boolean restarting) {}
  public void onFinishInput() {}
  public void onFinishInputView(boolean finishingInput) {}
  public void onUpdateSelection(int oldSelStart, int oldSelEnd, int newSelStart, int newSelEnd, int candidatesStart, int candidatesEnd) {}
  public boolean onEvaluateFullscreenMode() { return false; }
  public InputConnection getCurrentInputConnection() { return null; }
  public EditorInfo getCurrentInputEditorInfo() { return null; }
  public boolean sendDefaultEditorAction(boolean fromEnterKey) { return false; }
  public void sendDownUpKeyEvents(int keyEventCode) {}
  public void requestHideSelf(int flags) {}
  public final boolean switchToNextInputMethod(boolean onlyCurrentIme) { return false; }
  public final boolean switchToPreviousInputMethod() { return false; }
  public void setInputView(View view) {}
  public android.app.Dialog getWindow() { return null; }
  public void onComputeInsets(Insets outInsets) {}
  public static final class Insets {
    public int contentTopInsets, visibleTopInsets, touchableInsets;
    public final android.graphics.Region touchableRegion = new android.graphics.Region();
    // встраивается компилятором: значение настоящее
    public static final int TOUCHABLE_INSETS_REGION = 3;
  }
}
