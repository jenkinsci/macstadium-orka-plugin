const { execFileSync } = require('child_process');
const path = require('path');

const config = require('./config');

module.exports = async () => {
    if (config.SKIP_JENKINS_SETUP || config.KEEP_JENKINS) {
        return;
    }

    execFileSync(path.join(__dirname, 'jenkins-setup', 'stop-jenkins.sh'), {
        stdio: 'inherit',
    });
};
