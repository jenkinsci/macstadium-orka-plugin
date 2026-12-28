const { execFileSync } = require('child_process');
const path = require('path');

const config = require('./config');

module.exports = async () => {
    config.assertRequired();
    console.log(`Run id: ${config.RUN_ID}`);

    if (config.SKIP_JENKINS_SETUP) {
        console.log(
            `Using the Jenkins already running at ${config.JENKINS_URL}`,
        );
        return;
    }

    execFileSync(path.join(__dirname, 'jenkins-setup', 'start-jenkins.sh'), {
        stdio: 'inherit',
        env: process.env,
    });
};
