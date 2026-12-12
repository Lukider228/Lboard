package android.media;
public class AudioTrack {
  public static final int MODE_STREAM = 1;
  public static final int STATE_INITIALIZED = 1;
  public AudioTrack(int streamType, int rate, int channels, int encoding,
                    int bufferBytes, int mode) {}
  public static int getMinBufferSize(int rate, int channels, int encoding) { return 0; }
  public void play() {}
  public void stop() {}
  public void flush() {}
  public void release() {}
  public int write(short[] buf, int offset, int count) { return 0; }
  public int getState() { return 0; }
  public int setVolume(float gain) { return 0; }
}
