package android.media;
public class SoundPool {
  public static class Builder {
    public Builder() {}
    public Builder setMaxStreams(int maxStreams) { return this; }
    public Builder setAudioAttributes(AudioAttributes attributes) { return this; }
    public SoundPool build() { return null; }
  }
  public int load(String path, int priority) { return 0; }
  public final int play(int soundID, float leftVolume, float rightVolume, int priority, int loop, float rate) { return 0; }
  public final void release() {}
}
