const { test, expect, config } = require('./fixtures');
const { waitFor } = require('../lib/wait');

const SHORT_COMMAND = "echo 'Jenkins Integration Test'";
const LONG_COMMAND = "echo 'Sleep for 30 sec'\nsleep 30\necho 'Sleep ended'";

const vmNames = async (orka) => (await orka.listVms()).map((vm) => vm.name);

// The retention check of an agent runs once a minute.
const waitForAgentToGo = (jenkins, agent, timeout) =>
    waitFor(
        `agent ${agent} to be removed`,
        async () => !(await jenkins.getAgents()).includes(agent),
        { timeout },
    );

const waitForVmToGo = (orka, vm) =>
    waitFor(
        `VM ${vm} to be deleted`,
        async () => !(await vmNames(orka)).includes(vm),
        { timeout: 5 * 60 * 1000 },
    );

test.describe('Orka cloud', () => {
    test('runs a short job on an agent it provisions', async ({
        jenkins,
        orka,
        scenario,
    }) => {
        await scenario.setTemplate();
        const job = await scenario.createJob(SHORT_COMMAND);

        const build = await jenkins.build(job);

        expect(build.result, await jenkins.getConsole(job, build.number)).toBe(
            'SUCCESS',
        );
        // The agent is named after its VM, and the VM after the template's name prefix.
        expect(build.builtOn).toMatch(
            new RegExp(`^${scenario.label}-[a-z0-9]{5}$`),
        );
        expect(await jenkins.getAgents()).toContain(build.builtOn);
        expect(await vmNames(orka)).toContain(build.builtOn);
    });

    test.describe('with retention strategy "Keep until idle time expires"', () => {
        test('gives the agent the settings of its template', async ({
            jenkins,
            scenario,
        }) => {
            await scenario.setTemplate({ idleMinutes: 20 });
            const job = await scenario.createJob(SHORT_COMMAND);

            const build = await jenkins.build(job);

            expect(await jenkins.getAgentSettings(build.builtOn)).toEqual({
                numExecutors: 1,
                remoteFS: config.VM_REMOTE_FS,
                mode: 'EXCLUSIVE',
                labelString: scenario.label,
                retentionStrategy: 'IdleTimeCloudRetentionStrategy',
                idleMinutes: 20,
                namespace: config.ORKA_NAMESPACE,
            });
        });

        test('runs a second build on the same agent', async ({
            jenkins,
            scenario,
        }) => {
            await scenario.setTemplate();
            const job = await scenario.createJob(SHORT_COMMAND);

            const first = await jenkins.build(job);
            const second = await jenkins.build(job);

            expect(second.result).toBe('SUCCESS');
            expect(second.builtOn).toBe(first.builtOn);
            expect(
                (await jenkins.getAgents()).filter((name) =>
                    name.startsWith(`${scenario.label}-`),
                ),
            ).toEqual([first.builtOn]);
        });

        test('deletes the agent and its VM when the idle time expires', async ({
            jenkins,
            orka,
            scenario,
        }) => {
            // Jenkins counts an agent that is still connecting as idle. The idle time has to outlast the
            // VM's boot, SSH and agent start, or the agent is terminated before it runs the build.
            const idleMinutes = 3;
            await scenario.setTemplate({ idleMinutes });
            const job = await scenario.createJob(SHORT_COMMAND);

            const build = await jenkins.build(job);
            expect(await vmNames(orka)).toContain(build.builtOn);

            // The idle time, the once-a-minute retention check, and some slack.
            await waitForAgentToGo(
                jenkins,
                build.builtOn,
                (idleMinutes + 4) * 60 * 1000,
            );
            await waitForVmToGo(orka, build.builtOn);
        });
    });

    test.describe('with retention strategy "Terminate immediately after use"', () => {
        test('gives the agent the settings of its template', async ({
            jenkins,
            scenario,
        }) => {
            await scenario.setTemplate({ retention: 'runOnce' });
            const job = await scenario.createJob(LONG_COMMAND);

            // The agent is gone once the build ends, so look at it while the build runs.
            const number = await jenkins.startBuild(job);
            const agent = await jenkins.waitForBuildAgent(job, number);
            const settings = await jenkins.getAgentSettings(agent);

            expect(settings.retentionStrategy).toBe(
                'RunOnceCloudRetentionStrategy',
            );
            expect(settings.idleMinutes).toBe(30);
            expect(settings.labelString).toBe(scenario.label);

            const build = await jenkins.waitForBuild(job, number);
            expect(build.result).toBe('SUCCESS');
        });

        test('deletes the agent and its VM when the build ends', async ({
            jenkins,
            orka,
            scenario,
        }) => {
            await scenario.setTemplate({ retention: 'runOnce' });
            const job = await scenario.createJob(LONG_COMMAND);

            const number = await jenkins.startBuild(job);
            const builtOn = await jenkins.waitForBuildAgent(job, number);
            expect(await vmNames(orka)).toContain(builtOn);

            const build = await jenkins.waitForBuild(job, number);
            expect(build.result).toBe('SUCCESS');

            // No wait for an idle time here: the agent goes as soon as the build is done.
            await waitForAgentToGo(jenkins, builtOn, 60 * 1000);
            await waitForVmToGo(orka, builtOn);
        });
    });
});
