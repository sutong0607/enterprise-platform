# HANDOFF · Enterprise Platform

> 项目一句话：Enterprise Platform 是一个多租户运营管理平台，用模块化单体承载 IAM、租户、组织、权限、审计、文件、消息、工作流、表单与 CRM 等企业运营能力。
>
> 最后更新：2026-12-23（Asia/Shanghai）
> 当前阶段：Stage 0 · 仓库与骨架 ✅（阶段 0-B 已完成，并完成本机 MySQL / Redis 收尾）

## 14 阶段进度表

> 状态图例：⬜ 未开始 / 🟨 进行中 / ✅ 已完成。Stage 1–13 的正式名称尚未下发，暂记为「待阶段任务单确认」，不臆造范围。

| 阶段 | 主题 | 进度 |
| --- | --- | --- |
| Stage 0 | 仓库与骨架 | ✅ |
| Stage 1 | 待阶段任务单确认 | ⬜ |
| Stage 2 | 待阶段任务单确认 | ⬜ |
| Stage 3 | 待阶段任务单确认 | ⬜ |
| Stage 4 | 待阶段任务单确认 | ⬜ |
| Stage 5 | 待阶段任务单确认 | ⬜ |
| Stage 6 | 待阶段任务单确认 | ⬜ |
| Stage 7 | 待阶段任务单确认 | ⬜ |
| Stage 8 | 待阶段任务单确认 | ⬜ |
| Stage 9 | 待阶段任务单确认 | ⬜ |
| Stage 10 | 待阶段任务单确认 | ⬜ |
| Stage 11 | 待阶段任务单确认 | ⬜ |
| Stage 12 | 待阶段任务单确认 | ⬜ |
| Stage 13 | 待阶段任务单确认 | ⬜ |

## 技术栈（唯一口径见 AGENTS.md）

- 前端：Vue 3.5 + TS + Vite + Pinia + Vue Router 4 + Element Plus + TanStack Query(Vue) + VueUse + axios + ECharts
- 后端：JDK 21 + Spring Boot 4.0.x + Spring Security 7 + MyBatis-Plus + MySQL 8.4 LTS + Redis 7 + Flyway + springdoc-openapi + MapStruct + Lombok
- 部署：Docker Compose → 可选 K8s；CI 用 GitHub Actions

到 Stage 0 为止，已接入的只有骨架必需项：后端 Web MVC、Actuator、springdoc；前端 Vue、Pinia、Vue Router 4、Element Plus、axios。Security 7、MyBatis-Plus、Flyway 等后续阶段接入，技术栈不替换。

## 下一步

1. Stage 1 的任务单尚未下发；收到后按 AGENTS.md 的方式先复述理解 + 给 ≤10 步计划，等确认后再写代码。
2. 阶段开始前确认 `git status` 干净，从 `main` 新建 `stage-1` 分支。
3. 完成 Stage 1 验收 PASS 后，按 Git 规则提交、合并 `main`、打 tag，并更新本表。

## Stage 0-B 交付记录

- **后端** `backend/`：Maven 父 POM（Spring Boot 4.0.11 / Java 21、Spotless）+ 12 模块
  （`common`、`module-iam` … `module-crm`、`admin-api`）；`admin-api` 启动类、dev/prod 配置、
  Actuator health、springdoc、占位 Controller `GET /placeholder`、3 个 MockMvc 测试。
- **前端** `frontend/`：`pnpm create vite` 的 Vue 3 + TS 工程，接入 Element Plus、Pinia 4、
  Vue Router 4.6.5、axios；`src/api/health.ts` + Pinia store + 占位页调用
  `/api/actuator/health`；Vite `/api` 代理到 `http://localhost:8080` 并去掉 `/api` 前缀。
- **工具链**：ESLint（flat config）、Prettier、根目录 pnpm workspace、Husky pre-commit / commit-msg、
  commitlint（Conventional Commits）、lint-staged。
- **基础设施** `docker-compose.yml`：`mysql:8.4`、`redis:7`、MinIO 兼容服务 `minio`
  （`pgsty/silo:RELEASE.2026-12-16T00-00-00Z`）、一次性 `minio-init`；账号、命名卷、
  healthcheck、端口映射齐全。MinIO 官方社区镜像已停止公开发布，因此使用兼容分支，详见 README。
- **CI**：`.github/workflows/backend.yml`（Spotless + `mvn test`）与
  `.github/workflows/frontend.yml`（ESLint + Prettier 检查 + build）两个独立 workflow。
- **文档**：`README.md`、`.env.example`、`frontend/.env.example`、本文件、`docs/STATE.md`。

## 本地验证证据（2026-12-23）

- `mvn -f backend/pom.xml spotless:check test`：3 tests，0 failures，BUILD SUCCESS。
- `pnpm lint`、`pnpm format:check`、`pnpm build`：全部通过；类型检查通过。
- 后端运行（dev）：`curl http://localhost:8080/actuator/health` → HTTP 200，
  响应体精确为 `{"status":"UP"}`；`/placeholder` → 200；`/swagger-ui.html` 跟随重定向后 200。
- 前端运行：`curl http://localhost:5173/api/actuator/health` → 200 `{"status":"UP"}`；
  无头 Chrome 实际渲染页面后出现「后端健康状态：UP」。
- Compose：YAML 解析通过，并通过 compose-spec JSON Schema 静态校验。

### 本机 MySQL / Redis 收尾

- 本机 Homebrew MySQL 26.7.0 已用 root 连接成功；创建 `enterprise_platform`
  （`utf8mb4` / `utf8mb4_0900_ai_ci`）、`'app'@'localhost'` 并授予该库全部权限。
- 非交互检查：`MYSQL_PWD=app123456 mysql -uapp -papp123456 enterprise_platform -e "SELECT 1"`
  返回 1，退出码 0；通过 `127.0.0.1` TCP 连接也验证成功。
- Docker Desktop 可用；Compose 的 `redis` 与 `minio` 为 healthy。通过
  `docker compose exec redis sh -c 'REDISCLI_AUTH="$REDIS_PASSWORD" redis-cli ping'`
  返回 `PONG`。
- `.env` 已写入本机开发连接变量（`DB_HOST`、`DB_PORT`、`DB_NAME`、`DB_USER`、`DB_PASSWORD`、
  `REDIS_HOST`、`REDIS_PORT`）；`application-dev.yml` 的 JDBC URL/账号、Redis 配置引用这些变量。
  收尾只改配置与文档，没有改 Java/业务代码。

## 已知限制 / 待确认

- 本次验收按修订口径使用**本机 Homebrew MySQL**（26.7.0）与**已启动的 Compose Redis**；
  因本机 MySQL 占用 3306，Compose 的 `mysql` 容器未启动（Created），
  `docker ps` 不会同时出现三个 healthy 容器。若要使用 Compose MySQL，需先停掉本机 MySQL，
  并让 `DB_*` 与 `MYSQL_*` 一致。
- Stage 0 尚未引入 JDBC 驱动/Redis 客户端依赖；`application-dev.yml` 的变量引用已就位，
  实际数据访问留待后续阶段。
- MinIO 官方镜像不可用，compose 使用 MinIO 兼容的 Silo 分支。
- 上一轮与新版 AGENTS 技术栈不符的旧草稿仍在 `git stash`（`stash@{0}`），未纳入本阶段。
- 生产 profile 默认关闭 springdoc；staging/prod 需按需用环境变量开启。
