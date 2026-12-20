package android.view.inputmethod;
import android.content.Context;
import android.util.Size;
import android.widget.inline.InlineContentView;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
public final class InlineSuggestion {
  public InlineSuggestionInfo getInfo() { return null; }
  public void inflate(Context context, Size size, Executor callbackExecutor, Consumer<InlineContentView> callback) { }
}
