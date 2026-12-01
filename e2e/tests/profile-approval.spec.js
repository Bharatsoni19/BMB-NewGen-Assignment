const { test, expect } = require("@playwright/test");
const { loginAsManager } = require("./helpers");

test("persists a new profile request, approves it, and permits the new user to sign in", async ({ page }) => {
  const email = `e2e-${crypto.randomUUID()}@bmb.invalid`;
  await page.goto("/index.html");
  await page.locator("#openSignInBtn").click();
  await page.locator("#goNewProfile").click();
  await page.locator("#npName").fill("Browser Test Customer");
  await page.locator("#npEmail").fill(email);
  await page.locator("#npBranch").selectOption("BR01");
  const submitResponse = page.waitForResponse(response =>
    response.url().endsWith("/api/v1/profiles") && response.request().method() === "POST"
  );
  await page.locator("#submitNewProfile").click();
  const submitted = await submitResponse;
  expect(submitted.status()).toBe(201);
  const request = await submitted.json();
  expect(request.status).toBe("PENDING");
  expect(request.requestId).toBeTruthy();

  await loginAsManager(page);
  await page.locator("#navApprovals").click();
  const requestCard = page.locator("#approvalList .panel").filter({ hasText: email });
  await expect(requestCard).toBeVisible();
  const decisionResponse = page.waitForResponse(response =>
    response.url().includes("/api/v1/profiles/") && response.url().endsWith("/decision")
  );
  await requestCard.getByRole("button", { name: "Approve" }).click();
  const decision = await (await decisionResponse).json();
  expect(decision.status).toBe("APPROVED");
  expect(decision.temporaryPassword).toHaveLength(20);
  expect(decision.accountId).toMatch(/^ACC/);

  const loginResponse = await page.request.post("/api/v1/auth/login", {
    data: { identity: email, password: decision.temporaryPassword }
  });
  expect(loginResponse.status()).toBe(200);
  expect((await loginResponse.json()).user.role).toBe("CUSTOMER");
});
