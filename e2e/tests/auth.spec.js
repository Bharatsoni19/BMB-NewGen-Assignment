const { test, expect } = require("@playwright/test");
const { e2ePassword } = require("./helpers");

test("rejects bad credentials, opens the protected dashboard, and revokes the session", async ({ page }) => {
  await page.goto("/index.html");
  await expect(page.locator(".footer-brand .logo strong")).toHaveText("BMB Big Money Banking");
  await page.locator("#openSignInBtn").click();
  await expect(page.locator(".role-card")).toHaveCount(3);
  await page.locator('.role-card[data-role="MANAGER"]').click();
  await page.locator("#loginPass").fill("invalid-e2e-password");
  await page.locator("#doLogin").click();
  await expect(page.locator("#toastContainer")).toContainText("Invalid identity or password");
  await expect(page).toHaveURL(/index\.html$/);

  await page.locator("#loginPass").fill(e2ePassword());
  await page.locator("#doLogin").click();
  await expect(page).toHaveURL(/dashboard\.html$/);
  await expect(page.locator("#userName")).toHaveText("Neha Gupta");

  const token = await page.evaluate(() => JSON.parse(sessionStorage.getItem("bmb_session")).token);
  await page.locator('.nav-item[data-view="accounts"]').click();
  await expect(page.locator("#custTableBody tr").first()).toBeVisible();

  await page.locator("#signOutBtn").click();
  await expect(page).toHaveURL(/index\.html$/);
  const denied = await page.request.get("/api/v1/accounts", {
    headers: { Authorization: `Bearer ${token}` }
  });
  expect(denied.status()).toBe(401);
});

test("dashboard live demo runs and stops local-only activity without posting transactions", async ({ page }) => {
  let transactionPosts = 0;
  page.on("request", request => {
    if (request.method() === "POST" && request.url().endsWith("/api/v1/transactions")) {
      transactionPosts += 1;
    }
  });
  await page.goto("/index.html");
  await expect(page.locator(".nav-links #openSimulationBtn")).toHaveText("Live Demo");
  await page.locator(".nav-links #openSimulationBtn").click();
  await page.locator('.role-card[data-role="MANAGER"]').click();
  await page.locator("#loginPass").fill(e2ePassword());
  await page.locator("#doLogin").click();
  await expect(page).toHaveURL(/dashboard\.html$/);
  await expect(page.locator("#demoRunStatus")).toHaveText("Running");

  const token = await page.evaluate(() => JSON.parse(sessionStorage.getItem("bmb_session")).token);
  const response = await page.request.get("/api/v1/accounts?limit=100", {
    headers: { Authorization: `Bearer ${token}` }
  });
  const before = (await response.json()).find(account => account.accountId === "ACC1001").balance;

  await expect(page.locator("#demoActivity tr")).toHaveCount(2, { timeout: 5000 });
  await page.locator("#stopDemoSimulation").click();
  await expect(page.locator("#demoRunStatus")).toHaveText("Stopped");
  const rowsWhenStopped = await page.locator("#demoActivity tr").count();
  await page.waitForTimeout(1700);
  await expect(page.locator("#demoActivity tr")).toHaveCount(rowsWhenStopped);

  const afterResponse = await page.request.get("/api/v1/accounts?limit=100", {
    headers: { Authorization: `Bearer ${token}` }
  });
  const after = (await afterResponse.json()).find(account => account.accountId === "ACC1001").balance;
  expect(after).toBe(before);
  expect(transactionPosts).toBe(0);

  await page.locator("#signOutBtn").click();
  await expect(page).toHaveURL(/index\.html$/);
});

test("client sessions with malformed or expired timestamps are cleared", async ({ page }) => {
  await page.addInitScript(() => {
    sessionStorage.setItem("bmb_session", JSON.stringify({
      token: "local-test-token",
      role: "MANAGER",
      expiresAt: "not-a-date"
    }));
  });
  await page.goto("/index.html");

  const session = await page.evaluate(() => window.BMB_AUTH.getSession());
  expect(session).toBeNull();
  expect(await page.evaluate(() => sessionStorage.getItem("bmb_session"))).toBeNull();
});

test("inactive client sessions clear themselves at the advertised expiry", async ({ page }) => {
  await page.addInitScript(() => {
    sessionStorage.setItem("bmb_session", JSON.stringify({
      token: "local-test-token",
      role: "MANAGER",
      expiresAt: new Date(Date.now() + 500).toISOString()
    }));
  });
  await page.goto("/index.html");
  await page.evaluate(() => window.BMB_AUTH.getSession());

  await expect.poll(() => page.evaluate(() => sessionStorage.getItem("bmb_session"))).toBeNull();
});

test("dashboard demo activity is local and the Stop control halts the stream", async ({ page }) => {
  let transactionPosts = 0;
  await page.addInitScript(() => {
    sessionStorage.setItem("bmb_session", JSON.stringify({
      token: "local-test-token",
      id: "MGR001",
      name: "Demo Manager",
      role: "MANAGER",
      branchId: "BR01",
      expiresAt: new Date(Date.now() + 30 * 60 * 1000).toISOString()
    }));
  });
  await page.route("**/api/v1/**", route => {
    if (route.request().method() === "POST" && route.request().url().endsWith("/api/v1/transactions")) {
      transactionPosts += 1;
    }
    return route.fulfill({
      status: 200,
      contentType: "application/json",
      body: route.request().url().includes("/transactions") ? "[]" : "{}"
    });
  });
  await page.goto("/dashboard.html");
  await page.locator('.nav-item[data-view="demo"]').click();
  await page.locator("#startDemoSimulation").click();
  await expect(page.locator("#demoActivity tr")).toHaveCount(2, { timeout: 5000 });
  await page.locator("#stopDemoSimulation").click();
  await expect(page.locator("#demoRunStatus")).toHaveText("Stopped");

  const rowsWhenStopped = await page.locator("#demoActivity tr").count();
  await page.waitForTimeout(1700);
  await expect(page.locator("#demoActivity tr")).toHaveCount(rowsWhenStopped);
  expect(transactionPosts).toBe(0);
});

test("sign-out clears the local session and returns home if the server is unavailable", async ({ page }) => {
  await page.goto("/index.html");
  await page.evaluate(() => window.BMB_AUTH.login({
    token: "local-test-token",
    user: {
      id: "MGR001",
      name: "Demo Manager",
      role: "MANAGER",
      branchId: "BR01"
    },
    expiresAt: new Date(Date.now() + 30 * 60 * 1000).toISOString()
  }));
  await page.route("**/api/v1/**", route => {
    if (route.request().url().endsWith("/api/v1/auth/logout")) return route.abort();
    return route.fulfill({
      status: 200,
      contentType: "application/json",
      body: route.request().url().includes("/transactions") ? "[]" : "{}"
    });
  });
  await page.goto("/dashboard.html");
  await page.locator("#signOutBtn").click();

  await expect(page).toHaveURL(/index\.html$/);
  expect(await page.evaluate(() => sessionStorage.getItem("bmb_session"))).toBeNull();
});

test("shows a sign-in notice when the server rejects an existing dashboard session", async ({ page }) => {
  await page.goto("/index.html");
  await page.evaluate(() => window.BMB_AUTH.login({
    token: "expired-test-token",
    user: {
      id: "MGR001",
      name: "Demo Manager",
      role: "MANAGER",
      branchId: "BR01"
    },
    expiresAt: new Date(Date.now() + 30 * 60 * 1000).toISOString()
  }));
  await page.route("**/api/v1/**", route => route.fulfill({
    status: 401,
    contentType: "application/json",
    body: JSON.stringify({ message: "Sign in to continue" })
  }));
  await page.goto("/dashboard.html");

  await expect(page).toHaveURL(/index\.html$/);
  await expect(page.locator("#toastContainer")).toContainText(
    "Your sign-in session could not be verified by the server"
  );
});
