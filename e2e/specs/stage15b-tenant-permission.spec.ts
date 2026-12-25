import { expect, test } from "@playwright/test";
import { existsSync, mkdirSync, writeFileSync } from "node:fs";
import { join, resolve } from "node:path";
import { Api, RID, closeRedis, loginUi } from "../support/api";

const EVIDENCE_DIR = resolve(
  process.cwd(),
  "..",
  "docs",
  "evidence",
  "stage15b",
);
const RESTORED_IDS = ["1003", "1026"];
const RETIRED_IDS = ["1116", "1117", "1122"];

function flattenMenus(nodes: any[], out: any[] = []): any[] {
  for (const node of nodes) {
    out.push(node);
    flattenMenus(node.children ?? [], out);
  }
  return out;
}

test.describe("Stage 15-2 · 租户管理 / 权限点管理", () => {
  let api: Api;
  let adminToken = "";
  let allMenus: any[] = [];
  let permissionCount = 0;

  test.beforeAll(async () => {
    mkdirSync(EVIDENCE_DIR, { recursive: true });
    api = await Api.create();
    const admin = await api.login("admin", "Admin@123456");
    adminToken = admin.accessToken;
    const me = await api.ok<any>("GET", "/auth/me", { token: adminToken });
    allMenus = flattenMenus(me.menus);
    permissionCount = me.permissions.length;
  });

  test.afterAll(async () => {
    await api.dispose();
    await closeRedis();
  });

  test("admin /auth/me：V16 恢复 1003/1026，C=39，1116/1117/1122 仍隐藏，权限仍 178", async () => {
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

    expect(cMenus).toHaveLength(39);
    for (const id of RESTORED_IDS) expect(ids.has(id)).toBe(true);
    for (const id of RETIRED_IDS) expect(ids.has(id)).toBe(false);
    expect(missing).toEqual([]);
    expect(permissionCount).toBe(178);

    writeFileSync(
      join(EVIDENCE_DIR, "auth-me-after-v16-summary.json"),
      JSON.stringify(
        {
          stage: "15-2",
          generatedAt: new Date().toISOString(),
          adminPermissions: permissionCount,
          menuNodes: allMenus.length,
          menuCounts: {
            M: allMenus.filter((menu) => menu.menuType === "M").length,
            C: cMenus.length,
            F: allMenus.filter((menu) => menu.menuType === "F").length,
          },
          restoredIds: RESTORED_IDS,
          retiredIdsAbsent: RETIRED_IDS,
          cPaths: cMenus.map(
            (menu) => `/${String(menu.routePath).replace(/^\/+/, "")}`,
          ),
        },
        null,
        2,
      ),
    );
  });

  test("39 个页面全部可进入（含租户/权限点新页），3 条 extend 旧书签仍自动跳转", async ({
    page,
  }) => {
    const pageErrors: string[] = [];
    page.on("pageerror", (error) => pageErrors.push(error.message));
    await loginUi(page, "admin", "Admin@123456");

    // Submenu children are lazily rendered; expand 系统管理 first.
    await page
      .locator(".app-sidebar")
      .getByText("系统管理", { exact: true })
      .click();
    await expect(page.locator(".app-sidebar")).toContainText("租户管理");
    await expect(page.locator(".app-sidebar")).toContainText("权限点管理");
    const sidebarText = await page.locator(".app-sidebar").innerText();
    expect(sidebarText).not.toContain("平台扩展");
    await page.screenshot({
      path: join(EVIDENCE_DIR, "after-login-sidebar.png"),
    });

    await page.goto("/system/tenant", { waitUntil: "domcontentloaded" });
    await page
      .locator("[data-testid=tenant-page]")
      .waitFor({ timeout: 20_000 });
    await expect(page.locator("[data-testid=tenant-table]")).toContainText(
      "默认租户",
      { timeout: 20_000 },
    );
    await expect(
      page
        .locator("[data-testid=tenant-table] tbody")
        .getByText("标准版", { exact: true }),
    ).toBeVisible({ timeout: 20_000 });
    await expect(
      page
        .locator("[data-testid=tenant-table] tbody")
        .getByText("启用", { exact: true }),
    ).toBeVisible({ timeout: 20_000 });
    await page.waitForTimeout(200);
    await page.screenshot({ path: join(EVIDENCE_DIR, "tenant-page.png") });

    await page.goto("/system/permission", { waitUntil: "domcontentloaded" });
    await page
      .locator("[data-testid=permission-page]")
      .waitFor({ timeout: 20_000 });
    await page
      .locator("[data-testid=permission-group-system]")
      .waitFor({ timeout: 20_000 });
    await page.screenshot({ path: join(EVIDENCE_DIR, "permission-page.png") });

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
          {
            timeout: 10_000,
          },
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
          stage: "15-2",
          generatedAt: new Date().toISOString(),
          realPagesChecked: pageResults.length,
          realPagesPassed: pageResults.filter((result) => result.ok).length,
          restoredPages: ["/system/tenant", "/system/permission"],
          pages: pageResults,
          redirects,
          pageErrors,
        },
        null,
        2,
      ),
    );
  });

  test("真实 API：新建租户可登录；新增权限点可分配角色并触发缓存失效", async () => {
    const suffix = RID.toLowerCase();

    // ---- tenant lifecycle: create -> login -> /auth/me workbench -> purge
    const tenantCode = `s15b${suffix}`;
    const tenantPassword = "Stage15B@12345";
    let tenantId: string | undefined;
    try {
      const created = await api.ok<any>("POST", "/system/tenants", {
        token: adminToken,
        data: {
          tenantCode,
          tenantName: `E2E Stage15B 租户 ${RID}`,
          contactName: "E2E",
          contactPhone: "13800000000",
          contactEmail: `${tenantCode}@example.com`,
          status: 1,
          expireAt: "2099-12-31 23:59:59",
          maxUserCount: 10,
          packageCode: "STANDARD",
          remark: "Stage 15-2 E2E",
          adminUsername: "admin",
          adminPassword: tenantPassword,
          adminNickname: "E2E 租户管理员",
        },
      });
      tenantId = created.id;
      expect(created.tenantCode).toBe(tenantCode);
      expect(created.status).toBe(1);
      expect(String(created.userCount)).toBe("1");

      const listed = await api.ok<any>(
        "GET",
        `/system/tenants?keyword=${encodeURIComponent(tenantCode)}`,
        { token: adminToken },
      );
      expect(listed.total).toBe(1);
      expect(listed.list[0].id).toBe(tenantId);

      const tenantSession = await api.login(
        "admin",
        tenantPassword,
        tenantCode,
      );
      const tenantMe = await api.ok<any>("GET", "/auth/me", {
        token: tenantSession.accessToken,
      });
      expect(tenantMe.roles).toContain("TENANT_ADMIN");
      expect(tenantMe.permissions).toContain("dashboard:overview:view");
      expect(
        flattenMenus(tenantMe.menus).some((menu) => menu.menuName === "工作台"),
      ).toBe(true);
    } finally {
      if (tenantId) {
        await api.call("POST", `/system/tenants/${tenantId}/purge`, {
          token: adminToken,
          data: { reason: `Stage15B E2E cleanup ${RID}` },
        });
      }
    }

    // ---- permission CRUD -> assign to a new role -> user receives it -> disable/delete
    const permissionCode = `s15b${suffix}:demo:view`;
    const roleCode = `S15B_ROLE_${RID}`;
    const username = `s15b_${suffix}_user`;
    const userPassword = "Stage15B@12345";
    let permissionId: string | undefined;
    let roleId: string | undefined;
    let userId: string | undefined;
    try {
      const permission = await api.ok<any>("POST", "/system/permissions", {
        token: adminToken,
        data: {
          permissionCode,
          permissionName: `E2E 权限点 ${RID}`,
          description: "Stage 15-2 E2E",
          status: 1,
        },
      });
      permissionId = permission.id;
      expect(permission.module).toBe(`s15b${suffix}`);

      const role = await api.ok<any>("POST", "/system/roles", {
        token: adminToken,
        data: { roleCode, roleName: `E2E 权限角色 ${RID}`, dataScope: "1" },
      });
      roleId = role.id;
      await api.ok("PUT", `/system/roles/${roleId}/permissions`, {
        token: adminToken,
        data: { permissionIds: [permissionId] },
      });

      const user = await api.ok<any>("POST", "/system/users", {
        token: adminToken,
        data: {
          username,
          password: userPassword,
          nickname: `E2E 权限用户 ${RID}`,
          roleIds: [roleId],
        },
      });
      userId = user.id;

      const userSession = await api.login(username, userPassword);
      const me = await api.ok<any>("GET", "/auth/me", {
        token: userSession.accessToken,
      });
      expect(me.permissions).toContain(permissionCode);

      // Status change must evict the cached permission list for that user immediately.
      await api.ok("PUT", `/system/permissions/${permissionId}`, {
        token: adminToken,
        data: { status: 0 },
      });
      const afterDisable = await api.ok<any>("GET", "/auth/me", {
        token: userSession.accessToken,
      });
      expect(afterDisable.permissions).not.toContain(permissionCode);

      await api.ok("PUT", `/system/permissions/${permissionId}`, {
        token: adminToken,
        data: { status: 1 },
      });
      const afterEnable = await api.ok<any>("GET", "/auth/me", {
        token: userSession.accessToken,
      });
      expect(afterEnable.permissions).toContain(permissionCode);

      await api.ok("DELETE", `/system/permissions/${permissionId}`, {
        token: adminToken,
      });
      permissionId = undefined;
      const afterDelete = await api.ok<any>("GET", "/auth/me", {
        token: userSession.accessToken,
      });
      expect(afterDelete.permissions).not.toContain(permissionCode);
    } finally {
      if (userId)
        await api.call("DELETE", `/system/users/${userId}`, {
          token: adminToken,
        });
      if (roleId)
        await api.call("DELETE", `/system/roles/${roleId}`, {
          token: adminToken,
        });
      if (permissionId) {
        await api.call("DELETE", `/system/permissions/${permissionId}`, {
          token: adminToken,
        });
      }
    }
  });
});
