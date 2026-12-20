package android.content.pm;
import android.content.Intent;
public class PackageManager {
  public static final int PERMISSION_GRANTED = 0;
  public static final int PERMISSION_DENIED = -1;
  public static class NameNotFoundException extends Exception { }
  public ApplicationInfo getApplicationInfo(String packageName, int flags) throws NameNotFoundException { return null; }
  public CharSequence getApplicationLabel(ApplicationInfo info) { return null; }
  public java.util.List<ResolveInfo> queryIntentActivities(Intent intent, int flags) { return null; }
  public Intent getLaunchIntentForPackage(String packageName) { return null; }
}
