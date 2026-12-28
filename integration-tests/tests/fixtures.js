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

        for (const job of jobs) {
            await jenkins.deleteJob(job);
        }
        await jenkins.removeTemplate(label);

        // Every case must leave the cluster as it found it. Terminating the agents is how a user gets rid
        // of them, and their VMs and emulators have to go away without further help.
        await jenkins.deleteAgents(prefix);
        try {
            await orka.waitForNoLeftovers(prefix);
        } catch (e) {
            // Do not leave a shared cluster dirty because a case failed.
            await orka.deleteLeftovers(prefix);
            throw e;
        }
    },
});

module.exports = { test, expect: base.expect, config };
