const { test, expect } = require("@playwright/test");
const { loginAsManager, loginAsCustomer, sessionToken } = require("./helpers");

test("creates, reads back, and reverses a persisted deposit through the dashboard", async ({ page }) => {
  const unauthorized = await page.request.get("/api/v1/transactions");
  expect(unauthorized.status()).toBe(401);

  await loginAsManager(page);
  const token = await sessionToken(page);
  const accountsResponse = await page.request.get("/api/v1/accounts?limit=100", {
    headers: { Authorization: `Bearer ${token}` }
  });
  expect(accountsResponse.status()).toBe(200);
  const before = (await accountsResponse.json()).find(account => account.accountId === "ACC1001");
  expect(before).toBeTruthy();

  await page.locator('.action-btn[data-action="deposit"]').click();
  await page.locator("#destAccount").fill("ACC1001");
  await page.locator("#amount").fill("0.01");
  await page.locator("#txnId").fill(`E2E-CANCEL-${crypto.randomUUID()}`);
  await page.locator('#txForm button[type="submit"]').click();
  await expect(page).toHaveURL(/payment\.html$/);
  await page.locator("#cancelPayment").click();
  await expect(page).toHaveURL(/dashboard\.html$/);

  const depositId = `E2E-DEP-${crypto.randomUUID()}`;
  await page.locator('.action-btn[data-action="deposit"]').click();
  await page.locator("#destAccount").fill("ACC1001");
  await page.locator("#amount").fill("0.01");
  await page.locator("#txnId").fill(depositId);
  await page.locator('#txForm button[type="submit"]').click();
  await expect(page).toHaveURL(/payment\.html$/);
  await page.locator("#confirmPayment").click();
  await expect(page.locator("#receiptStatus")).toHaveText("SUCCESS");
  await page.getByRole("button", { name: "Back to dashboard" }).click();
  await expect(page).toHaveURL(/dashboard\.html$/);

  await page.locator('.nav-item[data-view="transactions"]').click();
  const transactionRow = page.locator("#allTxTableBody tr").filter({ hasText: depositId });
  await expect(transactionRow).toBeVisible();
  await expect(transactionRow).toContainText("SUCCESS");

  await page.locator('.nav-item[data-view="overview"]').click();
  await page.locator('.action-btn[data-action="withdraw"]').click();
  await page.locator("#sourceAccount").fill("ACC1001");
  await page.locator("#amount").fill("0.01");
  await page.locator("#txnId").fill(`E2E-WDR-${crypto.randomUUID()}`);
  await page.locator('#txForm button[type="submit"]').click();
  await expect(page).toHaveURL(/payment\.html$/);
  await page.locator("#confirmPayment").click();
  await expect(page.locator("#receiptStatus")).toHaveText("SUCCESS");
  await page.getByRole("button", { name: "Back to dashboard" }).click();

  const afterResponse = await page.request.get("/api/v1/accounts?limit=100", {
    headers: { Authorization: `Bearer ${token}` }
  });
  expect(afterResponse.status()).toBe(200);
  const after = (await afterResponse.json()).find(account => account.accountId === "ACC1001");
  expect(after.balance).toBe(before.balance);
});

test("customer can transact and search only their own history", async ({ page }) => {
  await loginAsCustomer(page);
  const token = await sessionToken(page);
  const accountsResponse = await page.request.get("/api/v1/accounts", {
    headers: { Authorization: `Bearer ${token}` }
  });
  expect(accountsResponse.status()).toBe(200);
  const accounts = await accountsResponse.json();
  expect(accounts).toHaveLength(1);
  expect(accounts[0].customerId).toBe("CUS001");

  const transactionId = `E2E-CUS-${crypto.randomUUID()}`;
  await page.locator('.action-btn[data-action="deposit"]').click();
  await page.locator("#amount").fill("0.01");
  await page.locator("#txnId").fill(transactionId);
  await page.locator('#txForm button[type="submit"]').click();
  await expect(page).toHaveURL(/payment\.html$/);
  await page.locator("#confirmPayment").click();
  await expect(page.locator("#receiptStatus")).toHaveText("SUCCESS");
  await page.getByRole("button", { name: "Back to dashboard" }).click();

  await page.locator('.nav-item[data-view="transactions"]').click();
  await page.locator("#transactionSearch").fill(transactionId);
  await page.locator("#transactionSearchForm").getByRole("button", { name: "Search" }).click();
  await expect(page.locator("#allTxTableBody tr").filter({ hasText: transactionId })).toContainText("SUCCESS");
});
