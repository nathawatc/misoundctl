import java.lang.reflect.Method;

// Independent device snapshot; this class is never in the release DEX.
public final class Observe {

	public static void main(String[] args) throws Exception {
		Class<?> type = Class.forName("android.media.audiofx.MiSound");
		Method release = type.getMethod("release");
		Method level = type.getMethod("getLevel", int.class);
		Object effect = type
			.getConstructor(int.class, int.class)
			.newInstance(0, 0);
		try {
			System.out.println("framework: available");
			System.out.println(
				"hasControl: " + type.getMethod("hasControl").invoke(effect)
			);
			System.out.println(
				"effectEnabled: " + type.getMethod("getEnabled").invoke(effect)
			);
			int scenario = (int) type.getMethod("getScenario").invoke(effect);
			System.out.println("scenario: " + Command.scenarioName(scenario));
			String[] gains = new String[Command.BANDS];
			for (int i = 0; i < gains.length; i++) {
				gains[i] = level.invoke(effect, i).toString();
			}
			String curve = String.join(",", gains);
			Command.parse(new String[] { "eq", "set", curve }); // Refuse an unrestorable baseline.
			System.out.println("eqGains: " + curve);
			for (String name : new String[] {
				"getMusic",
				"getHeadsetType",
				"getMode",
				"getMovie",
				"getSoundIdEnable",
				"getEarsCompensationOn",
			}) {
				try {
					System.out.println(
						name + ": " + type.getMethod(name).invoke(effect)
					);
				} catch (NoSuchMethodException missing) {
					System.out.println(name + ": unsupported");
				}
			}
		} finally {
			release.invoke(effect);
		}
	}
}
