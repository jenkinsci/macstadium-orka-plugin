const { request } = require('@playwright/test');

const config = require('../config');
const { waitFor } = require('./wait');

// A client for the Orka 3+ API, authenticated with a service account token.
class Orka {
    static async create({
        endpoint = config.ORKA_ENDPOINT,
        token = config.ORKA_TOKEN,
        namespace = config.ORKA_NAMESPACE,
    } = {}) {
        const context = await request.newContext({
            baseURL: endpoint.replace(/\/+$/, ''),
            ignoreHTTPSErrors: config.ORKA_IGNORE_SSL_ERRORS,
            extraHTTPHeaders: { Authorization: `Bearer ${token}` },
        });
        return new Orka(context, namespace);
    }

    constructor(context, namespace) {
        this.context = context;
        this.namespace = namespace;
    }

    async dispose() {
        await this.context.dispose();
    }

    path(resource, namespace = this.namespace) {
        return `/api/v1/namespaces/${namespace}/${resource}`;
    }

    // Playwright puts the request headers in the message of a failed request. Keep the token out of test
    // output and reports.
    async send(method, url) {
        try {
            return await this.context[method](url);
        } catch (e) {
            const reason = e.message.split('\n')[0];
            throw new Error(`${method.toUpperCase()} ${url} failed: ${reason}`);
        }
    }

    async list(resource, { missingRouteIsEmpty = false } = {}) {
        const response = await this.send('get', this.path(resource));
        if (missingRouteIsEmpty && response.status() === 404) {
            return [];
        }
        if (!response.ok()) {
            throw new Error(
                `GET ${this.path(resource)} returned ${response.status()}: ${await response.text()}`,
            );
        }
        const body = await response.json();
        return body.items || [];
    }

    async remove(resource, name) {
        const response = await this.send(
            'delete',
            `${this.path(resource)}/${name}`,
        );
        if (!response.ok() && response.status() !== 404) {
            throw new Error(
                `DELETE ${this.path(resource)}/${name} returned ${response.status()}: ${await response.text()}`,
            );
        }
    }

    listVms() {
        return this.list('vms');
    }

    deleteVm(name) {
        return this.remove('vms', name);
    }

    // Clusters older than Orka 4.0 have no emulator routes, and so no emulators to list.
    listEmulators() {
        return this.list('emulators/android', { missingRouteIsEmpty: true });
    }

    deleteEmulator(name) {
        return this.remove('emulators/android', name);
    }

    // The names of this run's VMs and emulators that are still on the cluster.
    async leftovers(prefix = config.RUN_ID) {
        const [vms, emulators] = await Promise.all([
            this.listVms(),
            this.listEmulators(),
        ]);
        const mine = (items) =>
            items
                .map((i) => i.name)
                .filter((name) => name && name.startsWith(prefix));
        return { vms: mine(vms), emulators: mine(emulators) };
    }

    // Deleting a VM returns before the VM is gone, and its emulators are garbage collected after it.
    async waitForNoLeftovers(
        prefix = config.RUN_ID,
        { timeout = 5 * 60 * 1000 } = {},
    ) {
        let last;
        try {
            await waitFor(
                `no VMs or emulators named ${prefix}* on the cluster`,
                async () => {
                    last = await this.leftovers(prefix);
                    return last.vms.length === 0 && last.emulators.length === 0;
                },
                { timeout },
            );
        } catch (e) {
            throw new Error(
                `${e.message} Still there: ${JSON.stringify(last)}`,
            );
        }
    }

    // For teardown after a failed case. Never part of an assertion.
    async deleteLeftovers(prefix = config.RUN_ID) {
        const { vms, emulators } = await this.leftovers(prefix);
        for (const name of emulators) {
            await this.deleteEmulator(name);
        }
        for (const name of vms) {
            await this.deleteVm(name);
        }
        return { vms, emulators };
    }
}

module.exports = { Orka };
