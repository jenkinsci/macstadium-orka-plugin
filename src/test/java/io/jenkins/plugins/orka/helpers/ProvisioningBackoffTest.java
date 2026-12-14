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
            this.backoff.recordFailure(this.now.get(), "failure");

            assertTrue(this.backoff.isBackingOff());
            assertEquals(this.now.get() + TimeUnit.MINUTES.toMillis(expected), this.backoff.getNextAttemptAt());

            this.now.set(this.backoff.getNextAttemptAt());
            assertFalse(this.backoff.isBackingOff());
            assertTrue(this.backoff.hasFailure());
        }
        assertEquals(expectedMinutes.length, this.backoff.getFailures());
    }

    @Test
    public void when_attempts_of_one_batch_fail_should_count_them_once() {
        long batchStartedAt = this.now.get();
        this.now.addAndGet(TimeUnit.SECONDS.toMillis(40));
        this.backoff.recordFailure(batchStartedAt, "first");
        long nextAttemptAt = this.backoff.getNextAttemptAt();

        this.now.addAndGet(TimeUnit.SECONDS.toMillis(5));
        this.backoff.recordFailure(batchStartedAt, "second");

        assertEquals(1, this.backoff.getFailures());
        assertEquals(nextAttemptAt, this.backoff.getNextAttemptAt());
        assertEquals("second", this.backoff.getLastFailure());
    }

    @Test
    public void when_waiting_should_report_each_wait_once() {
        this.backoff.recordFailure(this.now.get(), "first");

        assertTrue(this.backoff.shouldReportWait());
        assertFalse(this.backoff.shouldReportWait());

        this.now.set(this.backoff.getNextAttemptAt());
        this.backoff.recordFailure(this.now.get(), "second");

        assertTrue(this.backoff.shouldReportWait());
        assertFalse(this.backoff.shouldReportWait());
    }

    @Test
    public void when_an_attempt_succeeds_should_clear_the_failure() {
        this.backoff.recordFailure(this.now.get(), "failure");
        this.backoff.recordFailure(this.now.addAndGet(TimeUnit.MINUTES.toMillis(1)), "failure");

        this.backoff.recordSuccess();

        assertFalse(this.backoff.isBackingOff());
        assertFalse(this.backoff.hasFailure());
        assertNull(this.backoff.getLastFailure());

        this.backoff.recordFailure(this.now.get(), "failure");
        assertEquals(this.now.get() + TimeUnit.MINUTES.toMillis(1), this.backoff.getNextAttemptAt());
    }
}
