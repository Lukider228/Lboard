package android.view.accessibility;
import android.os.Bundle;
public class AccessibilityNodeInfo {
  // Значения действий — часть открытого интерфейса Android и не менялись
  // с API 18/21. Если бы число оказалось неверным, замена просто не
  // произошла бы, и это видно в журнале службы.
  public static final int ACTION_SET_TEXT = 0x00200000;
  public static final int ACTION_SET_SELECTION = 0x00020000;
  public static final String ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE =
      "ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE";
  public static final String ACTION_ARGUMENT_SELECTION_START_INT =
      "ACTION_ARGUMENT_SELECTION_START_INT";
  public static final String ACTION_ARGUMENT_SELECTION_END_INT =
      "ACTION_ARGUMENT_SELECTION_END_INT";
  public CharSequence getText() { return null; }
  public int getTextSelectionStart() { return 0; }
  public int getTextSelectionEnd() { return 0; }
  public boolean performAction(int action, Bundle arguments) { return false; }
  public boolean isEditable() { return false; }
  public boolean isFocused() { return false; }
  public void recycle() {}
  public boolean refresh() { return false; }
  public CharSequence getPackageName() { return null; }
  public CharSequence getClassName() { return null; }
}
