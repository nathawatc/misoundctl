import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;

final class MiSound implements AutoCloseable {
    private static final int EQ_LEVEL = 2;
    private final Object effect;
    private final Method release;
    private final Method control;
    private final Method enabled;
    private final Method level;
    private final Method parameter;

    MiSound(Class<?> type, Command command) throws ReflectiveOperationException {
        boolean status = command.name.equals("status");
        boolean write = command.gains.length != 0;
        // Resolve everything, especially release(), before acquiring a session-0 handle.
        release = type.getMethod("release");
        control = status || write ? type.getMethod("hasControl") : null;
        enabled = status ? type.getMethod("getEnabled") : null;
        level = status ? null : type.getMethod("getLevel", int.class);
        parameter = write ? type.getMethod("setParameter", int[].class, byte[].class) : null;
        if (!status) {
            String device = (String) Class.forName("android.os.Build").getField("DEVICE").get(null);
            String version = (String) Class.forName("android.os.Build$VERSION").getField("INCREMENTAL").get(null);
            if (!"stone".equals(device) || !"V816.0.12.0.ULUMIXM".equals(version)) {
                throw new UnsupportedOperationException("unverified GEQ protocol on " + device + " " + version);
            }
        }
        effect = type.getConstructor(int.class, int.class).newInstance(0, 0);
    }

    boolean hasControl() throws ReflectiveOperationException {
        return (boolean) control.invoke(effect);
    }

    boolean enabled() throws ReflectiveOperationException {
        return (boolean) enabled.invoke(effect);
    }

    float gain(int band) throws ReflectiveOperationException {
        float value = (float) level.invoke(effect, band);
        if (!Float.isFinite(value)) throw new UnsupportedOperationException("invalid readback at band " + band);
        return value;
    }

    float[] read() throws ReflectiveOperationException {
        float[] gains = new float[Command.BANDS];
        for (int i = 0; i < gains.length; i++) gains[i] = gain(i);
        return gains;
    }

    void write(int band, float gain) throws ReflectiveOperationException {
        // MiSound.setLevel omits the terminator; on stone, even 0.0 then read back as 0.08.
        byte[] data = (Float.toString(gain) + '\0').getBytes(StandardCharsets.US_ASCII);
        int result = (int) parameter.invoke(effect, new int[]{EQ_LEVEL, band}, data);
        if (result != 0) throw new IllegalStateException("setParameter returned " + result);
    }

    @Override public void close() throws ReflectiveOperationException {
        release.invoke(effect);
    }
}
