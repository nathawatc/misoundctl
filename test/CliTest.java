import android.media.audiofx.MiSound;
import android.os.Build;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.Arrays;

public final class CliTest {
    static String run(int expected, String... args) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int code = MiSoundCtl.run(args, new PrintStream(out), new PrintStream(err));
        assert code == expected : Arrays.toString(args) + ": " + code + " " + err;
        assert MiSound.opened == MiSound.closed;
        if (code == 0) assert err.size() == 0;
        else assert err.size() > 0 && out.size() == 0 : out;
        return (code == 0 ? out : err).toString().trim();
    }

    public static void main(String[] args) {
        run(2);
        for (String cmd : new String[]{"on", "off", "set", "GET"}) run(2, cmd);
        for (String cmd : new String[]{"status", "get", "reset", "set", "enable", "disable"}) run(2, cmd, "1");
        for (String band : new String[]{"-1", "10", "01", "2.5", "", "+1"}) run(2, "set", band, "0");
        for (String g : new String[]{"", " ", "-", "NaN", "Infinity", "-Infinity", "0x1p1", "1f", "2e2",
                "1,2", " 0", "0.001", "12.010000001", "-12.02", "12.02"}) run(2, "set", "0", g);
        run(2, "set", "1", "2", "3", "4", "5", "6", "7", "8", "9");
        run(2, "set", "1", "2", "3", "4", "5", "6", "7", "8", "9", "NaN");
        assert MiSound.opened == 0;

        Build.DEVICE = "unknown";
        run(3, "reset");
        run(3, "enable");
        assert MiSound.opened == 0;
        Build.DEVICE = "stone";
        MiSound.deny = true;
        assert run(4, "get").contains("permission denied");
        MiSound.deny = false;
        MiSound.loseControlAt = 0;
        assert run(0, "status").equals("framework: available\nhasControl: false\neffectEnabled: false");
        assert MiSound.reads == 0 && MiSound.writes == 0;
        run(4, "reset");
        assert MiSound.writes == 0;
        run(4, "enable");
        assert MiSound.switches == 0;
        MiSound.loseControlAt = -1;
        MiSound.noReadback = true;
        MiSound.gains[1] = -4.83f;
        assert run(0, "enable").equals("effectEnabled: true");
        assert run(0, "status").endsWith("effectEnabled: true");
        run(0, "enable");
        assert MiSound.switches == 1;
        assert run(0, "disable").equals("effectEnabled: false");
        run(0, "disable");
        assert MiSound.switches == 2 && MiSound.gains[1] == -4.83f;
        assert MiSound.reads == 0 && MiSound.writes == 0;
        MiSound.ignoreSwitch = true;
        assert run(6, "enable").contains("verify enable");
        MiSound.ignoreSwitch = false;
        MiSound.switchResult = -4;
        String error = run(6, "enable");
        assert error.contains("returned -4") &&
            error.contains("check status") &&
            !error.contains("band");
        MiSound.switchResult = 0;
        MiSound.failRelease = true;
        assert run(6, "disable").contains("release failed");
        MiSound.failRelease = false;
        MiSound.gains[1] = 0;
        assert run(3, "get").contains("unsupported");
        run(3, "reset");
        assert MiSound.writes == 0;
        MiSound.noReadback = false;
        MiSound.gains[0] = Float.NaN;
        run(3, "get");
        MiSound.gains[0] = 0;

        run(0, "set", "1", "-4.830");
        assert MiSound.writes == 1 && MiSound.gains[1] == -4.83f;
        assert run(0, "get").equals("0.0 -4.83 0.0 0.0 0.0 0.0 0.0 0.0 0.0 0.0");
        assert MiSound.writes == 0;
        assert run(0, "set", "-12.01", "+12.01", "-.5", ".03", "4", "5", "6", "7", "8", "9")
                .equals("-12.01 12.01 -0.5 0.03 4.0 5.0 6.0 7.0 8.0 9.0");
        assert MiSound.writes == 10;
        MiSound.loseControlAt = 2;
        assert run(6, "reset").contains("attempted 2/10 from band 0; individually verified 2");
        assert MiSound.writes == 2 && MiSound.gains[2] == -.5f;
        MiSound.loseControlAt = -1;
        MiSound.rejectAt = 3;
        String rejected = run(6, "reset");
        assert rejected.contains("returned -4") && rejected.contains("individually verified 3");
        assert MiSound.writes == 4 && MiSound.gains[4] == 4;
        MiSound.rejectAt = -1;
        MiSound.mismatchAt = 4;
        assert run(6, "reset").contains("requested 0.0, read 0.01");
        assert MiSound.writes == 5;
        MiSound.mismatchAt = -1;
        MiSound.collateral = true;
        assert run(6, "set", "1", "0").contains("final GEQ verification");
        MiSound.collateral = false;
        MiSound.throwAt = 0;
        MiSound.failRelease = true;
        String failure = run(6, "reset");
        assert failure.contains("vendor failure") && failure.contains("release failed");
        MiSound.throwAt = -1;
        run(5, "get");
        run(6, "reset");
        MiSound.failRelease = false;
        run(0, "reset");
        assert Arrays.equals(MiSound.gains, new float[10]) && MiSound.writes == 10;
        assert MiSound.switches == 5 && !MiSound.enabled;
        System.out.println("Host tests passed");
    }
}
