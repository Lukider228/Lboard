package android.media;
public class AudioRecord {
  public static final int STATE_INITIALIZED = 1;
  public static final int RECORDSTATE_RECORDING = 3;
  public AudioRecord(int source, int rate, int channels, int encoding, int bufferBytes) {}
  public static int getMinBufferSize(int rate, int channels, int encoding) { return 0; }
  public void startRecording() {}
  public void stop() {}
  public void release() {}
  public int read(short[] buf, int offset, int count) { return 0; }
  public int getState() { return 0; }
  public int getRecordingState() { return 0; }
  public int getSampleRate() { return 0; }
}
