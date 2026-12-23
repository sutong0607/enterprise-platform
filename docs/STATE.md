# 项目状态（STATE）

> 阶段进度以 `HANDOFF.md` 与 `docs/STAGES.md` 为准；本文件只保留当前会话摘要。
> 最后更新：2026-12-23（Asia/Shanghai）

## 当前目标

Stage 1 已完成并通过数据库验收；Stage 2（公共基础设施）待开始。

## 已完成

- Stage 1：MyBatis-Plus 3.5.17、Flyway 11.14.1、mysql-connector-j、分页/乐观锁插件；
  dev 的 Flyway + 数据源配置；V1–V4 迁移（28 张业务表 + 种子，125 菜单 / 118 权限 / 33 字典）；
  H2 测试 profile。
- 验收：Flyway 4 个脚本全 success、29 张表与清单一致、审计字段齐全、0 物理外键、最大索引数 6、
  `sys_audit_log` 26 个 RANGE 月度分区 + pmax、权限码全部三段式、空库重放成功（临时库已删除）。
- 超管：`admin` / `Admin@123456`（BCrypt `$2a$10$` 60 字符，仅本地）。
- `mvn spotless:check test`：3 tests，0 failures。启动日志无 ERROR，健康检查 `{"status":"UP"}`。

## 未完成 / 已知问题

- Compose 的 `mysql` 容器因本机 MySQL 26.7.0 占用 3306 未启动；当前验收使用本机 MySQL + Compose Redis。
- Flyway 对 MySQL 26.7 给出版本偏新的 WARN；`TINYINT(1)` 有 display width 弃用 WARN，均不影响迁移 success。
- Redis 客户端依赖尚未接入（配置已引用 `.env`）。
- Stage 2–14 尚未开始。

## 下一步

1. 读 `HANDOFF.md`、`docs/STAGES.md` 的 Stage 2 验收清单，从 `main` 新建 `stage-2`。
2. Stage 2 准备：Result/PageResult/ErrorCode/BusinessException/全局异常、TenantContext 与多租户拦截、
   MetaObjectHandler、逻辑删除、`@AuditLog` AOP、TraceIdFilter、Jackson/springdoc 配置与测试。

## 踩过的坑

- Spring Boot 4 的 Flyway 自动配置在独立 `spring-boot-flyway`，只加 `flyway-core` 不会触发；已加 `spring-boot-starter-flyway`。
- MyBatis-Plus 3.5.18+ 对齐 Boot 4.1；本机 Boot 4.0.11 选择 3.5.17（Boot 4.0.x 线）。
- `@ActiveProfiles("test")` 前需把 `spring.profiles.active` 改为 `spring.profiles.default: dev`，否则测试会叠加 dev 数据源。
- 导入 MyBatis-Plus 后 `@SpringBootTest` 需要 DataSource；测试用 H2 内存库 + 关闭 Flyway，CI 不依赖 MySQL。
- 本机默认 `java` 为 8，需 `export JAVA_HOME=$(/usr/libexec/java_home -v 21)`。
- MySQL 非交互验证使用 `MYSQL_PWD`；Redis 在本机仅在 Compose 容器内，`docker compose exec redis ... redis-cli`。
