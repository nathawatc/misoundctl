import android.media.audiofx.AudioEffect;
import android.os.Build;

public final class CompatibilityTest {
	public static final class Partial extends AudioEffect {
		static int opened, closed;

		public Partial(int priority, int session) { opened++; }
		public void release() { closed++; }
		public boolean hasControl() { return true; }
		public float getLevel(int band) { return -1.25f; }
		public String getScenario() { return "movie"; }
		public void setScenario(int id) { throw new AssertionError(); }
	}

	public static void main(String[] args) throws ReflectiveOperationException {
		Build.DEVICE = "other";
		try (MiSound effect = new MiSound(Partial.class, Command.parse(new String[] { "status" }))) {
			assert effect.read()[9] == -1.25f;
			try {
				effect.enabled();
				throw new AssertionError("reported the AudioFlinger flag");
			} catch (UnsupportedOperationException expected) {}
		}
		for (String[] request : new String[][] {
			{ "enable" }, { "scenario", "movie" }, { "eq", "reset" }
		}) {
			try (MiSound effect = new MiSound(Partial.class, Command.parse(request))) {
				throw new AssertionError("opened unsupported effect: " + effect);
			} catch (NoSuchMethodException expected) {}
		}
		assert Partial.opened == 1 && Partial.closed == 1;
	}
}
