import android.media.audiofx.MiSound;
import android.os.Build;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.Arrays;

public final class CliTest {

	static String run(int expected, String... args) {
		return run(expected, false, args);
	}

	static String run(int expected, boolean warning, String... args) {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ByteArrayOutputStream err = new ByteArrayOutputStream();
		int code = MiSoundCtl.run(
			args,
			new PrintStream(out),
			new PrintStream(err)
		);
		assert code == expected : Arrays.toString(args) +
			": " +
			code +
			" " +
			err;
		assert MiSound.opened == MiSound.closed;
		String diagnostics = err.toString();
		if (warning) {
			String notice =
				"Warning: unverified MiSound write protocol on " +
				Build.DEVICE +
				" " +
				Build.VERSION.INCREMENTAL +
				". Use at your own risk." +
				System.lineSeparator();
			assert diagnostics.startsWith(notice) : diagnostics;
			diagnostics = diagnostics.substring(notice.length());
		}
		if (code == 0) {
			assert diagnostics.isEmpty() : diagnostics;
			return out.toString().trim();
		}
		assert !diagnostics.isBlank();
		if (args.length == 1 && args[0].equals("status")) {
			assert out
				.toString()
				.trim()
				.matches("framework: (available|unavailable)") : out;
		} else assert out.size() == 0 : out;
		return diagnostics.trim();
	}

	public static void main(String[] args) {
		run(2);
		run(2, "eq");
		run(2, "get");
		run(2, "set", "1", "0");
		run(2, "reset");
		for (String cmd : new String[] {
			"enable",
			"disable",
			"scenario",
			"status",
			"set",
		})
			run(2, "eq", cmd);
		run(2, "eq", "get", "1");
		run(2, "eq", "reset", "1");
		for (String name : new String[] { "", "1", "dolby", "Music", "movie " })
			run(2, "scenario", name);
		run(2, "scenario", "movie", "music");
		for (String cmd : new String[] { "on", "off", "set", "GET" })
			run(2, cmd);
		for (String cmd : new String[] {
			"status",
			"get",
			"reset",
			"set",
			"enable",
			"disable",
		})
			run(2, cmd, "1");
		run(2, "eq", "set", "1", "-4.83");
		run(2, "eq", "set", "0", "1", "2", "3", "4", "5", "6", "7", "8", "9");
		for (String curve : new String[] {
			"",
			"0,1,2,3,4,5,6,7,8",
			"0,1,2,3,4,5,6,7,8,9,10",
			"0,1,2,3,4,5,6,7,8,9,",
			",1,2,3,4,5,6,7,8,9",
			"0,1,2,,4,5,6,7,8,9",
		}) {
			run(2, "eq", "set", curve);
		}
		for (String g : new String[] {
			"",
			" ",
			"-",
			"NaN",
			"Infinity",
			"-Infinity",
			"0x1p1",
			"1f",
			"2e2",
			" 0",
			"0.001",
			"12.010000001",
			"-12.02",
			"12.02",
		}) {
			assert run(2, "eq", "set", "0,1,2,3,4,5,6,7,8," + g).contains(
				"band 9"
			);
		}
		assert MiSound.opened == 0;

		MiSound.deny = true;
		assert run(4, "status").contains("permission denied");
		assert run(4, "eq", "get").contains("permission denied");
		MiSound.deny = false;
		MiSound.loseControlAt = 0;
		assert run(0, "status").equals(
			"framework: available\nhasControl: false\neffectEnabled: false" +
				"\nscenario: default\neqGains: 0.0,0.0,0.0,0.0,0.0,0.0,0.0,0.0,0.0,0.0"
		);
		assert MiSound.reads == 10 && MiSound.writes == 0;
		assert run(0, "eq", "reset").equals(
			"0.0,0.0,0.0,0.0,0.0,0.0,0.0,0.0,0.0,0.0"
		);
		assert MiSound.writes == 0 && MiSound.reads == 20;
		run(4, "eq", "set", "0,0,0,0,0,0,0,0,0,1");
		assert MiSound.writes == 0;
		run(4, "enable");
		assert MiSound.switches == 0;
		assert run(0, "scenario").equals("default");
		run(4, "scenario", "music");
		assert MiSound.scenarioWrites == 0;
		MiSound.loseControlAt = -1;
		MiSound.noReadback = true;
		String[] names = { "default", "music", "movie", "vocal", "auto" };
		for (int id = 0; id < names.length; id++) {
			assert run(0, "scenario", names[id]).equals(names[id]);
			assert MiSound.scenario == id && MiSound.scenarioWrites == id;
			assert run(0, "scenario").equals(names[id]);
		}
		assert MiSound.switches == 0 && MiSound.writes == 0;
		MiSound.scenario = 9;
		assert run(3, "scenario").contains("unknown scenario ID 9");
		run(3, "scenario", "movie");
		assert MiSound.scenarioWrites == 4;
		MiSound.scenario = 3;
		MiSound.gains[1] = -4.83f;
		assert run(0, "scenario", "reset").equals("default");
		assert MiSound.scenario == 0 && MiSound.gains[1] == -4.83f;
		run(0, "scenario", "default");
		assert MiSound.scenarioWrites == 5;
		MiSound.ignoreScenario = true;
		assert run(6, "scenario", "music").contains(
			"requested music, read default"
		);
		MiSound.ignoreScenario = false;
		MiSound.rejectScenario = true;
		String rejectedScenario = run(6, "scenario", "movie");
		assert rejectedScenario.contains("scenario rejected") &&
			rejectedScenario.contains("check scenario");
		MiSound.rejectScenario = false;
		MiSound.gains[1] = -4.83f;
		assert run(0, "enable").equals("effectEnabled: true");
		MiSound.noReadback = false;
		MiSound.scenario = 2;
		assert run(0, "status").contains(
			"effectEnabled: true\nscenario: movie\neqGains: 0.0,-4.83,"
		);
		MiSound.noReadback = true;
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
		assert run(3, "eq", "get").contains("unsupported");
		run(3, "eq", "reset");
		assert MiSound.writes == 0;
		MiSound.noReadback = false;
		for (float gain : new float[] { 13f, 0.005f }) {
			MiSound.gains[9] = gain;
			assert run(0, "status").endsWith("," + gain);
			assert run(3, "eq", "reset").contains("cannot restore current EQ");
			assert MiSound.writes == 0 && MiSound.gains[9] == gain;
			run(3, "eq", "set", "1,0,0,0,0,0,0,0,0,0");
			assert MiSound.writes == 0;
		}
		MiSound.gains[9] = 0;
		MiSound.gains[0] = Float.NaN;
		run(3, "eq", "get");
		MiSound.gains[0] = 0;

		String curve = run(0, "eq", "set", "0.5,1.2,1.44,-4.830,0,0,0,0,0,0");
		assert curve.equals("0.5,1.2,1.44,-4.83,0.0,0.0,0.0,0.0,0.0,0.0");
		assert MiSound.writes == 4 && MiSound.gains[3] == -4.83f;
		assert run(0, "eq", "set", curve).equals(curve);
		assert MiSound.writes == 0;
		String[] rows = run(0, "eq", "get").split("\n");
		assert rows.length == 11 && rows[0].equals("Band  Ref (Hz)  Gain (dB)");
		int[] hz = { 141, 234, 469, 844, 1300, 2200, 3700, 5800, 9000, 13800 };
		String[] values = curve.split(",");
		for (int i = 0; i < hz.length; i++) {
			assert rows[i + 1]
				.trim()
				.replaceAll(" +", " ")
				.equals(i + " " + hz[i] + " " + values[i]);
		}
		assert MiSound.writes == 0;
		assert run(0, "eq", "set", "-12.01,+12.01,-.5,.03,4,5,6,7,8,9").equals(
			"-12.01,12.01,-0.5,0.03,4.0,5.0,6.0,7.0,8.0,9.0"
		);
		assert MiSound.writes == 10;
		MiSound.loseControlAt = 2;
		assert run(6, "eq", "reset").contains(
			"attempted 2/10; individually verified 2"
		);
		assert MiSound.writes == 2 && MiSound.gains[2] == -.5f;
		MiSound.loseControlAt = -1;
		MiSound.rejectAt = 3;
		String rejected = run(6, "eq", "reset");
		assert rejected.contains("write band 3") &&
			rejected.contains("returned -4") &&
			rejected.contains("attempted 2/10; individually verified 1");
		assert MiSound.writes == 2 && MiSound.gains[4] == 4;
		MiSound.rejectAt = -1;
		MiSound.mismatchAt = 4;
		assert run(6, "eq", "reset").contains("requested 0.0, read 0.01");
		assert MiSound.writes == 2;
		MiSound.mismatchAt = -1;
		MiSound.collateral = true;
		assert run(6, "eq", "set", curve).contains("final GEQ verification");
		MiSound.collateral = false;
		MiSound.throwAt = 0;
		MiSound.failRelease = true;
		String failure = run(6, "eq", "reset");
		assert failure.contains("vendor failure") &&
			failure.contains("release failed");
		MiSound.throwAt = -1;
		run(5, "eq", "get");
		run(6, "eq", "reset");
		MiSound.failRelease = false;
		run(0, "eq", "reset");
		assert Arrays.equals(MiSound.gains, new float[10]) &&
			MiSound.writes == 0;
		assert MiSound.switches == 5 && !MiSound.enabled;
		assert MiSound.scenario == 2;

		Build.DEVICE = "unknown";
		assert run(0, true, "enable").equals("effectEnabled: true");
		assert run(0, true, "scenario", "music").equals("music");
		run(0, true, "eq", "set", "0,0,0,0,0,0,0,0,0,-4.83");
		String status = run(0, "status");
		assert status.contains("scenario: music\neqGains: ") &&
			status.endsWith(",-4.83");
		assert run(0, "eq", "get").endsWith("-4.83");
		assert run(0, "scenario").equals("music");
		MiSound.scenario = 9;
		assert run(0, "status").contains(
			"scenario: unsupported\neqGains: 0.0,"
		);
		run(3, "scenario");
		run(3, true, "scenario", "reset");
		assert MiSound.scenario == 9;
		MiSound.scenario = 0;
		MiSound.gains = new float[7];
		assert run(0, "status").endsWith(
			"scenario: default\neqGains: unsupported"
		);
		run(3, "eq", "get");
		run(3, true, "eq", "reset");
		assert MiSound.writes == 0;
		MiSound.gains = new float[10];
		Build.DEVICE = "stone";
		String version = Build.VERSION.INCREMENTAL;
		Build.VERSION.INCREMENTAL = "updated";
		MiSound.noReadback = true;
		assert run(0, "status").endsWith(
			"scenario: default\neqGains: unsupported"
		);
		MiSound.noReadback = false;
		assert run(0, "status").contains("scenario: default\neqGains: 0.0,");
		MiSound.loseControlAt = 0;
		run(4, true, "disable");
		assert MiSound.enabled;
		MiSound.loseControlAt = -1;
		assert run(0, true, "disable").equals("effectEnabled: false");
		run(0, true, "eq", "reset");
		assert MiSound.writes == 0;
		Build.VERSION.INCREMENTAL = version;
		System.out.println("Host tests passed");
	}
}
