package android.content;
import android.content.pm.PackageManager;
import android.content.res.Resources;
public class Context {
  public static final int MODE_PRIVATE = 0;
  public ComponentName startService(Intent service) { return null; }
  public ComponentName startForegroundService(Intent service) { return null; }
  public Intent registerReceiver(BroadcastReceiver receiver, IntentFilter filter) { return null; }
  public void startActivity(Intent intent) {}
  public PackageManager getPackageManager() { return null; }
  public java.util.concurrent.Executor getMainExecutor() { return null; }
  public Resources getResources() { return null; }
  public String getPackageName() { return ""; }
  public static final String AUDIO_SERVICE = "audio";
  public Object getSystemService(String name) { return null; }
  public int checkSelfPermission(String permission) { return -1; }
  public android.content.res.AssetManager getAssets() { return null; }
  public SharedPreferences getSharedPreferences(String name, int mode) { return null; }
  public java.io.File getFilesDir() { return null; }
  public java.io.File getCacheDir() { return null; }
  public java.io.File[] getExternalMediaDirs() { return null; }
  public Context getApplicationContext() { return null; }
  public ContentResolver getContentResolver() { return null; }
}
