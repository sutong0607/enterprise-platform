import { expect, test } from "@playwright/test";
import { existsSync, mkdirSync, writeFileSync } from "node:fs";
import { join, resolve } from "node:path";
import { Api, closeRedis, loginUi } from "../support/api";

const RETIRED_IDS = ["1003", "1026", "1116", "1117", "1122"];
const EVIDENCE_DIR = resolve(
  process.cwd(),
  "..",
  "docs",
  "evidence",
  "stage15a",
);

function flattenMenus(nodes: any[], out: any[] = []): any[] {
  for (const node of nodes) {
    out.push(node);
    flattenMenus(node.children ?? [], out);
  }
  return out;
}

test.describe("Stage 15-1 · 旧占位菜单清理", () => {
  let api: Api;
  let allMenus: any[] = [];
  let permissionCount = 0;

  test.beforeAll(async () => {
    mkdirSync(EVIDENCE_DIR, { recursive: true });
    api = await Api.create();
    const admin = await api.login("admin", "Admin@123456");
    const me = await api.ok<any>("GET", "/auth/me", {
      token: admin.accessToken,
    });
    allMenus = flattenMenus(me.menus);
    permissionCount = me.permissions.length;
  });

  test.afterAll(async () => {
    await api.dispose();
    await closeRedis();
  });

  test("admin 的 /auth/me 不再含 5 个占位 C 菜单，37 个真实页面仍映射到 view 文件", async () => {
    const cMenus = allMenus.filter((menu) => menu.menuType === "C");
    const ids = new Set(allMenus.map((menu) => String(menu.id)));
    const missing = cMenus.filter(
      (menu) =>
        !existsSync(
          resolve(
            process.cwd(),
            "..",
            "frontend",
            "src",
            "views",
            `${menu.componentPath}.vue`,
          ),
        ),
    );

    expect(cMenus).toHaveLength(37);
    for (const id of RETIRED_IDS) expect(ids.has(id)).toBe(false);
    expect(missing).toEqual([]);
    expect(permissionCount).toBe(178);

    writeFileSync(
      join(EVIDENCE_DIR, "auth-me-after-summary.json"),
      JSON.stringify(
        {
          stage: "15-1",
          generatedAt: new Date().toISOString(),
          adminPermissions: permissionCount,
          menuNodes: allMenus.length,
          menuCounts: {
            M: allMenus.filter((menu) => menu.menuType === "M").length,
            C: cMenus.length,
            F: allMenus.filter((menu) => menu.menuType === "F").length,
          },
          retiredIdsAbsent: RETIRED_IDS,
          cPaths: cMenus.map((menu) =>
            `/${menu.routePath}`.replace(/^\/+/, "/"),
          ),
        },
        null,
        2,
      ),
    );
  });

  test("37 个真实页面全部可进入，5 个旧路径自动跳转且不再出现占位页", async ({
    page,
  }) => {
    const pageErrors: string[] = [];
    page.on("pageerror", (error) => pageErrors.push(error.message));
    await loginUi(page, "admin", "Admin@123456");

    // The retired pages are not rendered in the sidebar; the now-empty 平台扩展 directory is
    // skipped by SidebarMenuItem because visibleChildren.length === 0.
    const sidebarText = await page.locator(".app-sidebar").innerText();
    for (const label of ["租户管理", "权限点管理", "统一搜索", "平台扩展"]) {
      expect(sidebarText).not.toContain(label);
    }
    await page.screenshot({
      path: join(EVIDENCE_DIR, "after-login-sidebar.png"),
    });

    const cMenus = allMenus.filter((menu) => menu.menuType === "C");
    const pageResults: Array<{
      path: string;
      name: string;
      ok: boolean;
      detail?: string;
    }> = [];
    for (const menu of cMenus) {
      const path = `/${String(menu.routePath).replace(/^\/+/, "")}`;
      let ok = false;
      let detail = "";
      try {
        await page.goto(path, {
          waitUntil: "domcontentloaded",
          timeout: 20_000,
        });
        await page.waitForFunction(
          (expected) => window.location.pathname === expected,
          path,
          { timeout: 10_000 },
        );
        await page.waitForTimeout(250);
        const placeholderCount = await page
          .locator(".placeholder-page")
          .count();
        ok = placeholderCount === 0;
        if (!ok) detail = "RoutePlaceholder rendered";
      } catch (error) {
        detail = error instanceof Error ? error.message : String(error);
      }
      pageResults.push({
        path,
        name: menu.menuName,
        ok,
        ...(detail ? { detail } : {}),
      });
    }

    const redirects: Array<{
      from: string;
      to: string;
      actual: string;
      ok: boolean;
    }> = [];
    const expectedRedirects: Array<[string, string, string]> = [
      ["/extend/openplatform", "/open/app", "redirect-openplatform.png"],
      ["/extend/knowledge", "/kb/doc", "redirect-knowledge.png"],
      ["/extend/search", "/dashboard", "redirect-search.png"],
      ["/system/tenant", "/dashboard", "redirect-tenant.png"],
      ["/system/permission", "/dashboard", "redirect-permission.png"],
    ];
    for (const [from, to, shot] of expectedRedirects) {
      await page.goto(from, { waitUntil: "domcontentloaded", timeout: 20_000 });
      await page.waitForFunction(
        (expected) => window.location.pathname === expected,
        to,
        {
          timeout: 10_000,
        },
      );
      const actual = new URL(page.url()).pathname;
      const placeholderCount = await page.locator(".placeholder-page").count();
      redirects.push({
        from,
        to,
        actual,
        ok: actual === to && placeholderCount === 0,
      });
      await page.screenshot({ path: join(EVIDENCE_DIR, shot) });
    }

    const failedPages = pageResults.filter((result) => !result.ok);
    const failedRedirects = redirects.filter((result) => !result.ok);
    expect(failedPages).toEqual([]);
    expect(failedRedirects).toEqual([]);
    expect(pageErrors).toEqual([]);

    writeFileSync(
      join(EVIDENCE_DIR, "browser-verification.json"),
      JSON.stringify(
        {
          stage: "15-1",
          generatedAt: new Date().toISOString(),
          realPagesChecked: pageResults.length,
          realPagesPassed: pageResults.filter((result) => result.ok).length,
          pages: pageResults,
          redirects,
          pageErrors,
        },
        null,
        2,
      ),
    );
  });
});
