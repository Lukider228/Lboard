package android.view.inputmethod;
import android.widget.inline.InlinePresentationSpec;
import java.util.List;
public final class InlineSuggestionsRequest {
  public static final class Builder {
    public Builder(List<InlinePresentationSpec> specs) { }
    public Builder setMaxSuggestionCount(int n) { return this; }
    public InlineSuggestionsRequest build() { return null; }
  }
}
