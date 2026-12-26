package android.media.audiofx;

// These inherited methods control AudioFlinger, not Xiaomi's global switch.
public class AudioEffect {
	public boolean getEnabled() { return true; }
	public int setEnabled(boolean enabled) { throw new AssertionError(); }
	public int setParameter(int key, int value) { throw new AssertionError(); }
	public int setParameter(int[] key, byte[] value) { throw new AssertionError(); }
}
