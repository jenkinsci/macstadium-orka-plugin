const { execFileSync } = require('child_process');
const path = require('path');

const config = require('./config');
const { Orka } = require('./lib/orka');

// With Jenkins gone, nothing deletes a VM that a test missed. This is the last chance to take this run's
// VMs and emulators off the cluster.
const sweep = async () => {
    const orka = await Orka.create();
    try {
        const { vms, emulators } = await orka.deleteLeftovers(
            `${config.RUN_ID}-`,
        );
        if (vms.length > 0 || emulators.length > 0) {
            console.warn(
                `Deleted leftovers of run ${config.RUN_ID}: ` +
                    `VMs ${JSON.stringify(vms)}, emulators ${JSON.stringify(emulators)}`,
            );
        }
    } finally {
        await orka.dispose();
    }
};

module.exports = async () => {
    // Playwright runs this even when the setup stopped for a missing option, and then nothing was started.
    if (!config.ORKA_ENDPOINT || !config.ORKA_TOKEN) {
        return;
    }

    // A Jenkins that keeps running still owns its agents' VMs.
    if (config.SKIP_JENKINS_SETUP || config.KEEP_JENKINS) {
        return;
    }

    execFileSync(path.join(__dirname, 'jenkins-setup', 'stop-jenkins.sh'), {
        stdio: 'inherit',
    });

    await sweep();
};
