const { test, expect } = require("@playwright/test");
const { loginAsManager } = require("./helpers");

const viewports = [
  { width: 1440, height: 900, orbSize: 480 },
  { width: 1280, height: 720, orbSize: 480 },
  { width: 1024, height: 768, orbSize: 360 },
  { width: 768, height: 1024, orbSize: 360 },
  { width: 390, height: 844, orbSize: 320 },
  { width: 320, height: 700, orbSize: 288 }
];

test("landing page stays inside common Edge viewports and exposes its mobile menu", async ({ page }) => {
  await page.goto("/index.html");

  for (const viewport of viewports) {
    await page.setViewportSize(viewport);
    const layout = await page.evaluate(() => ({
      viewportWidth: window.innerWidth,
      pageWidth: document.documentElement.scrollWidth,
      heroRight: document.querySelector(".hero-inner").getBoundingClientRect().right,
      orbRight: document.querySelector(".orb-stage").getBoundingClientRect().right,
      orbWidth: document.querySelector(".orb-stage").getBoundingClientRect().width,
      orbHeight: document.querySelector(".orb-stage").getBoundingClientRect().height
    }));

    expect(layout.pageWidth, `page overflow at ${viewport.width}px`).toBeLessThanOrEqual(layout.viewportWidth);
    expect(layout.heroRight, `hero overflow at ${viewport.width}px`).toBeLessThanOrEqual(layout.viewportWidth + 1);
    expect(layout.orbRight, `hero graphic overflow at ${viewport.width}px`).toBeLessThanOrEqual(layout.viewportWidth + 1);
    expect(layout.orbWidth, `orb stage width at ${viewport.width}px`).toBeCloseTo(viewport.orbSize, 0);
    expect(layout.orbHeight, `orb stage height at ${viewport.width}px`).toBeCloseTo(viewport.orbSize, 0);
  }

  await page.setViewportSize({ width: 390, height: 844 });
  await page.locator("#mobileMenuBtn").click();
  await expect(page.locator("#primaryNavLinks")).toBeVisible();
  await page.locator("#openSignInBtn").click();
  await expect(page.locator("#signInModal")).toHaveClass(/open/);
});

test("dashboard remains within desktop, tablet, and phone widths", async ({ page }) => {
  await loginAsManager(page);

  for (const viewport of viewports) {
    await page.setViewportSize(viewport);
    const layout = await page.evaluate(() => {
      const bounds = [".sidebar", ".main-content", ".topbar", ".topbar-right", ".dashboard-body", ".dashboard-footer"]
        .map(selector => ({
          selector,
          right: document.querySelector(selector).getBoundingClientRect().right
        }));
      return {
        viewportWidth: window.innerWidth,
        pageWidth: document.documentElement.scrollWidth,
        footerInMainContent: document.querySelector(".dashboard-footer").parentElement === document.querySelector(".main-content"),
        overflowing: bounds.filter(element => element.right > window.innerWidth + 1)
      };
    });

    expect(layout.pageWidth, `page overflow at ${viewport.width}px`).toBeLessThanOrEqual(layout.viewportWidth);
    expect(layout.footerInMainContent, "dashboard footer should follow the dashboard content").toBe(true);
    expect(layout.overflowing, `dashboard elements overflow at ${viewport.width}px`).toEqual([]);
  }
});
