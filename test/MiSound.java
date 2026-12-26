package android.media.audiofx;

import java.nio.charset.StandardCharsets;

public final class MiSound {
    public static float[] gains = new float[10];
    public static int opened, closed, writes, reads, switches, switchResult;
    public static boolean enabled, ignoreSwitch;
    public static int scenario, scenarioWrites;
    public static boolean ignoreScenario, rejectScenario;
    public static int loseControlAt = -1, rejectAt = -1, mismatchAt = -1, throwAt = -1;
    public static boolean deny, failRelease, noReadback, collateral;

    public MiSound(int priority, int session) {
        assert priority == 0 && session == 0;
        if (deny) throw new SecurityException("permission denied");
        opened++;
        writes = reads = 0;
    }

    public boolean hasControl() { return writes != loseControlAt; }
    public boolean getEnabled() { return enabled; }

    public int getScenario() { return scenario; }

    public void setScenario(int id) {
        scenarioWrites++;
        if (rejectScenario) throw new UnsupportedOperationException("scenario rejected");
        if (!ignoreScenario) scenario = id;
    }

    public int setEnabled(boolean value) { throw new AssertionError("use parameter 25"); }
    public void setLevel(int band, float gain) { throw new AssertionError("use terminated EQ data"); }

    public int setParameter(int key, int value) {
        assert key == 25 && (value == 0 || value == 1);
        switches++;
        if (!ignoreSwitch) enabled = value == 1;
        return switchResult;
    }

    public float getLevel(int band) {
        reads++;
        if (noReadback) throw new UnsupportedOperationException("no readback");
        return gains[band];
    }

    public int setParameter(int[] key, byte[] data) {
        assert key.length == 2 && key[0] == 2;
        assert data[data.length - 1] == 0;
        assert reads >= 10;
        writes++;
        int band = key[1];
        if (band == rejectAt) return -4;
        if (band == throwAt) throw new IllegalStateException("vendor failure");
        float value = Float.parseFloat(new String(data, 0, data.length - 1, StandardCharsets.US_ASCII));
        gains[band] = band == mismatchAt ? value + 0.01f : value;
        if (collateral && band == 9) gains[0] = 1;
        return 0;
    }

    public void release() {
        closed++;
        if (failRelease) throw new IllegalStateException("release failed");
    }
}
