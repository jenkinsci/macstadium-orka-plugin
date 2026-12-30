const crypto = require('crypto');
const base = require('@playwright/test');

const config = require('../config');
const { Jenkins } = require('../lib/jenkins');
const { Orka } = require('../lib/orka');

// `jenkins` and `orka` are clients shared by all tests of a worker. `scenario` gives a test its own agent
// template and jobs, and puts Jenkins and the cluster back as they were when the test ends.
const test = base.test.extend({
    jenkins: [
        async ({}, use) => {
            const jenkins = await Jenkins.create();
            await use(jenkins);
            await jenkins.dispose();
        },
        { scope: 'worker' },
    ],
    orka: [
        async ({}, use) => {
            const orka = await Orka.create();
            await use(orka);
            await orka.dispose();
        },
        { scope: 'worker' },
    ],
    scenario: async ({ jenkins, orka }, use) => {
        // Also the name prefix of the template's VMs, so it has to stay a short Kubernetes name. It is random
        // and not a counter because Playwright starts a new worker after a failed test.
        const label = `${config.RUN_ID}-${crypto.randomBytes(2).toString('hex')}`;
        const prefix = `${label}-`;
        const jobs = [];

        await use({
            label,
            // Adds the test's template. `options` are the fields of lib/groovy/set-template.groovy.
            setTemplate: (options = {}) =>
                jenkins.setTemplate({ ...options, label }),
            // Creates a freestyle job that runs `command` on the template's agents, and returns its name.
            createJob: async (command) => {
                const job = `${label}-job${jobs.length + 1}`;
                jobs.push(job);
                await jenkins.createFreestyleJob(job, label, command);
                return job;
            },
        });

        // Every step runs even when an earlier one fails. A step that is skipped here can leave a VM on a
        // shared cluster, and the Jenkins that could have deleted it is gone when the run ends.
        const errors = [];
        const step = async (action) => {
            try {
                await action();
            } catch (e) {
                errors.push(e);
            }
        };

        for (const job of jobs) {
            await step(() => jenkins.deleteJob(job));
        }
        await step(() => jenkins.removeTemplate(label));
        // A deploy that is still running would add its agent and VM after the checks below. When Jenkins
        // has stopped answering there is nothing to wait for, and the wait would only run out its timeout.
        if (errors.length === 0) {
            await step(() => jenkins.waitForNoPendingLaunches(label));
        }

        // Every case must leave the cluster as it found it. Terminating the agents is how a user gets rid
        // of them, and their VMs and emulators have to go away without further help.
        await step(() => jenkins.deleteAgents(prefix));
        await step(() => orka.waitForNoLeftovers(prefix));

        if (errors.length > 0) {
            // Do not leave a shared cluster dirty because a case failed.
            await step(() => orka.deleteLeftovers(prefix));
            throw errors.length === 1
                ? errors[0]
                : new AggregateError(
                      errors,
                      `Cleaning up failed: ${errors.map((e) => e.message).join('; ')}`,
                  );
        }
    },
});

module.exports = { test, expect: base.expect, config };
