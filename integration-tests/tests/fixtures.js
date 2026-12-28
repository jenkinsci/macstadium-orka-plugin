const base = require('@playwright/test');

const config = require('../config');
const { Jenkins } = require('../lib/jenkins');
const { Orka } = require('../lib/orka');

// `jenkins` and `orka` are clients shared by all tests of a worker.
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
});

// Every case must leave the cluster as it found it. This terminates the run's agents, which is how a user
// gets rid of them, and then expects their VMs and emulators to go away without further help.
const expectNothingLeft = async (jenkins, orka) => {
    await jenkins.deleteAgents();
    try {
        await orka.waitForNoLeftovers();
    } catch (e) {
        // Do not leave a shared cluster dirty because a case failed.
        await orka.deleteLeftovers();
        throw e;
    }
};

module.exports = { test, expect: base.expect, config, expectNothingLeft };
