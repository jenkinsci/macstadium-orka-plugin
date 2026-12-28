const { test, expect, config, expectNothingLeft } = require('./fixtures');

test.describe('Orka cloud', () => {
    const label = `${config.RUN_ID}-short`;
    const job = `${config.RUN_ID}-short-job`;

    test.afterEach(async ({ jenkins, orka }) => {
        await jenkins.deleteJob(job);
        await jenkins.removeTemplate(label);
        await expectNothingLeft(jenkins, orka);
    });

    test('runs a short job on an agent it provisions', async ({
        jenkins,
        orka,
    }) => {
        await jenkins.setTemplate({ label });
        await jenkins.createFreestyleJob(
            job,
            label,
            "echo 'Jenkins Integration Test'",
        );

        const build = await jenkins.build(job);

        expect(build.result, await jenkins.getConsole(job, build.number)).toBe(
            'SUCCESS',
        );
        // The agent is named after its VM, and the VM after the template's name prefix.
        expect(build.builtOn).toMatch(new RegExp(`^${label}-[a-z0-9]{5}$`));
        expect(await jenkins.getAgents()).toContain(build.builtOn);
        expect((await orka.listVms()).map((vm) => vm.name)).toContain(
            build.builtOn,
        );
    });
});
