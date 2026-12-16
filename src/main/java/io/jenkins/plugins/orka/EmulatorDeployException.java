package io.jenkins.plugins.orka;

import java.io.IOException;

/**
 * An Android emulator deploy that failed, and whether the same deploy would fail the same way again.
 */
public class EmulatorDeployException extends IOException {
    private static final long serialVersionUID = 1L;

    private final boolean permanent;

    public EmulatorDeployException(String message, boolean permanent) {
        super(message);
        this.permanent = permanent;
    }

    /**
     * True when repeating the deploy cannot succeed until the template or the cluster changes, such as a config
     * that does not exist. False when the failure may clear on its own, such as a timeout.
     */
    public boolean isPermanent() {
        return this.permanent;
    }

    /**
     * The Orka API answers with a 4xx status when it rejects the request itself. Failures while the emulator
     * starts all come back as a 500, whether they will repeat or not, so those are not treated as permanent.
     */
    public static boolean isPermanentStatus(int httpCode) {
        return httpCode >= 400 && httpCode < 500 && httpCode != 408 && httpCode != 429;
    }
}
