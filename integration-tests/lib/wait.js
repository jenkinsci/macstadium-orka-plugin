const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

// Calls `probe` until it returns something other than undefined, null or false, and returns that value.
const waitFor = async (
    description,
    probe,
    { timeout = 10 * 60 * 1000, interval = 5000 } = {},
) => {
    const deadline = Date.now() + timeout;
    let lastError;

    for (;;) {
        try {
            const value = await probe();
            if (value !== undefined && value !== null && value !== false) {
                return value;
            }
            lastError = undefined;
        } catch (e) {
            lastError = e;
        }

        if (Date.now() + interval > deadline) {
            const reason = lastError ? ` Last error: ${lastError.message}` : '';
            throw new Error(
                `Timed out after ${Math.round(timeout / 1000)}s waiting for ${description}.${reason}`,
            );
        }
        await sleep(interval);
    }
};

module.exports = { sleep, waitFor };
