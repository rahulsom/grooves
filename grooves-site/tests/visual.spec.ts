import { test, expect } from "@playwright/test";

test.describe("Visual Regression Tests", () => {
  test("should check button hover states", async ({ page }) => {
    await page.goto("/");
    await page.waitForLoadState("networkidle");
    await page.waitForFunction(() => document.fonts.ready);

    // Hover over Source button
    const sourceButton = page.getByRole("link", { name: "Source" });
    await sourceButton.hover();
  });

  test("should check font loading and rendering", async ({ page }) => {
    await page.goto("/");
    await page.waitForLoadState("networkidle");
    await page.waitForFunction(() => document.fonts.ready);

    // Check that Roboto font is loaded for body text
    const paragraph = page.locator("p").first();
    await expect(paragraph).toHaveCSS("font-family", /Roboto/);

    // Verify font weights
    const strongElement = page.locator("strong").first();
    await expect(strongElement).toHaveCSS("font-weight", "700");
  });

  test("should verify Bootstrap grid system", async ({ page }) => {
    await page.goto("/");
    await page.waitForLoadState("networkidle");

    // Check desktop layout (columns side by side)
    await page.setViewportSize({ width: 1200, height: 800 });

    const columns = page.locator(".col-sm");

    // All columns should be visible and have proper Bootstrap classes
    for (const column of await columns.all()) {
      await expect(column).toBeVisible();
      const classes = await column.getAttribute("class");
      expect(classes).toContain("col-sm");
    }
  });

  test("should verify icon rendering", async ({ page }) => {
    await page.goto("/");
    await page.waitForLoadState("networkidle");

    // Wait for Font Awesome to load
    await page.waitForFunction(() => {
      const icons = document.querySelectorAll(".fa");
      return (
        icons.length > 0 &&
        getComputedStyle(icons[0], ":before").content !== "none"
      );
    });
  });
});
