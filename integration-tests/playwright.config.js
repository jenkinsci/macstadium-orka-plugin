const { defineConfig } = require('@playwright/test');
const { JENKINS_URL } = require('./config');

module.exports = defineConfig({
    testDir: './tests',
    // The tests share one Jenkins and one cluster, and several of them change the cloud's configuration.
    workers: 1,
    fullyParallel: false,
    retries: 0,
    // A case deploys a VM, waits for SSH and runs a build, and its cleanup waits for the cluster.
    timeout: 20 * 60 * 1000,
    globalSetup: './global-setup.js',
    globalTeardown: './global-teardown.js',
    reporter: [['list']],
    use: {
        baseURL: JENKINS_URL,
    },
});
