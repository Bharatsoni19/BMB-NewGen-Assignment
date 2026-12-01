const { expect } = require("@playwright/test");

function e2ePassword() {
  const password = process.env.BMB_E2E_PASSWORD;
  if (!password) {
    throw new Error("Set BMB_E2E_PASSWORD to the isolated E2E database password.");
  }
  return password;
}

async function loginAsManager(page) {
  await page.goto("/index.html");
  await page.locator("#openSignInBtn").click();
  await page.locator('.role-card[data-role="MANAGER"]').click();
  await page.locator("#loginPass").fill(e2ePassword());
  await page.locator("#doLogin").click();
  await expect(page).toHaveURL(/dashboard\.html$/);
}

async function loginAsCustomer(page) {
  await page.goto("/index.html");
  await page.locator("#openSignInBtn").click();
  await page.locator('.role-card[data-role="CUSTOMER"]').click();
  await page.locator("#loginPass").fill(e2ePassword());
  await page.locator("#doLogin").click();
  await expect(page).toHaveURL(/dashboard\.html$/);
}

async function sessionToken(page) {
  return page.evaluate(() => JSON.parse(sessionStorage.getItem("bmb_session")).token);
}

module.exports = { loginAsManager, loginAsCustomer, sessionToken, e2ePassword };
