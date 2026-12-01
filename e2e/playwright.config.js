const { defineConfig } = require("@playwright/test");

module.exports = defineConfig({
  testDir: "./tests",
  fullyParallel: false,
  workers: 1,
  reporter: [["list"], ["html", { outputFolder: "playwright-report", open: "never" }]],
  outputDir: "test-results",
  use: {
    baseURL: process.env.BMB_E2E_BASE_URL || "http://127.0.0.1:8080",
    browserName: "chromium",
    channel: process.env.BMB_E2E_CHANNEL || undefined,
    headless: true,
    trace: "retain-on-failure"
  }
});
