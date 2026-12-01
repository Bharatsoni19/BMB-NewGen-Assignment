const { test, expect } = require("@playwright/test");
const { e2ePassword } = require("./helpers");

test("rejects bad credentials, opens the protected dashboard, and revokes the session", async ({ page }) => {
  await page.goto("/index.html");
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
