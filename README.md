# Enterprise Platform

多租户运营管理平台。**当前为 Stage 0（仓库与骨架）**：只搭可运行的基础设施、后端和前端骨架，不包含业务逻辑，也不引入 Spring Cloud。项目规范见 [AGENTS.md](./AGENTS.md)，进度见 [HANDOFF.md](./HANDOFF.md)。

## 当前骨架

- 后端：JDK 21、Spring Boot 4.0.11、Maven 多模块（`common` + 10 个 `module-*` + `admin-api`）。
- 前端：Vue 3.5、TypeScript、Vite、Element Plus、Pinia、Vue Router 4、axios。
- 基础设施：MySQL 8.4 LTS、Redis 7、MinIO 兼容对象存储（Silo）。
- 工具链：Spotless、ESLint、Prettier、Husky、commitlint、GitHub Actions。
- 骨架之外：Spring Security 7、MyBatis-Plus、Flyway、TanStack Query、VueUse、ECharts 等 AGENTS.md 中的技术栈留到后续阶段接入，本阶段没有替换它们。

## 目录结构

```text
.
├── AGENTS.md / HANDOFF.md
├── README.md
├── .env.example                  # 本地基础设施环境变量示例
├── docker-compose.yml            # MySQL 8.4 + Redis 7 + MinIO 兼容存储
├── backend/
│   ├── pom.xml                   # Maven 父 POM（Java 21、Boot 4.0.11、Spotless）
│   ├── common/                   # 共享层（当前仅 package-info）
│   ├── module-iam/ ... module-crm/  # 10 个业务模块占位，各有一个 pom.xml
│   └── admin-api/                # 唯一可启动应用：Actuator + springdoc + 占位 Controller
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

### 本地 MySQL / Redis 配置（Stage 0 收尾）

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
Stage 0 尚未引入 JDBC 驱动/Redis 客户端依赖，数据源与 Redis 配置先就位，供后续阶段直接接入。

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
# 后端格式化门禁 + 测试（3 个测试：health / placeholder / springdoc）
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

## Stage 0 范围

- 只实现骨架：模块目录/POM、启动类、配置、健康检查、springdoc、占位 Controller、前端占位页、基础设施和 CI。
- `/placeholder` 只用于证明 MVC 能返回 200，不是业务接口，也不使用统一 `Result` 响应。
- 不写业务逻辑；不引入 Spring Cloud。
