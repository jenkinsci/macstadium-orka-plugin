const crypto = require('crypto');

const str = (name, fallback) => {
    const value = process.env[name];
    return value === undefined || value === '' ? fallback : value;
};

const bool = (name, fallback) => {
    const value = str(name);
    return value === undefined ? fallback : value === 'true' || value === '1';
};

// Workers are separate processes. They inherit the environment, so the first process to load this file picks
// the run id for all of them.
if (!process.env.IT_RUN_ID) {
    process.env.IT_RUN_ID = `it-${crypto.randomBytes(3).toString('hex')}`;
}

const config = {
    // Every VM, agent, job and label of a run starts with this, so leftovers can be told apart from other
    // work on a shared cluster.
    RUN_ID: process.env.IT_RUN_ID,

    JENKINS_URL: str('JENKINS_URL', 'http://localhost:8080'),
    JENKINS_USER: str('JENKINS_USER', 'admin'),
    JENKINS_PASSWORD: str('JENKINS_PASSWORD', 'admin'),
    SKIP_JENKINS_SETUP: bool('SKIP_JENKINS_SETUP', false),
    KEEP_JENKINS: bool('KEEP_JENKINS', false),

    ORKA_ENDPOINT: str('ORKA_ENDPOINT'),
    ORKA_TOKEN: str('ORKA_TOKEN'),
    ORKA_NAMESPACE: str('ORKA_NAMESPACE', 'orka-default'),
    ORKA_IGNORE_SSL_ERRORS: bool('ORKA_IGNORE_SSL_ERRORS', false),

    VM_IMAGE: str('VM_IMAGE', 'tahoe-android'),
    VM_CPU: Number(str('VM_CPU', '4')),
    VM_MEMORY: str('VM_MEMORY', 'auto'),
    VM_REMOTE_FS: str('VM_REMOTE_FS', '/Users/admin'),
    VM_JAVA_PATH: str('VM_JAVA_PATH', ''),

    CLOUD_NAME: 'it-orka-cloud',
    VM_CREDENTIALS_ID: 'it-vm-ssh',
};

const required = ['ORKA_ENDPOINT', 'ORKA_TOKEN'];

const assertRequired = () => {
    const missing = required.filter((name) => !config[name]);
    if (missing.length > 0) {
        throw new Error(
            `Set ${missing.join(' and ')} before running the tests. See README.md.`,
        );
    }
};

module.exports = { ...config, assertRequired };
