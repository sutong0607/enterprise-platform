# 项目状态（STATE）

> 项目进度以 `HANDOFF.md` 为准；本文件只保留当前会话摘要。
> 最后更新：2026-12-23（Asia/Shanghai）

## 当前目标

Stage 0 已完成并通过收尾验收；等待 Stage 1 任务单。

## 已完成

- Stage 0-B：`backend/` 12 模块 Maven 骨架 + `admin-api`（Boot 4.0.11 / Java 21）、
  `frontend/` Vue 3 + TS 骨架、`docker-compose.yml`、两个 GitHub workflow、ESLint/Prettier/
  Husky/commitlint、README 与 `.env.example`。
- 后端 3 个测试通过；前端 lint/format/build 通过；健康检查、springdoc、Vite 代理、无头
  Chrome 页面状态渲染均已实测；compose 通过 schema 静态校验。
- 本机 MySQL 26.7.0：已创建 `enterprise_platform` 库与 `'app'@'localhost'` 账号，
  `mysql -uapp ... -e "SELECT 1"` 通过；Docker Desktop 的 Compose Redis/MinIO 为 healthy，
  容器内 `redis-cli ping` 返回 `PONG`。`.env` 与 `application-dev.yml` 已接入 `DB_*` / `REDIS_*` 变量。

## 未完成 / 已知问题

- 本机 MySQL 占用 3306，Compose 的 `mysql` 容器未启动（Created）；按修订口径使用本机 MySQL。
- Stage 0 尚未引入 JDBC / Redis 客户端依赖；dev 配置引用已就位，实际数据访问留待后续阶段。
- Stage 1–13 尚未开始，阶段主题待任务单确认。
- 旧技术栈草稿保留在 `stash@{0}`，未并入当前代码。

## 下一步

1. 等待 Stage 1 任务单；按 AGENTS.md 先复述并给计划，确认后再改代码。
2. Stage 1 开始前确认工作区干净，从 `main` 创建 `stage-1`。

## 踩过的坑

- 本机默认 `java` 为 8，需设置 `JAVA_HOME` 到 JDK 21+（本机 JDK 25 可用）。
- Spring Boot 不会自动读取 `.env`；启动前执行 `set -a; source .env; set +a`。
- 本机没有独立的 `redis-cli`；Redis 在 Compose 容器中，需通过
  `docker compose exec redis ... redis-cli` 执行（并设置 `REDISCLI_AUTH`）。
- MySQL 非交互验证使用 `MYSQL_PWD` 环境变量，绝不要运行会等待输入的 `mysql -p`。
- Spring Boot 4：`@AutoConfigureMockMvc` 在新包
  `org.springframework.boot.webmvc.test.autoconfigure`，测试需 `spring-boot-starter-webmvc-test`；
  Web 用 `spring-boot-starter-webmvc`。
- Spring Boot 4 默认开启 liveness/readiness 健康组使响应带 `groups`；已设置
  `management.endpoint.health.probes.enabled: false` 保持 `{"status":"UP"}`。
- MinIO 官方社区镜像不可用，compose 使用 `pgsty/silo` 兼容分支。
- pnpm 12 为 axios 自动写入了 `minimumReleaseAgeExclude`，保留该 workspace 配置以保证安装一致。
