package dev.vfyjxf.gradle;

import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Pure JDK child-JVM bridge invoking Forge Installer's {@code ClientInstall} without Gradle API deps.
 */
public final class ForgeInstallerBridge {

    private ForgeInstallerBridge() {}

    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            throw new IllegalArgumentException("Usage: ForgeInstallerBridge <targetDir> <installerJar>");
        }
        File targetDir = new File(args[0]);
        File installerJar = new File(args[1]);

        try {
            Class<?> simple = Class.forName("net.minecraftforge.installer.SimpleInstaller");
            Field headless = simple.getField("headless");
            headless.setBoolean(null, true);
        } catch (Throwable ignored) {
        }

        Class<?> utilClass = Class.forName("net.minecraftforge.installer.json.Util");
        Method loadProfile = utilClass.getMethod("loadInstallProfile");
        Object profile = loadProfile.invoke(null);

        Class<?> callbackClass = Class.forName("net.minecraftforge.installer.actions.ProgressCallback");
        Object toStdOut = callbackClass.getField("TO_STD_OUT").get(null);

        Class<?> installV1Class = Class.forName("net.minecraftforge.installer.json.InstallV1");
        Class<?> clientInstallClass = Class.forName("net.minecraftforge.installer.actions.ClientInstall");
        Constructor<?> ctor = clientInstallClass.getConstructor(installV1Class, callbackClass);
        Object action = ctor.newInstance(profile, toStdOut);
        Method runMethod = clientInstallClass.getMethod("run", File.class, File.class);
        Object ok = runMethod.invoke(action, targetDir, installerJar);
        if (!Boolean.TRUE.equals(ok)) {
            System.err.println("[ForgeInstallerBridge] Forge ClientInstall returned false");
            System.exit(2);
        }
        System.exit(0);
    }
}
