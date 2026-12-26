import java.io.PrintStream;
import java.lang.reflect.InvocationTargetException;
import java.util.Locale;
import java.util.StringJoiner;
import java.util.concurrent.Callable;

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
                if (effect.unverifiedBuild != null) {
                    err.println("Warning: unverified MiSound write protocol on " + effect.unverifiedBuild
                            + ". Use at your own risk.");
                }
                if (status) {
                    stage = "status";
                    result = "hasControl: " + effect.hasControl()
                            + "\neffectEnabled: " + probe(effect::enabled)
                            + "\nscenario: " + probe(() -> Command.scenarioName(effect.scenario()))
                            + "\neqGains: " + probe(() -> csv(effect.read()));
                } else if (command.name.equals("scenario")) {
                    stage = "read scenario";
                    int actual = effect.scenario();
                    result = Command.scenarioName(actual);
                    if (command.scenario != null && command.scenario != actual) {
                        stage = "set scenario";
                        if (!effect.hasControl()) throw new SecurityException("no effect control");
                        attempted++;
                        effect.setScenario(command.scenario);
                        stage = "verify scenario";
                        actual = effect.scenario();
                        result = Command.scenarioName(actual);
                        if (actual != command.scenario) {
                            throw new IllegalStateException("requested " + Command.scenarioName(command.scenario) + ", read " + result);
                        }
                    }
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
                    float[] actual = effect.read();
                    for (float gain : command.gains) {
                        int band = verified;
                        stage = "control before band " + band;
                        if (!effect.hasControl()) throw new SecurityException("no effect control");
                        stage = "write band " + band;
                        attempted++;
                        effect.write(band, gain);
                        stage = "verify band " + band;
                        check(band, gain, effect.gain(band));
                        verified++;
                    }
                    if (attempted != 0) {
                        stage = "final GEQ verification";
                        actual = effect.read();
                        for (int i = 0; i < actual.length; i++) check(i, command.gains[i], actual[i]);
                        result = csv(actual);
                    } else {
                        result = bands(actual);
                    }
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
            if (attempted != 0 && command.scenario != null) {
                err.println("scenario may have changed; check scenario");
                return 6;
            }
            if (attempted != 0 && command.isSwitch()) {
                err.println("effect state may have changed; check status");
                return 6;
            }
            if (attempted != 0) {
                err.println("attempted " + attempted + "/" + command.gains.length
                        + "; individually verified " + verified + "; no rollback, check eq get");
                return 6;
            }
            return code;
        }
    }

    private static String probe(Callable<?> read) throws Exception {
        try {
            return read.call().toString();
        } catch (Exception | LinkageError e) {
            if (failureCode(unwrap(e)) == 3) return "unsupported";
            throw e;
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

    private static String bands(float[] gains) {
        StringJoiner rows = new StringJoiner("\n");
        rows.add("Band  Ref (Hz)  Gain (dB)");
        for (int i = 0; i < gains.length; i++) {
            rows.add(String.format(Locale.ROOT, "%4d  %8d  %9s", i, Command.REFERENCE_HZ[i], gains[i]));
        }
        return rows.toString();
    }

    private static String csv(float[] gains) {
        StringJoiner line = new StringJoiner(",");
        for (float gain : gains) line.add(Float.toString(gain));
        return line.toString();
    }
}
