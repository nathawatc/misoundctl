import java.io.PrintStream;
import java.lang.reflect.InvocationTargetException;
import java.util.StringJoiner;

public final class MiSoundCtl {
    public static void main(String[] args) {
        System.exit(run(args, System.out, System.err));
    }

    static int run(String[] args, PrintStream out, PrintStream err) {
        Command command;
        try {
            command = Command.parse(args);
        } catch (IllegalArgumentException e) {
            err.println(e.getMessage());
            return 2;
        }

        boolean status = command.name.equals("status");
        int attempted = 0;
        int verified = 0;
        String stage = "load MiSound";
        try {
            Class<?> type = Class.forName("android.media.audiofx.MiSound");
            if (status) out.println("framework: available");
            stage = "open MiSound";
            String result;
            try (MiSound effect = new MiSound(type, command)) {
                if (status) {
                    stage = "status";
                    result = "hasControl: " + effect.hasControl() + "\neffectEnabled: " + effect.enabled();
                } else if (command.isSwitch()) {
                    boolean requested = command.name.equals("enable");
                    stage = "read effect state";
                    boolean actual = effect.enabled();
                    if (actual != requested) {
                        stage = command.name;
                        if (!effect.hasControl()) throw new SecurityException("no effect control");
                        attempted++;
                        effect.setEnabled(requested);
                        stage = "verify " + command.name;
                        actual = effect.enabled();
                        if (actual != requested) throw new IllegalStateException("effectEnabled: " + actual);
                    }
                    result = "effectEnabled: " + actual;
                } else {
                    stage = "read GEQ";
                    float[] expected = effect.read();
                    for (float gain : command.gains) {
                        int band = command.first + verified;
                        stage = "control before band " + band;
                        if (!effect.hasControl()) throw new SecurityException("no effect control");
                        stage = "write band " + band;
                        attempted++;
                        effect.write(band, gain);
                        stage = "verify band " + band;
                        check(band, gain, effect.gain(band));
                        expected[band] = gain;
                        verified++;
                    }
                    if (attempted != 0) {
                        stage = "final GEQ verification";
                        float[] actual = effect.read();
                        for (int i = 0; i < actual.length; i++) check(i, expected[i], actual[i]);
                    }
                    result = format(expected);
                }
                stage = "release MiSound";
            }
            out.println(result);
            return 0;
        } catch (Exception | LinkageError e) {
            Throwable cause = unwrap(e);
            if (status && stage.equals("load MiSound")) out.println("framework: unavailable");
            int code = failureCode(cause);
            String prefix = code == 3 ? "unsupported: " : "";
            err.println(prefix + stage + ": " + cause);
            for (Throwable suppressed : e.getSuppressed()) err.println("release MiSound: " + unwrap(suppressed));
            if (attempted != 0 && command.isSwitch()) {
                err.println("effect state may have changed; check status");
                return 6;
            }
            if (attempted != 0) {
                err.println("attempted " + attempted + "/" + command.gains.length + " from band " + command.first
                        + "; individually verified " + verified + "; no rollback, check get");
                return 6;
            }
            return code;
        }
    }

    private static Throwable unwrap(Throwable e) {
        return e instanceof InvocationTargetException && e.getCause() != null ? e.getCause() : e;
    }

    private static int failureCode(Throwable e) {
        if (e instanceof SecurityException || e instanceof IllegalAccessException) return 4;
        if (e instanceof ClassNotFoundException || e instanceof NoSuchMethodException || e instanceof NoSuchFieldException
                || e instanceof UnsupportedOperationException || e instanceof NumberFormatException || e instanceof LinkageError) return 3;
        return 5;
    }

    private static void check(int band, float expected, float actual) {
        if (actual != expected) {
            throw new IllegalStateException("band " + band + ": requested " + expected + ", read " + actual);
        }
    }

    private static String format(float[] gains) {
        StringJoiner line = new StringJoiner(" ");
        for (float gain : gains) line.add(Float.toString(gain));
        return line.toString();
    }
}
