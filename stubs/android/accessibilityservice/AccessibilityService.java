package android.accessibilityservice;
import android.content.Context;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
// Настоящая иерархия: AccessibilityService -> Service -> ContextWrapper -> Context.
// Для javac важны только сигнатуры, поэтому наследуемся сразу от Context.
public class AccessibilityService extends Context {
  public void onAccessibilityEvent(AccessibilityEvent event) {}
  public void onInterrupt() {}
  protected void onServiceConnected() {}
  public AccessibilityNodeInfo getRootInActiveWindow() { return null; }
}
