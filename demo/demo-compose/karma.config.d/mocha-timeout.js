// Mocha gives a test 2 s by default. The first Compose UI test of a browser run also pays for loading
// Skiko and the fonts, and on a loaded CI runner that can exceed 2 s: it then fails with a bare "Error"
// (EditTaskTest.loading_showsOverlay did, on main and on several branches). A test that really hangs
// still fails, only later.
config.client = config.client || {};
config.client.mocha = config.client.mocha || {};
config.client.mocha.timeout = 30000;
