package android.view.accessibility;
// getSource() и getClassName() объявлены в AccessibilityRecord, от которого
// наследуется AccessibilityEvent. Для вызова достаточно объявить их здесь:
// во время работы ART найдёт их у родителя.
public class AccessibilityEvent {
  public int getEventType() { return 0; }
  public AccessibilityNodeInfo getSource() { return null; }
  public CharSequence getPackageName() { return null; }
  public CharSequence getClassName() { return null; }
}
