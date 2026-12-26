import java.lang.reflect.Method;

// Independent device snapshot; this class is never in the release DEX.
public final class Observe {
    public static void main(String[] args) throws Exception {
        Class<?> type = Class.forName("android.media.audiofx.MiSound");
        Method release = type.getMethod("release");
        Object effect = type.getConstructor(int.class, int.class).newInstance(0, 0);
        try {
            System.out.println("framework: available");
            System.out.println("hasControl: " + type.getMethod("hasControl").invoke(effect));
            System.out.println("effectEnabled: " + type.getMethod("getEnabled").invoke(effect));
            String[] restore = new String[11];
            restore[0] = "set";
            for (int i = 0; i < 10; i++) {
                restore[i + 1] = type.getMethod("getLevel", int.class).invoke(effect, i).toString();
            }
            Command.parse(restore); // Refuse a baseline the CLI could not restore.
            System.out.println(String.join(" ", restore));
            for (String name : new String[]{"getMusic", "getHeadsetType", "getScenario", "getMode",
                    "getMovie", "getSoundIdEnable", "getEarsCompensationOn"}) {
                System.out.println(name + ": " + type.getMethod(name).invoke(effect));
            }
        } finally {
            release.invoke(effect);
        }
    }
}
