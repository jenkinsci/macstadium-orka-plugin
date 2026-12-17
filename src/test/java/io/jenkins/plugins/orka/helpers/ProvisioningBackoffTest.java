package io.jenkins.plugins.orka.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.Test;

public class ProvisioningBackoffTest {
    private final AtomicLong now = new AtomicLong(TimeUnit.DAYS.toMillis(1));
    private final ProvisioningBackoff backoff = new ProvisioningBackoff(now::get);

    @Test
    public void when_nothing_failed_should_not_back_off() {
        assertFalse(this.backoff.isBackingOff());
        assertFalse(this.backoff.hasFailure());
        assertNull(this.backoff.getLastFailure());
    }

    @Test
    public void when_failures_repeat_should_double_the_wait_up_to_thirty_minutes() {
        long[] expectedMinutes = { 1, 2, 4, 8, 16, 30, 30, 30 };

        for (long expected : expectedMinutes) {
            this.backoff.recordFailure(this.now.get(), "failure", true);

            assertTrue(this.backoff.isBackingOff());
            assertEquals(this.now.get() + TimeUnit.MINUTES.toMillis(expected), this.backoff.getNextAttemptAt());

            this.now.set(this.backoff.getNextAttemptAt());
            assertFalse(this.backoff.isBackingOff());
            assertTrue(this.backoff.hasFailure());
        }
        assertEquals(expectedMinutes.length, this.backoff.getFailures());
    }

    @Test
    public void when_passing_failures_repeat_should_double_the_wait_up_to_five_minutes() {
        long[] expectedMinutes = { 1, 2, 4, 5, 5, 5, 5 };

        for (long expected : expectedMinutes) {
            this.backoff.recordFailure(this.now.get(), "failure", false);

            assertTrue(this.backoff.isBackingOff());
            assertEquals(this.now.get() + TimeUnit.MINUTES.toMillis(expected), this.backoff.getNextAttemptAt());

            this.now.set(this.backoff.getNextAttemptAt());
        }
        assertEquals(expectedMinutes.length, this.backoff.getFailures());
    }

    @Test
    public void when_a_permanent_failure_follows_passing_ones_should_use_the_longer_limit() {
        for (int i = 0; i < 4; i++) {
            this.backoff.recordFailure(this.now.get(), "passing", false);
            this.now.set(this.backoff.getNextAttemptAt());
        }

        this.backoff.recordFailure(this.now.get(), "permanent", true);
        assertEquals(this.now.get() + TimeUnit.MINUTES.toMillis(16), this.backoff.getNextAttemptAt());

        this.now.set(this.backoff.getNextAttemptAt());
        this.backoff.recordFailure(this.now.get(), "passing", false);
        assertEquals(this.now.get() + TimeUnit.MINUTES.toMillis(5), this.backoff.getNextAttemptAt());
    }

    @Test
    public void when_attempts_of_one_batch_fail_should_count_them_once() {
        long batchStartedAt = this.now.get();
        this.now.addAndGet(TimeUnit.SECONDS.toMillis(40));
        this.backoff.recordFailure(batchStartedAt, "first", true);
        long nextAttemptAt = this.backoff.getNextAttemptAt();

        this.now.addAndGet(TimeUnit.SECONDS.toMillis(5));
        this.backoff.recordFailure(batchStartedAt, "second", true);

        assertEquals(1, this.backoff.getFailures());
        assertEquals(nextAttemptAt, this.backoff.getNextAttemptAt());
        assertEquals("second", this.backoff.getLastFailure());
    }

    @Test
    public void when_waiting_should_report_each_wait_once() {
        this.backoff.recordFailure(this.now.get(), "first", true);

        assertTrue(this.backoff.shouldReportWait());
        assertFalse(this.backoff.shouldReportWait());

        this.now.set(this.backoff.getNextAttemptAt());
        this.backoff.recordFailure(this.now.get(), "second", true);

        assertTrue(this.backoff.shouldReportWait());
        assertFalse(this.backoff.shouldReportWait());
    }

    @Test
    public void when_an_attempt_succeeds_should_clear_the_failure() {
        this.backoff.recordFailure(this.now.get(), "failure", true);
        this.backoff.recordFailure(this.now.addAndGet(TimeUnit.MINUTES.toMillis(1)), "failure", true);

        this.backoff.recordSuccess();

        assertFalse(this.backoff.isBackingOff());
        assertFalse(this.backoff.hasFailure());
        assertNull(this.backoff.getLastFailure());

        this.backoff.recordFailure(this.now.get(), "failure", true);
        assertEquals(this.now.get() + TimeUnit.MINUTES.toMillis(1), this.backoff.getNextAttemptAt());
    }
}
