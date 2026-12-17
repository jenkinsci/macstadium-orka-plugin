package io.jenkins.plugins.orka;

import hudson.Extension;
import hudson.model.AdministrativeMonitor;
import hudson.slaves.Cloud;

import io.jenkins.plugins.orka.helpers.ProvisioningBackoff;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import jenkins.model.Jenkins;

/**
 * Shows in Manage Jenkins which agent templates last failed to deploy an Android emulator. Without it the reason
 * is only in the system log, and the build queue says no more than that no agent has the label.
 */
@Extension
public class EmulatorProvisioningMonitor extends AdministrativeMonitor {
    @Override
    public String getDisplayName() {
        return "Orka Android emulator provisioning";
    }

    @Override
    public boolean isActivated() {
        return !this.getFailures().isEmpty();
    }

    public List<Failure> getFailures() {
        List<Failure> failures = new ArrayList<>();
        for (Cloud cloud : Jenkins.get().clouds) {
            if (!(cloud instanceof OrkaCloud)) {
                continue;
            }
            for (AgentTemplate template : ((OrkaCloud) cloud).getTemplates()) {
                ProvisioningBackoff backoff = template.getEmulatorBackoff();
                if (backoff.hasFailure()) {
                    failures.add(new Failure(cloud.name, template.getLabelString(), backoff));
                }
            }
        }
        return failures;
    }

    public static final class Failure {
        private final String cloudName;
        private final String label;
        private final String message;
        private final int count;
        private final Date failedAt;
        private final Date nextAttemptAt;
        private final boolean backingOff;

        Failure(String cloudName, String label, ProvisioningBackoff backoff) {
            this.cloudName = cloudName;
            this.label = label;
            this.message = backoff.getLastFailure();
            this.count = backoff.getFailures();
            this.failedAt = new Date(backoff.getLastFailureAt());
            this.nextAttemptAt = new Date(backoff.getNextAttemptAt());
            this.backingOff = backoff.isBackingOff();
        }

        public String getCloudName() {
            return this.cloudName;
        }

        public String getLabel() {
            return this.label;
        }

        public String getMessage() {
            return this.message;
        }

        public int getCount() {
            return this.count;
        }

        public Date getFailedAt() {
            return new Date(this.failedAt.getTime());
        }

        public Date getNextAttemptAt() {
            return new Date(this.nextAttemptAt.getTime());
        }

        public boolean isBackingOff() {
            return this.backingOff;
        }
    }
}
