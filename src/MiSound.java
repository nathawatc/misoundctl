import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;

final class MiSound implements AutoCloseable {
    private static final int EQ_LEVEL = 2;
    private static final int MISOUND_ENABLE = 25;
    final String unverifiedBuild;
    private final Object effect;
    private final Method release;
    private final Method control;
    private final Method enabled;
    private final Method level;
    private final Method scenario;
    private final Method setter;

    MiSound(Class<?> type, Command command) throws ReflectiveOperationException {
        boolean status = command.name.equals("status");
        boolean switching = command.isSwitch();
        boolean gainWrite = command.gains.length != 0;
        boolean writing = switching || gainWrite || command.scenario != null;
        unverifiedBuild = writing ? unverifiedBuild() : null;
        // Resolve everything, especially release(), before acquiring a session-0 handle.
        release = type.getMethod("release");
        control = status || writing ? type.getMethod("hasControl") : null;
        enabled = status || switching ? getter(type, status, "getEnabled", boolean.class) : null;
        level = status || gainWrite || command.name.equals("get")
                ? getter(type, status, "getLevel", float.class, int.class) : null;
        scenario = status || command.name.equals("scenario") ? getter(type, status, "getScenario", int.class) : null;
        if (command.scenario != null) {
            setter = vendorMethod(type, "setScenario", int.class);
        } else if (switching || gainWrite) {
            // Generic AudioEffect.setParameter alone does not establish vendor support.
            if (unverifiedBuild != null) {
                if (switching) vendorMethod(type, "setEnabled", boolean.class);
                else vendorMethod(type, "setLevel", int.class, float.class);
            }
            setter = switching ? type.getMethod("setParameter", int.class, int.class)
                    : type.getMethod("setParameter", int[].class, byte[].class);
            if (setter.getReturnType() != int.class || Modifier.isStatic(setter.getModifiers())) {
                throw new NoSuchMethodException("incompatible setParameter");
            }
        } else {
            setter = null;
        }
        effect = type.getConstructor(int.class, int.class).newInstance(0, 0);
    }

    private static String unverifiedBuild() throws ReflectiveOperationException {
        String device = (String) Class.forName("android.os.Build").getField("DEVICE").get(null);
        String version = (String) Class.forName("android.os.Build$VERSION").getField("INCREMENTAL").get(null);
        if ("stone".equals(device) && "V816.0.12.0.ULUMIXM".equals(version)) return null;
        return device + " " + version;
    }

    private static Method vendorMethod(Class<?> type, String name, Class<?>... args) throws NoSuchMethodException {
        Method method = type.getMethod(name, args);
        // AudioEffect.getEnabled() and setEnabled() refer to AudioFlinger's separate flag.
        if (method.getDeclaringClass().getName().equals("android.media.audiofx.AudioEffect")
                || Modifier.isStatic(method.getModifiers())) {
            throw new NoSuchMethodException("not a MiSound instance method: " + name);
        }
        return method;
    }

    private static Method getter(Class<?> type, boolean optional, String name, Class<?> result, Class<?>... args)
            throws NoSuchMethodException {
        try {
            Method method = vendorMethod(type, name, args);
            if (method.getReturnType() != result) {
                throw new NoSuchMethodException("incompatible MiSound getter: " + name);
            }
            return method;
        } catch (NoSuchMethodException e) {
            if (optional) return null;
            throw e;
        }
    }

    private Object query(Method getter, Object... args) throws ReflectiveOperationException {
        if (getter == null) throw new UnsupportedOperationException("missing getter");
        try {
            return getter.invoke(effect, args);
        } catch (InvocationTargetException e) {
            if (e.getCause() instanceof IllegalArgumentException || e.getCause() instanceof IndexOutOfBoundsException) {
                throw new UnsupportedOperationException(getter.getName() + " rejected the query", e.getCause());
            }
            throw e;
        }
    }

    boolean hasControl() throws ReflectiveOperationException {
        return (boolean) control.invoke(effect);
    }

    boolean enabled() throws ReflectiveOperationException {
        return (boolean) query(enabled);
    }

    void setEnabled(boolean value) throws ReflectiveOperationException {
        // Xiaomi's setEnabled also changes AudioFlinger's independent enabled flag.
        checkStatus(
            (int) setter.invoke(effect, MISOUND_ENABLE, value ? 1 : 0)
        );
    }

    int scenario() throws ReflectiveOperationException {
        return (int) query(scenario);
    }

    void setScenario(int id) throws ReflectiveOperationException {
        setter.invoke(effect, id);
    }

    float gain(int band) throws ReflectiveOperationException {
        float value = (float) query(level, band);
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
        checkStatus((int) setter.invoke(effect, new int[]{EQ_LEVEL, band}, data));
    }

    private static void checkStatus(int result) {
        if (result != 0) throw new IllegalStateException("setParameter returned " + result);
    }

    @Override public void close() throws ReflectiveOperationException {
        release.invoke(effect);
    }
}
