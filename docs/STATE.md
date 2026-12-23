# 项目状态（STATE）

> 项目进度以 `HANDOFF.md` 为准；本文件只保留当前会话摘要。
> 最后更新：2026-12-23（Asia/Shanghai）

## 当前目标

Stage 0 已完成并通过本地验证；等待 Stage 1 任务单。

## 已完成

- Stage 0-B：`backend/` 12 模块 Maven 骨架 + `admin-api`（Boot 4.0.11 / Java 21）、
  `frontend/` Vue 3 + TS 骨架、`docker-compose.yml`、两个 GitHub workflow、ESLint/Prettier/
  Husky/commitlint、README 与 `.env.example`。
- 后端 3 个测试通过；前端 lint/format/build 通过；健康检查、springdoc、Vite 代理、无头
  Chrome 页面状态渲染均已实测；compose 通过 schema 静态校验。

## 未完成 / 已知问题

- 本机无 `docker`：未实机启动 MySQL/Redis/MinIO，也未验证三容器 healthy。
- Stage 1–13 尚未开始，阶段主题待任务单确认。
- 旧技术栈草稿保留在 `stash@{0}`，未并入当前代码。

## 下一步

1. 等待 Stage 1 任务单；按 AGENTS.md 先复述并给计划，确认后再改代码。
2. Stage 1 开始前确认工作区干净，从 `main` 创建 `stage-1`。

## 踩过的坑

- 本机默认 `java` 为 8，需设置 `JAVA_HOME` 到 JDK 21+（本机 JDK 25 可用）。
- Spring Boot 4：`@AutoConfigureMockMvc` 在新包
  `org.springframework.boot.webmvc.test.autoconfigure`，测试需 `spring-boot-starter-webmvc-test`；
  Web 用 `spring-boot-starter-webmvc`。
- Spring Boot 4 默认开启 liveness/readiness 健康组使响应带 `groups`；已设置
  `management.endpoint.health.probes.enabled: false` 保持 `{"status":"UP"}`。
- MinIO 官方社区镜像不可用，compose 使用 `pgsty/silo` 兼容分支。
- pnpm 12 为 axios 自动写入了 `minimumReleaseAgeExclude`，保留该 workspace 配置以保证安装一致。
