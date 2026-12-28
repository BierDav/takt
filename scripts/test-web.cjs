// Run from scripts/test-service --web. The service and credentials exist only for this test.
const assert = require("node:assert/strict");
const { chromium } = require("playwright-core");
const origin = "http://127.0.0.1:58405";
const code = process.env.TAKT_INTEGRATION_KEY;

async function test(page) {
    const errors = [];
    const bundles = [];
    page.on("pageerror", e => errors.push(e.message));
    page.on("response", r => {
        if (r.url().endsWith(".wasm")) bundles.push(r.headers());
    });
    const button = name => page.getByRole("button", { name, exact: true });
    const field = name => page.getByRole("textbox", { name, exact: true });
    const visible = text => page.getByText(text, { exact: false }).first().waitFor({ state: "visible" });
    // Compose puts the accessible nodes behind the canvas. Click the center of the real control.
    async function tap(locator) {
        await locator.waitFor({ state: "visible" });
        const box = await locator.boundingBox();
        assert.ok(box);
        await page.mouse.click(box.x + box.width / 2, box.y + box.height / 2);
        // Wait for the Compose dialog animation and its IME bridge to settle.
        await page.waitForTimeout(400);
    }
    async function type(name, value) {
        await tap(field(name));
        await page.waitForFunction(() => {
            let focus = document.activeElement;
            while (focus?.shadowRoot?.activeElement) focus = focus.shadowRoot.activeElement;
            return focus && (focus.matches('input, textarea') || focus.isContentEditable);
        });
        await page.keyboard.insertText(value);
    }
    async function add(title) {
        await tap(button("+ Aufgabe"));
        await type("Was steht an?", title);
        await tap(button("Speichern"));
        await visible(title);
    }
    async function pair(key) {
        await tap(button("Gerät koppeln"));
        await type("Kopplungscode", key);
        await tap(button("Verbinden"));
    }
    await page.goto(origin, { waitUntil: "networkidle" });
    await button("Liste").waitFor();
    assert.ok(bundles.length >= 2);
    for (const headers of bundles) {
        assert.equal(headers["content-type"], "application/wasm");
        assert.equal(headers["content-encoding"], "gzip");
    }
    await tap(button("Liste"));
    await add("Lokale Skizze");
    await page.reload({ waitUntil: "networkidle" });
    await tap(button("Liste"));
    await visible("Lokale Skizze");
    await pair("0".repeat(64));
    await visible("Kopplungscode ungültig");
    await pair(code);
    await visible("Synchronisiert");
    await tap(button("Liste"));
    assert.doesNotMatch(await page.locator("body").ariaSnapshot(), /Lokale Skizze/);
    const uploaded = page.waitForResponse(r => r.request().method() === "PUT" && r.status() === 204);
    await add("Tanzschritt im Web");
    const result = await uploaded;
    assert.ok(!result.request().postData().includes("Tanzschritt"));
    await visible("Synchronisiert");
    await page.route("**/v1/changes/*", route => route.abort());
    await add("Unterwegs erfasst");
    await visible("Offline");
    const cache = await page.evaluate(() => JSON.stringify(localStorage));
    assert.match(cache, /takt\.outbox\./);
    assert.ok(!cache.includes(code) && !cache.includes("Unterwegs erfasst"));
    await page.unroute("**/v1/changes/*");
    const retried = page.waitForResponse(r => r.request().method() === "PUT" && r.status() === 204);
    await page.reload({ waitUntil: "networkidle" });
    await retried;
    await visible("Synchronisiert");
    await tap(button("Liste"));
    await visible("Tanzschritt im Web");
    await visible("Unterwegs erfasst");
    await tap(button("Kompass"));
    await tap(button("Verbindung trennen"));
    await button("Gerät koppeln").waitFor();
    assert.equal(await page.evaluate(() => sessionStorage.getItem("takt.pairing")), null);
    await tap(button("Liste"));
    await visible("Lokale Skizze");
    assert.doesNotMatch(await page.locator("body").ariaSnapshot(), /Tanzschritt im Web/);
    await page.setViewportSize({ width: 390, height: 844 });
    await tap(button("Woche"));
    await field("Worauf bin ich stolz?").waitFor();
    assert.deepEqual(errors, []);
    console.log("Wasm, browser storage, pairing, encrypted sync, offline retry, sign-out and mobile layout OK");
}

(async () => {
    const browser = await chromium.launch({ executablePath: process.env.CHROME, args: ["--enable-unsafe-swiftshader"] });
    try {
        const page = await browser.newPage({ viewport: { width: 1180, height: 840 }, locale: "de-AT" });
        page.setDefaultTimeout(12000);
        try { await test(page); }
        catch (error) {
            console.error((await page.locator("body").ariaSnapshot()).replaceAll(code, "[redacted]").slice(0, 1300));
            throw error;
        }
    } finally {
        await browser.close();
    }
})().catch(error => {
    console.error(error.message.replaceAll(code, "[redacted]"));
    process.exitCode = 1;
});
