package android.media;
public class AudioManager {
  public static final int STREAM_VOICE_CALL = 0;
  public static final int STREAM_MUSIC = 3;
  public static final int MODE_NORMAL = 0;
  public static final int MODE_IN_COMMUNICATION = 3;
  public boolean isWiredHeadsetOn() { return false; }
  public boolean isBluetoothA2dpOn() { return false; }
  public void setMode(int mode) {}
  public int getMode() { return 0; }
  public void setSpeakerphoneOn(boolean on) {}
  public void playSoundEffect(int effectType, float volume) {}
  public int getRingerMode() { return 2; }
}
