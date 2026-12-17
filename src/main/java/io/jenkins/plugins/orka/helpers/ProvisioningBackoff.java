package io.jenkins.plugins.orka.helpers;

import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * Tracks consecutive provisioning failures and how long to wait before the next attempt. The wait doubles with each
 * failure, starting at one minute, and a success clears it. The longest wait is thirty minutes after a failure that
 * will repeat until something is changed, and five minutes after one that may clear on its own.
 */
public class ProvisioningBackoff {
    private static final long INITIAL_DELAY_MINUTES = 1;
    private static final long MAX_DELAY_MINUTES = 30;
    private static final long MAX_PASSING_DELAY_MINUTES = 5;

    private final LongSupplier clock;

    private int failures;
    private long lastFailureAt;
    private long nextAttemptAt;
    private String lastFailure;
    private long waitReportedFor;

    public ProvisioningBackoff() {
        this(System::currentTimeMillis);
    }

    public ProvisioningBackoff(LongSupplier clock) {
        this.clock = clock;
    }

    /**
     * Records a failed attempt.
     *
     * @param attemptStartedAt when the attempt started, in clock milliseconds. Attempts that started before the
     *                         last recorded failure belong to the same batch and do not lengthen the wait again.
     * @param message          why the attempt failed
     * @param permanent        whether the same attempt would fail the same way again. A failure that may clear on
     *                         its own gets the shorter longest wait.
     */
    public synchronized void recordFailure(long attemptStartedAt, String message, boolean permanent) {
        this.lastFailure = message;
        if (this.failures > 0 && attemptStartedAt <= this.lastFailureAt) {
            return;
        }

        long now = this.clock.getAsLong();
        long maxDelayMinutes = permanent ? MAX_DELAY_MINUTES : MAX_PASSING_DELAY_MINUTES;
        long delayMinutes = maxDelayMinutes;
        // 1 << 5 is already past both caps, so larger shifts are never computed.
        if (this.failures < 5) {
            delayMinutes = Math.min(INITIAL_DELAY_MINUTES << this.failures, maxDelayMinutes);
        }
        this.failures++;
        this.lastFailureAt = now;
        this.nextAttemptAt = now + TimeUnit.MINUTES.toMillis(delayMinutes);
    }

    public synchronized void recordSuccess() {
        this.failures = 0;
        this.lastFailureAt = 0;
        this.nextAttemptAt = 0;
        this.lastFailure = null;
        this.waitReportedFor = 0;
    }

    /**
     * Returns true the first time it is called during each wait. Jenkins asks a cloud to provision every few
     * seconds, so the reason for a wait is worth reporting once, not on every request.
     */
    public synchronized boolean shouldReportWait() {
        if (this.waitReportedFor == this.nextAttemptAt) {
            return false;
        }
        this.waitReportedFor = this.nextAttemptAt;
        return true;
    }

    public synchronized boolean isBackingOff() {
        return this.failures > 0 && this.clock.getAsLong() < this.nextAttemptAt;
    }

    public synchronized boolean hasFailure() {
        return this.failures > 0;
    }

    public synchronized int getFailures() {
        return this.failures;
    }

    public synchronized String getLastFailure() {
        return this.lastFailure;
    }

    public synchronized long getLastFailureAt() {
        return this.lastFailureAt;
    }

    public synchronized long getNextAttemptAt() {
        return this.nextAttemptAt;
    }
}
