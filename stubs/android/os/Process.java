package android.os;
public class Process {
  public static final int THREAD_PRIORITY_URGENT_AUDIO = -19;
  public static final int THREAD_PRIORITY_AUDIO = -16;
  // встраивается компилятором: значение настоящее
  public static final int THREAD_PRIORITY_BACKGROUND = 10;
  public static void setThreadPriority(int priority) {}
}
