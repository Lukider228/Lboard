package android.app;
import android.content.Context;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
public class Activity extends Context {
  public static final int RESULT_OK = -1;
  protected void onCreate(Bundle savedInstanceState) {}
  protected void onResume() {}
  protected void onDestroy() { }
  protected void onPause() {}
  public void setContentView(View view) {}
  public Window getWindow() { return null; }
  public void onBackPressed() {}
  public void runOnUiThread(Runnable r) {}
  public void finish() {}
  public android.content.Intent getIntent() { return null; }
  public void requestPermissions(String[] permissions, int requestCode) {}
  public void onWindowFocusChanged(boolean hasFocus) {}
  public void startActivityForResult(android.content.Intent intent, int requestCode) {}
  protected void onActivityResult(int requestCode, int resultCode, android.content.Intent data) {}
  public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {}
  public boolean shouldShowRequestPermissionRationale(String permission) { return false; }
}
