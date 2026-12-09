config.client = config.client || {};
config.client.mocha = Object.assign({}, config.client.mocha, { timeout: 300000 });
// The debugging connection gives the user gesture requestDevice needs to the top-level page, not to Karma's iframe.
config.client.useIframe = false;
config.client.runInParent = true;
config.client.kalugaBluetooth = { testPeripheral: process.env.KALUGA_BLUETOOTH_TEST_PERIPHERAL || null };
// A scenario reports nothing to Karma until it ends.
config.browserNoActivityTimeout = 600000;

const debugPort = process.env.KALUGA_BLUETOOTH_CHROME_DEBUG_PORT;
if (debugPort) {
    config.customLaunchers = Object.assign({}, config.customLaunchers, {
        ChromeHeadlessDebugging: { base: "ChromeHeadless", flags: ["--remote-debugging-port=" + debugPort] },
    });
    config.browsers = ["ChromeHeadlessDebugging"];
}
