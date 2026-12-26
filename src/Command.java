import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;

final class Command {
    // Reference labels from Xiaomi SPEffectGeqView, not measured stone filter centers.
    static final int[] REFERENCE_HZ = {141, 234, 469, 844, 1300, 2200, 3700, 5800, 9000, 13800};
    static final int BANDS = REFERENCE_HZ.length;
    // Tested endpoints, not a claim about the DSP's hard limits.
    private static final BigDecimal LIMIT = new BigDecimal("12.01");
    // Index matches the MISOUND_SCENARIO_* constants on stone.
    private static final List<String> SCENARIOS = Arrays.asList("default", "music", "movie", "vocal", "auto");
    static final String USAGE = "usage: misoundctl status | enable | disable"
            + "\n       misoundctl eq get | set G0,G1,...,G9 | reset"
            + "\n       misoundctl scenario [reset|" + String.join("|", SCENARIOS) + "]"
            + "\nOn untested builds, write at your own risk.";

    final String name;
    final Integer scenario;
    final float[] gains;

    private Command(String name, Integer scenario, float[] gains) {
        this.name = name;
        this.scenario = scenario;
        this.gains = gains;
    }

    boolean isSwitch() {
        return name.equals("enable") || name.equals("disable");
    }

    static String scenarioName(int id) {
        if (id < 0 || id >= SCENARIOS.size()) throw new UnsupportedOperationException("unknown scenario ID " + id);
        return SCENARIOS.get(id);
    }

    static Command parse(String[] args) {
        if (args.length == 1) {
            switch (args[0]) {
                case "status":
                case "enable":
                case "disable":
                case "scenario": return new Command(args[0], null, new float[0]);
            }
        }
        if (args.length == 2 && args[0].equals("scenario")) {
            int id = args[1].equals("reset") ? 0 : SCENARIOS.indexOf(args[1]);
            if (id < 0) throw new IllegalArgumentException(USAGE);
            return new Command("scenario", id, new float[0]);
        }
        if (args.length < 2 || !args[0].equals("eq")) throw new IllegalArgumentException(USAGE);
        if (args.length == 2) {
            switch (args[1]) {
                case "get": return new Command("get", null, new float[0]);
                case "reset": return new Command("reset", null, new float[BANDS]);
            }
        }
        if (!args[1].equals("set")) throw new IllegalArgumentException(USAGE);
        if (args.length != 3) throw new IllegalArgumentException("eq set expects one argument with 10 comma-separated gains");
        String[] fields = args[2].split(",", -1);
        if (fields.length != BANDS) {
            throw new IllegalArgumentException("eq set expects 10 comma-separated gains, got " + fields.length);
        }
        float[] gains = new float[BANDS];
        for (int i = 0; i < BANDS; i++) {
            String text = fields[i];
            if (!text.matches("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)")) {
                throw new IllegalArgumentException("band " + i + ": expected a decimal gain");
            }
            BigDecimal value = new BigDecimal(text);
            if (value.abs().compareTo(LIMIT) > 0 || value.stripTrailingZeros().scale() > 2) {
                throw new IllegalArgumentException("band " + i + ": expected ±" + LIMIT + " dB in 0.01 dB steps");
            }
            gains[i] = value.floatValue();
        }
        return new Command("set", null, gains);
    }
}
