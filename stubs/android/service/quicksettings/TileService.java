package android.service.quicksettings;
import android.content.Context;
import android.content.Intent;
// Настоящая иерархия: TileService -> Service -> ContextWrapper -> Context.
public class TileService extends Context {
  public void onStartListening() {}
  public void onStopListening() {}
  public void onClick() {}
  public final Tile getQsTile() { return null; }
  public final void startActivityAndCollapse(Intent intent) {}
}
