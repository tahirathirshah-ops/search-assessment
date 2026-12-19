import { test, expect } from "@playwright/test";

test("search, filter, and paging reset back to page 1", async ({ page }) => {
  await page.goto("/");

  const searchInput = page.getByLabel("Product name prefix");
  const categorySelect = page.getByLabel("Category");

  await searchInput.fill("alpha");
  await categorySelect.selectOption("TOOLS");

  await expect(page.getByText("3 products found")).toBeVisible();

  const dataRows = page.getByRole("row").filter({ has: page.getByRole("cell") });
  await expect(dataRows).toHaveCount(3);
  await expect(dataRows.nth(0)).toContainText("FIX-001");
  await expect(dataRows.nth(0)).toContainText("$100.00");
  await expect(dataRows.nth(1)).toContainText("FIX-002");
  await expect(dataRows.nth(1)).toContainText("$120.00");
  await expect(dataRows.nth(2)).toContainText("FIX-003");
  await expect(dataRows.nth(2)).toContainText("$150.00");
  await expect(page.getByText("FIX-004")).toHaveCount(0);

  await searchInput.fill("");
  await categorySelect.selectOption("");
  await expect(page.getByText("Page 1 of 2376")).toBeVisible();

  await page.getByRole("button", { name: "Next" }).click();
  await expect(page.getByText("Page 2 of 2376")).toBeVisible();

  await searchInput.fill("item");
  await expect(page.getByText("Page 1 of 2375")).toBeVisible();
});

test("rapid typing debounces to one request and stale responses never win", async ({ page }) => {
  let recordedQueries = [];
  let staleRequestSeen = false;

  await page.route("**/api/products/search*", async (route) => {
    const url = new URL(route.request().url());
    const q = url.searchParams.get("q") ?? "";
    recordedQueries.push(q);

    if (q === "a") {
      staleRequestSeen = true;
      await new Promise((resolve) => setTimeout(resolve, 1500));
      try {
        await route.fulfill({
          status: 200,
          contentType: "application/json",
          body: JSON.stringify({
            items: [
              { id: "STALE-001", name: "Stale A Result", category: "TOOLS", priceCents: 9999 },
            ],
            page: 0,
            size: 20,
            total: 1,
            totalPages: 1,
          }),
        });
      } catch {
        // Request may have already been aborted by the browser when a newer search started.
      }
      return;
    }

    if (q === "alpha") {
      await route.fulfill({
        status: 200,
        contentType: "application/json",
        body: JSON.stringify({
          items: [
            { id: "FRESH-001", name: "Fresh Alpha Result", category: "TOOLS", priceCents: 10000 },
          ],
          page: 0,
          size: 20,
          total: 1,
          totalPages: 1,
        }),
      });
      return;
    }

    await route.fulfill({
      status: 200,
      contentType: "application/json",
      body: JSON.stringify({
        items: [],
        page: 0,
        size: 20,
        total: 0,
        totalPages: 0,
      }),
    });
  });

  await page.goto("/");
  await expect(page.getByText("0 products found")).toBeVisible();

  const searchInput = page.getByLabel("Product name prefix");

  // Trigger delayed q=a request, then quickly type the rest of "alpha".
  await searchInput.fill("a");
  await expect.poll(() => staleRequestSeen).toBe(true);
  await searchInput.pressSequentially("lpha", { delay: 40 });

  await expect(page.getByText("FRESH-001")).toBeVisible();
  await expect(page.getByText("1 product found")).toBeVisible();

  // Wait past the 1500 ms stale delay and confirm stale data never overwrites fresh results.
  await page.waitForTimeout(1600);
  await expect(page.getByText("FRESH-001")).toBeVisible();
  await expect(page.getByText("STALE-001")).toHaveCount(0);
  await expect(page.getByText("Loading products...")).toHaveCount(0);

  // Fresh load to verify rapid typing ("alpha" at 50 ms/keystroke) sends a single q=alpha request.
  await page.goto("/");
  await expect(page.getByText("0 products found")).toBeVisible();
  recordedQueries = [];

  await searchInput.pressSequentially("alpha", { delay: 50 });
  await expect(page.getByText("FRESH-001")).toBeVisible();
  await page.waitForTimeout(500);

  expect(recordedQueries).toEqual(["alpha"]);
});

test("shows empty state for regex wildcard and alert on server error", async ({ page }) => {
  await page.goto("/");

  const searchInput = page.getByLabel("Product name prefix");
  await searchInput.fill(".*");

  await expect(page.getByText("0 products found")).toBeVisible();
  await expect(page.getByText("No products found")).toBeVisible();

  await page.route("**/api/products/search*", async (route) => {
    await route.fulfill({
      status: 500,
      contentType: "application/json",
      body: JSON.stringify({ error: "internal failure details" }),
    });
  });

  await page.getByLabel("Category").selectOption("TOOLS");
  const alert = page.getByRole("alert");
  await expect(alert).toBeVisible();
  await expect(alert).toContainText("Unable to load products. Please try again.");
});
