package android.view.inputmethod;
public interface InputConnection {
  CharSequence getTextBeforeCursor(int n, int flags);
  CharSequence getTextAfterCursor(int n, int flags);
  CharSequence getSelectedText(int flags);
  int getCursorCapsMode(int reqModes);
  boolean deleteSurroundingText(int beforeLength, int afterLength);
  boolean setComposingText(CharSequence text, int newCursorPosition);
  boolean setComposingRegion(int start, int end);
  boolean finishComposingText();
  boolean commitText(CharSequence text, int newCursorPosition);
  boolean setSelection(int start, int end);
  boolean performEditorAction(int editorAction);
  boolean performContextMenuAction(int id);
  boolean beginBatchEdit();
  boolean endBatchEdit();
  boolean sendKeyEvent(android.view.KeyEvent event);
  boolean commitContent(InputContentInfo inputContentInfo, int flags, android.os.Bundle opts);
}
