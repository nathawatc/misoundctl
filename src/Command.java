import java.math.BigDecimal;

final class Command {
    static final int BANDS = 10;
    // Tested endpoints, not a claim about the DSP's hard limits.
    private static final BigDecimal LIMIT = new BigDecimal("12.01");
    static final String USAGE = "usage: misoundctl status | enable | disable | get | set BAND GAIN | set G0 ... G9 | reset";

    final String name;
    final int first;
    final float[] gains;

    private Command(String name, int first, float[] gains) {
        this.name = name;
        this.first = first;
        this.gains = gains;
    }

    boolean isSwitch() {
        return name.equals("enable") || name.equals("disable");
    }

    static Command parse(String[] args) {
        if (args.length == 1) {
            switch (args[0]) {
                case "status":
                case "enable":
                case "disable":
                case "get": return new Command(args[0], 0, new float[0]);
                case "reset": return new Command("reset", 0, new float[BANDS]);
            }
        }
        if ((args.length != 3 && args.length != BANDS + 1) || !args[0].equals("set")) {
            throw new IllegalArgumentException(USAGE);
        }
        int first = 0;
        if (args.length == 3) {
            if (!args[1].matches("[0-9]")) throw new IllegalArgumentException("band must be 0–9");
            first = Integer.parseInt(args[1]);
        }
        float[] gains = new float[args.length == 3 ? 1 : BANDS];
        for (int i = 0; i < gains.length; i++) {
            String text = args[args.length - gains.length + i];
            if (!text.matches("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)")) {
                throw new IllegalArgumentException("band " + (first + i) + ": expected a decimal gain");
            }
            BigDecimal value = new BigDecimal(text);
            if (value.abs().compareTo(LIMIT) > 0 || value.stripTrailingZeros().scale() > 2) {
                throw new IllegalArgumentException("band " + (first + i) + ": expected ±" + LIMIT + " dB in 0.01 dB steps");
            }
            gains[i] = value.floatValue();
        }
        return new Command("set", first, gains);
    }
}
