# e2e · Stage 13 Playwright 主流程

Playwright 1.65（`@playwright/test`）对**真实环境**跑主流程，不做接口 mock：MySQL 8.4（Flyway V13）+ Redis 7 + MinIO（发票 PDF）+ 后端 8080 + Vite 5173。
设计/门禁说明见 [`docs/stage13-cicd-observability.md`](../docs/stage13-cicd-observability.md) §4；证据见 `docs/evidence/stage13/`。

## 覆盖（`specs/`，7 条）

| 文件 | 内容 |
| --- | --- |
| `auth.spec.ts` | 管理员通过真实登录页（图形验证码）登录并进入计费页；无权限角色被后端 403、管理员 200 |
| `ui-smoke.spec.ts` | 登录后逐页打开 CRM/流程/表单/报表/计费（9 页），0 pageerror / 0 5xx，产出 `test-results/ui-main-pages.png` |
| `workflow-form.spec.ts` | 表单定义发布 → 表单校验拦截 → 发起审批 → 待办审批 → 表单实例落库 → businessKey 幂等 |
| `crm-report.spec.ts` | 创建客户 → 参数化数据集 test-run → 非法 SQL 400 → 看板创建/预览/发布/available/view |
| `tenant-isolation.spec.ts` | MySQL fixture 第二租户：跨租户 404、列表不可见、tenantCode 登录、无角色 403、未知租户 400 |
| `billing.spec.ts` | 套餐 → 订阅 → 用量幂等 → 账单 12.5000 → 发票签发+签名下载 PDF → 支付单幂等 → HMAC 回调 PAID → 重放 duplicate → 伪造签名 403 → 全额退款 |

## 前置：真实栈（测试不负责启动）

```bash
# 1) 基础设施（MySQL 8.4 / Redis 7 / MinIO；本地 docker compose 或本机服务）
docker compose up -d mysql redis minio minio-init

# 2) 后端（dev profile，.env 读取 DB_*/REDIS_*/MINIO_*）
cd backend && set -a && . ../.env && set +a && java -jar admin-api/target/admin-api-0.1.0-SNAPSHOT.jar

# 3) 前端 Vite dev server（/api 代理需运行在 dev server；preview 不带 proxy）
pnpm --filter @enterprise-platform/frontend dev --host 127.0.0.1

# 4) (仅首次) 浏览器
pnpm --filter @enterprise-platform/e2e exec playwright install chromium
```

## 运行

```bash
# 从仓库根目录；导出环境变量（捕获 .env 的 DB_*/REDIS_PASSWORD 等）
set -a && . ./.env && set +a
export E2E_RID=E13X1 \
  E2E_WEB_URL=http://127.0.0.1:5173 E2E_API_URL=http://127.0.0.1:8080 \
  E2E_MYSQL_HOST=127.0.0.1 E2E_MYSQL_PORT=${MYSQL_PORT:-3306} \
  E2E_MYSQL_USER="$DB_USER" E2E_MYSQL_PASSWORD="$DB_PASSWORD" E2E_MYSQL_DATABASE="$DB_NAME" \
  E2E_REDIS_HOST=127.0.0.1 E2E_REDIS_PORT=${REDIS_PORT:-6379} E2E_REDIS_PASSWORD="$REDIS_PASSWORD"
pnpm e2e
```

- 环境变量：`E2E_WEB_URL`、`E2E_API_URL`、`E2E_REDIS_HOST/PORT/PASSWORD`（读验证码 key `auth:captcha:<uuid>`）、`E2E_MYSQL_HOST/PORT/USER/PASSWORD/DATABASE`（多租户 fixture，未配置则该条跳过）、`E2E_BILLING_CALLBACK_SECRET`（必须与后端 `BILLING_CALLBACK_SECRET` 相同）、`E2E_RID`（本轮唯一标签；默认时间戳）。
- 后端若使用非默认回调密钥：在启动 backend 与 E2E 时都设置同一个 `BILLING_CALLBACK_SECRET`。
- 报告：`test-results/results.json`（json reporter）、`playwright-report/`（html）、失败时 `test-results/artifacts/**`（trace/screenshot）；截图 `test-results/ui-main-pages.png`。
- `billing.spec.ts` 会先取消本租户遗留 ACTIVE/PENDING 订阅（同租户仅允许一个有效订阅），所以可在长期环境重复运行；每轮用唯一 `E2E_RID` 打标签。

## 说明

- 验证码从 Redis 读取（模拟人工输入）：仅用于测试环境；CI E2E job 的 Redis 为 service container。
- `tenant-isolation.spec.ts` 需要 MySQL fixture（`sys_tenant`/`sys_user` 插入第二租户，`afterAll` 清理）；未配置 `E2E_MYSQL_HOST` 时 `test.skip`。
- 独立 E2E 套件，不纳入 `pnpm --filter frontend test` 单测；CI 为可选 `workflow_dispatch` job（`run_e2e=true`）。
- 本套件对数据的写入是测试数据（`E13*` / `S13*` 标签）；不要对生产库运行。
