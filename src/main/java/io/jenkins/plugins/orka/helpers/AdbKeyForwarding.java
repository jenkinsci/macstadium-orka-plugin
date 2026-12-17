package io.jenkins.plugins.orka.helpers;

/**
 * Feature flag for sending a template's adb public key to its emulators, which Play Store images need. It is off by
 * default because no released Orka version accepts the key yet. Start Jenkins with
 * {@code -Dio.jenkins.plugins.orka.adbKeyForwarding=true}, or call {@link #setEnabled(boolean)} from the script
 * console, to turn it on.
 */
public final class AdbKeyForwarding {
    public static final String PROPERTY = "io.jenkins.plugins.orka.adbKeyForwarding";

    private static volatile boolean enabled = Boolean.getBoolean(PROPERTY);

    private AdbKeyForwarding() {
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static void setEnabled(boolean value) {
        enabled = value;
    }
}
