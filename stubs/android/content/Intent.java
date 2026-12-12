package android.content;
public class Intent {
  public static final int FLAG_ACTIVITY_NEW_TASK = 268435456;
  public Intent() {}
  public Intent(String action) {}
  public Intent setClassName(String pkg, String cls) { return this; }
  public Intent setAction(String a) { return this; }
  public Intent putExtra(String k, String v) { return this; }
  public Intent putExtra(String k, String[] v) { return this; }
  public Intent putExtra(String k, boolean v) { return this; }
  public Intent addFlags(int f) { return this; }
  public int getIntExtra(String name, int defaultValue) { return 0; }
  public String getStringExtra(String name) { return null; }
  public Intent setFlags(int f) { return this; }
  public static final String ACTION_GET_CONTENT = "android.intent.action.GET_CONTENT";
  public static final String CATEGORY_OPENABLE = "android.intent.category.OPENABLE";
  public Intent setType(String type) { return this; }
  public Intent addCategory(String category) { return this; }
  public android.net.Uri getData() { return null; }
  public Intent(android.content.Context c, Class<?> cls) {}
  public Intent(String action, android.net.Uri uri) {}
}
