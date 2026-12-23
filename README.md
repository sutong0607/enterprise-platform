# Enterprise Platform

多租户运营管理平台。**Stage 0（仓库与骨架）、Stage 1（数据库与 Flyway）与 Stage 2（公共基础设施）已完成**：当前有可运行的基础设施、前后端骨架、V1–V4 数据库迁移与统一的基础设施层，不包含业务逻辑，也不引入 Spring Cloud。项目规范见 [AGENTS.md](./AGENTS.md)，阶段计划见 [docs/STAGES.md](./docs/STAGES.md)，进度见 [HANDOFF.md](./HANDOFF.md)。

## 当前骨架

- 后端：JDK 21、Spring Boot 4.0.11、Maven 多模块（`common` + 10 个 `module-*` + `admin-api`）；数据库层已接入 MyBatis-Plus 3.5.17、Flyway 11.14.1、mysql-connector-j。
- 公共基础设施（`common`）：`Result`/`PageResult`/`ErrorCode`/`BusinessException`/全局异常处理、`TenantContext` + 当前用户占位、MyBatis-Plus 租户拦截与自动填充、`@AuditLog` 异步审计、TraceId、Jackson 3 配置。
- 前端：Vue 3.5、TypeScript、Vite、Element Plus、Pinia、Vue Router 4、axios。
- 基础设施：MySQL 8.4 LTS、Redis 7、MinIO 兼容对象存储（Silo）。
- 工具链：Spotless、ESLint、Prettier、Husky、commitlint、GitHub Actions。
- 后续接入：Spring Security 7、TanStack Query、VueUse、ECharts 等 AGENTS.md 中的技术栈留到对应阶段，不替换它们。

## 目录结构

```text
.
├── AGENTS.md / HANDOFF.md
├── README.md
├── .env.example                  # 本地基础设施环境变量示例
├── docker-compose.yml            # MySQL 8.4 + Redis 7 + MinIO 兼容存储
├── backend/
│   ├── pom.xml                   # Maven 父 POM（Java 21、Boot 4.0.11、Spotless）
│   ├── common/                   # Result/异常/TenantContext/审计/Trace/Jackson/MyBatis-Plus 处理器
│   ├── module-iam/ ... module-crm/  # 10 个业务模块占位，各有一个 pom.xml
│   └── admin-api/                # 唯一可启动应用：Actuator + springdoc + 占位 Controller
│       ├── src/main/java/.../config/  # MyBatis-Plus(租户→分页→乐观锁)、springdoc 分组、审计配置
│       ├── src/main/java/.../test/    # Dev 可开关的 Stage 2 自测入口
│       └── src/main/resources/db/migration/  # V1 平台表、V2 工作流、V3 CRM、V4 种子
├── frontend/
│   ├── src/api/                  # axios 健康检查客户端
│   ├── src/stores/               # Pinia health store
│   ├── src/router/               # Vue Router 4
│   ├── src/views/HomeView.vue    # 占位页：调用 /api/actuator/health
│   └── src/{components,layouts,directives,hooks,utils,types}/  # 预留目录
├── .github/workflows/
│   ├── backend.yml               # 后端 lint + test
│   └── frontend.yml              # 前端 lint + build
├── .husky/                       # pre-commit / commit-msg hooks
└── docs/STATE.md
```

## 前置条件

- JDK 21 或更高版本（`mvn -version` 显示的 Java 版本必须 ≥ 21）。
- Maven 3.9+。
- Node.js ≥ 22.12，pnpm 12.25.1（仓库已在 `package.json` 固定 `packageManager`）。
- Docker Engine + Docker Compose v2（用于基础设施）。

macOS 上如果默认 `java` 不是 21+，先执行：

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 21)
```

## 启动命令

### 1. 启动基础设施（MySQL / Redis / MinIO）

```bash
cp .env.example .env
docker compose up -d
docker compose ps
```

- 三个长期服务为 `mysql`、`redis`、`minio`；等它们变为 `healthy` 后再做依赖数据库的后续阶段开发。
- `minio-init` 是一次性任务：等待 `minio` healthy 后创建默认桶 `enterprise-files`，执行完会退出 0。
  `docker compose logs minio-init` 可查看结果。
- 端口、账号、库名和桶名见 [.env.example](./.env.example) 及 [docker-compose.yml](./docker-compose.yml)。请在本地 `.env` 中修改默认开发口令。
- 停止：`docker compose down`；清空数据卷：`docker compose down -v`（会删除 MySQL、Redis、MinIO 的本地数据）。

> **若本机没有 Docker 命令**：先安装并启动 Docker Desktop，再执行上面的 `docker compose up -d`。

**关于 MinIO 镜像**：MinIO 官方社区镜像已停止公开发布并从 Docker Hub 下架。这里使用社区维护、保持 S3 API 与数据格式兼容的 Silo（`pgsty/silo`，固定 RELEASE 标签）；服务名和环境变量仍为 `minio` / `MINIO_*`。

### 本地 MySQL / Redis 配置

`application-dev.yml` 的 JDBC URL 和账号读取 `.env` 变量：
`DB_HOST`、`DB_PORT`、`DB_NAME`、`DB_USER`、`DB_PASSWORD`；Redis 配置读取
`REDIS_HOST`、`REDIS_PORT`、`REDIS_PASSWORD`。Spring Boot 不会自动加载 `.env`，启动前需导出：

```bash
set -a
source .env
set +a
```

本地 MySQL 的 `enterprise_platform` 库与 `app` 用户已经初始化，非交互检查：

```bash
MYSQL_PWD=app123456 mysql -uapp enterprise_platform -e "SELECT 1"
```

Redis 使用已启动的 Compose 容器，可在容器内执行 `redis-cli`：

```bash
docker compose exec redis sh -c 'REDISCLI_AUTH="$REDIS_PASSWORD" redis-cli ping'
```

说明：`MYSQL_*` 是 Compose 中 `mysql` 服务的初始化变量；Spring Boot 的本地连接使用 `DB_*`。
如改用 Compose 的 MySQL，需要停掉占用 3306 的本机 MySQL，并让 `DB_*` 与 `MYSQL_*` 保持一致。
Stage 1 已接入 JDBC、MyBatis-Plus 与 Flyway；Redis 客户端依赖仍留待后续阶段，`spring.data.redis` 配置已预留。

### 2. 启动后端

```bash
# 将 .env 中的 DB_* / REDIS_* 导出到当前 shell
set -a
source .env
set +a

# 一次性构建并安装全部模块（让 admin-api 能解析 common）
mvn -f backend/pom.xml clean install -DskipTests

# 启动 admin-api；默认 dev profile，监听 http://localhost:8080
mvn -f backend/pom.xml -pl admin-api spring-boot:run
```

启动后可用：

| 地址 | 说明 |
| --- | --- |
| `http://localhost:8080/actuator/health` | 返回 `{"status":"UP"}` |
| `http://localhost:8080/placeholder` | 占位 Controller，HTTP 200 |
| `http://localhost:8080/swagger-ui.html` | Swagger UI |
| `http://localhost:8080/v3/api-docs` | OpenAPI JSON |

默认 profile 为 `dev`。生产用 `SPRING_PROFILES_ACTIVE=prod` 启动；生产默认关闭 springdoc，健康检查不显示细节。端口可用 `SERVER_PORT` 覆盖。

首次启动（或空库启动）时，Flyway 自动执行 `src/main/resources/db/migration/` 下的
`V1__init_platform.sql`、`V2__init_workflow.sql`、`V3__init_crm.sql`、`V4__init_seed.sql`，
并写入默认租户、超管、角色、菜单/权限与字典。不要手工执行 DDL；检查迁移记录：

```bash
MYSQL_PWD=app123456 mysql -uapp enterprise_platform -e \
  "SELECT installed_rank, version, script, success FROM flyway_schema_history ORDER BY installed_rank;"
```

种子超管：`admin` / `Admin@123456`（BCrypt `$2a$10$` 哈希，仅用于本地开发，生产必须更换）。

### 3. 启动前端

```bash
pnpm install
pnpm dev
```

打开 <http://localhost:5173>。占位页通过 Vite 的 `/api` 代理请求
`http://localhost:8080/actuator/health`，页面显示后端健康状态为 `UP`，并可点击「重新检查」。
代理目标可用 `frontend/.env.local` 的 `VITE_API_PROXY_TARGET` 覆盖（默认 `http://localhost:8080`）。

## 验证命令

```bash
# 后端格式化门禁 + 测试（22 个测试；使用 H2 test profile，Flyway 在测试中关闭）
mvn -f backend/pom.xml spotless:check
mvn -f backend/pom.xml test

# 前端 lint、格式检查、类型检查 + 构建
pnpm lint
pnpm format:check
pnpm build
```

CI 由两个独立 workflow 组成：

- [.github/workflows/backend.yml](./.github/workflows/backend.yml)：`mvn spotless:check` + `mvn test`
- [.github/workflows/frontend.yml](./.github/workflows/frontend.yml)：ESLint + Prettier 检查 + `pnpm build`

## Stage 2 自测入口（dev/test）

- 开关：`platform.test.enabled`（`application-dev.yml` 读取 `TEST_ENDPOINTS_ENABLED`，默认 true；设为 false 即关闭）。
  相关 `TestController`、`TestContextFilter` 只在开关为 true 时注册，生产 profile 默认不加载。
- 租户/用户模拟头：`X-Test-Tenant-Id`、`X-Test-User-Id`；不传时使用占位 `CurrentUserProvider`（`admin`，用户 1 / 租户 1）。
- `GET /test/errors/{business|unknown|unauthorized|forbidden}`、`POST /test/validation`、`GET /test/trace`、
  `GET /test/serialization`、`POST|GET|PUT|DELETE /test/crud/configs`（基于真实 `sys_config`，验证 tenant_id、
  created_by、乐观锁、逻辑删除与跨租户隔离；写接口带 `@AuditLog`）。
- 测试 profile 的 H2 schema 只创建 `sys_config` 与 `sys_audit_log`，不执行 MySQL 专用 Flyway 脚本。

## 当前阶段范围

- Stage 0：模块目录/POM、启动类、配置、健康检查、springdoc、占位 Controller、前端占位页、基础设施和 CI。
- Stage 1：V1–V4 迁移（28 张表：平台/工作流/CRM）与种子数据；MyBatis-Plus 3.5.17、Flyway 11.14.1。
- Stage 2：统一 Result/异常与校验、多租户上下文/拦截、自动填充、逻辑删除/乐观锁/分页、异步审计与脱敏、
  TraceId、Jackson（Long→String、时间格式）、springdoc 分组 + Bearer、自测入口与 22 个测试。
- `/placeholder` 只用于证明 MVC 能返回 200，不是业务接口，仍保留初始的 `{"status":"ok"}` 形状。
- 不写业务逻辑；不引入 Spring Cloud。
