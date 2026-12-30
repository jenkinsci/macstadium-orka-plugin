const fs = require('fs');
const path = require('path');
const { request } = require('@playwright/test');

const config = require('../config');
const { waitFor } = require('./wait');

const SCRIPT_DIR = path.join(__dirname, 'groovy');
const RESULT_MARKER = 'IT_RESULT:';

const escapeXml = (value) =>
    value
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/'/g, '&apos;');

const freestyleJobXml = (
    label,
    command,
) => `<?xml version='1.1' encoding='UTF-8'?>
<project>
  <description>Created by the Orka plugin integration tests.</description>
  <keepDependencies>false</keepDependencies>
  <properties/>
  <scm class="hudson.scm.NullSCM"/>
  <assignedNode>${escapeXml(label)}</assignedNode>
  <canRoam>false</canRoam>
  <disabled>false</disabled>
  <triggers/>
  <concurrentBuild>false</concurrentBuild>
  <builders>
    <hudson.tasks.Shell>
      <command>${escapeXml(command)}</command>
    </hudson.tasks.Shell>
  </builders>
  <publishers/>
  <buildWrappers/>
</project>
`;

// Playwright puts the request headers in the message of a failed request. Keep the Jenkins password out of
// test output and reports.
const send = async (context, method, url, options) => {
    try {
        return await context[method](url, options);
    } catch (e) {
        const reason = e.message.split('\n')[0];
        throw new Error(`${method.toUpperCase()} ${url} failed: ${reason}`);
    }
};

// A client for the Jenkins REST API and script console.
class Jenkins {
    static async create() {
        const basic = Buffer.from(
            `${config.JENKINS_USER}:${config.JENKINS_PASSWORD}`,
        ).toString('base64');
        const context = await request.newContext({
            baseURL: config.JENKINS_URL.replace(/\/+$/, ''),
            extraHTTPHeaders: { Authorization: `Basic ${basic}` },
        });

        // A crumb is tied to the session it was issued in. The context keeps the session cookie.
        const response = await send(context, 'get', '/crumbIssuer/api/json');
        if (!response.ok()) {
            throw new Error(
                `Jenkins at ${config.JENKINS_URL} returned ${response.status()} for a crumb`,
            );
        }
        const { crumbRequestField, crumb } = await response.json();
        return new Jenkins(context, { [crumbRequestField]: crumb });
    }

    constructor(context, crumbHeaders) {
        this.context = context;
        this.crumbHeaders = crumbHeaders;
    }

    async dispose() {
        await this.context.dispose();
    }

    send(method, url, options) {
        return send(this.context, method, url, options);
    }

    async getJson(url) {
        const response = await this.send('get', url);
        if (!response.ok()) {
            throw new Error(`GET ${url} returned ${response.status()}`);
        }
        return response.json();
    }

    async post(url, options = {}) {
        const response = await this.send('post', url, {
            ...options,
            headers: { ...this.crumbHeaders, ...(options.headers || {}) },
        });
        if (!response.ok()) {
            throw new Error(
                `POST ${url} returned ${response.status()}: ${(await response.text()).slice(0, 2000)}`,
            );
        }
        return response;
    }

    // Runs lib/groovy/<name>.groovy on the controller with `params` bound to the given object. The script
    // console answers 200 even when the script throws, so a script reports success by printing its result on
    // a marked line, and anything else is an error.
    async script(name, params = {}) {
        const body = fs.readFileSync(
            path.join(SCRIPT_DIR, `${name}.groovy`),
            'utf8',
        );
        const encoded = Buffer.from(JSON.stringify(params), 'utf8').toString(
            'base64',
        );
        const lines = body.split('\n');
        const firstCode = lines.findIndex(
            (line) => !line.startsWith('import ') && line.trim() !== '',
        );
        const binding =
            `def params = new groovy.json.JsonSlurper().parseText(` +
            `new String('${encoded}'.decodeBase64(), 'UTF-8'))`;
        lines.splice(firstCode, 0, binding);

        const response = await this.post('/scriptText', {
            form: { script: lines.join('\n') },
        });
        const output = await response.text();
        const resultLine = output
            .split('\n')
            .find((line) => line.startsWith(RESULT_MARKER));
        if (resultLine === undefined) {
            throw new Error(`Script ${name} failed:\n${output}`);
        }
        return JSON.parse(resultLine.slice(RESULT_MARKER.length));
    }

    // Adds an agent template to the test cloud, replacing any template with the same label. See
    // lib/groovy/set-template.groovy for the fields.
    setTemplate(template) {
        return this.script('set-template', {
            cloud: config.CLOUD_NAME,
            vmCredentialsId: config.VM_CREDENTIALS_ID,
            namespace: config.ORKA_NAMESPACE,
            image: config.VM_IMAGE,
            cpu: config.VM_CPU,
            memory: config.VM_MEMORY,
            remoteFS: config.VM_REMOTE_FS,
            javaPath: config.VM_JAVA_PATH,
            namePrefix: template.label,
            ...template,
        });
    }

    removeTemplate(label) {
        return this.script('remove-template', {
            cloud: config.CLOUD_NAME,
            label,
        });
    }

    async createFreestyleJob(name, label, command) {
        await this.post(`/createItem?name=${encodeURIComponent(name)}`, {
            headers: { 'Content-Type': 'application/xml' },
            data: freestyleJobXml(label, command),
        });
    }

    async deleteJob(name) {
        const response = await this.send(
            'post',
            `/job/${encodeURIComponent(name)}/doDelete`,
            {
                headers: this.crumbHeaders,
            },
        );
        if (!response.ok() && response.status() !== 404) {
            throw new Error(
                `Deleting job ${name} returned ${response.status()}`,
            );
        }
    }

    // Queues a build and returns the path of its queue item, such as /queue/item/12/.
    async queueBuild(job) {
        const response = await this.post(
            `/job/${encodeURIComponent(job)}/build`,
        );
        const location = response.headers().location;
        if (!location) {
            throw new Error(`Queueing ${job} returned no queue item`);
        }
        return new URL(location, config.JENKINS_URL).pathname;
    }

    getQueueItem(queueItemPath) {
        return this.getJson(`${queueItemPath}api/json`);
    }

    async cancelQueueItem(queueItemPath) {
        const id = queueItemPath.split('/').filter(Boolean).pop();
        // Jenkins answers 204, or 404 when the item has already left the queue.
        await this.send('post', `/queue/cancelItem?id=${id}`, {
            headers: this.crumbHeaders,
        });
    }

    getBuild(job, number) {
        return this.getJson(
            `/job/${encodeURIComponent(job)}/${number}/api/json`,
        );
    }

    async getConsole(job, number) {
        const response = await this.send(
            'get',
            `/job/${encodeURIComponent(job)}/${number}/consoleText`,
        );
        return response.text();
    }

    // Queues a build, waits for an agent to pick it up, and returns the build number.
    async startBuild(job, { timeout = 15 * 60 * 1000 } = {}) {
        const queueItemPath = await this.queueBuild(job);
        return waitFor(
            `a build of ${job} to start`,
            async () => {
                const item = await this.getQueueItem(queueItemPath);
                if (item.cancelled) {
                    throw new Error(
                        `The build of ${job} was cancelled in the queue`,
                    );
                }
                return item.executable && item.executable.number;
            },
            { timeout },
        );
    }

    // The name of the agent a build runs on, which a build has shortly after it starts.
    waitForBuildAgent(job, number) {
        return waitFor(
            `build ${number} of ${job} to report its agent`,
            async () => (await this.getBuild(job, number)).builtOn,
            { timeout: 60 * 1000, interval: 2000 },
        );
    }

    waitForBuild(job, number, { timeout = 15 * 60 * 1000 } = {}) {
        return waitFor(
            `build ${number} of ${job} to finish`,
            async () => {
                const build = await this.getBuild(job, number);
                return !build.building && build.result ? build : false;
            },
            { timeout },
        );
    }

    // Queues a build, waits for it to start and to finish, and returns the build.
    async build(job, options) {
        const number = await this.startBuild(job, options);
        return this.waitForBuild(job, number, options);
    }

    // The settings an agent got from its template. See lib/groovy/get-agent.groovy.
    getAgentSettings(name) {
        return this.script('get-agent', { name });
    }

    // The number of agents the label's provisioner has asked a cloud for that are not agents yet. Such an
    // agent, and its VM, can show up after a test has finished.
    async getPendingLaunches(label) {
        const { pending } = await this.script('pending-launches', { label });
        return pending;
    }

    // Waits for the provisioning that is already under way for a label to end, one way or the other.
    waitForNoPendingLaunches(label, { timeout = 15 * 60 * 1000 } = {}) {
        return waitFor(
            `provisioning for label ${label} to end`,
            async () => (await this.getPendingLaunches(label)) === 0,
            { timeout },
        );
    }

    // The names of all agents. The controller's own node is left out.
    async getAgents() {
        const { computer } = await this.getJson(
            '/computer/api/json?tree=computer[displayName,_class]',
        );
        return computer
            .filter((c) => !/MasterComputer$/.test(c._class))
            .map((c) => c.displayName);
    }

    // Deleting a cloud agent terminates it, which deletes its VM.
    async deleteAgent(name) {
        const response = await this.send(
            'post',
            `/computer/${encodeURIComponent(name)}/doDelete`,
            {
                headers: this.crumbHeaders,
            },
        );
        if (!response.ok() && response.status() !== 404) {
            throw new Error(
                `Deleting agent ${name} returned ${response.status()}`,
            );
        }
    }

    async deleteAgents(prefix = config.RUN_ID) {
        const agents = (await this.getAgents()).filter((name) =>
            name.startsWith(prefix),
        );
        for (const name of agents) {
            await this.deleteAgent(name);
        }
        return agents;
    }
}

module.exports = { Jenkins };
