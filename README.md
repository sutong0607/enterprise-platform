# Enterprise Platform

多租户运营管理平台。**Stage 0（仓库与骨架）… Stage 11（报表与数据看板）与 Stage 12（12-1 搜索 / 开放平台 / 知识库，12-2 计费）、Stage 13（工程化与上线：测试/CI/CD/可观测/部署）与 Stage 14（性能与安全加固）已完成**：当前有可运行的后端认证/RBAC/字典/参数/日志/文件/消息/审批流/表单/CRM/报表与看板/统一搜索/开放平台/知识库/轻量调度 API 与 WebSocket 通知、带登录/动态路由/按钮权限/管理页面的 Vue 3 后台（含 X6 流程设计器、简化表单设计器/动态渲染器、CRM 页面/看板、数据集 SQL 编辑器、ECharts 拖拽看板设计器与订阅页、⌘K 全局搜索、开放平台应用/Webhook 管理、Markdown 知识库、计费中心）、V1–V13 数据库迁移与统一的基础设施层；后续阶段见 STAGES，不引入 Spring Cloud。项目规范见 [AGENTS.md](./AGENTS.md)，阶段计划见 [docs/STAGES.md](./docs/STAGES.md)，进度见 [HANDOFF.md](./HANDOFF.md)。

## 当前骨架

- 后端：JDK 21、Spring Boot 4.0.11、Maven 多模块（`common` + 14 个 `module-*` + `admin-api`）；数据库层已接入 MyBatis-Plus 3.5.17、Flyway 11.14.1、mysql-connector-j。
- 公共基础设施（`common`）：`Result`/`PageResult`/`ErrorCode`/`BusinessException`/全局异常处理、`TenantContext` + `CurrentUserProvider`、MyBatis-Plus 租户拦截与自动填充、`@AuditLog` 异步审计、TraceId、Jackson 3 配置。
- 认证授权（`module-iam`）：Spring Security 7 无状态过滤链、JWT Access 30min + Redis Refresh 7d 轮换、图形验证码、失败锁定、登出黑名单、登录日志、权限缓存、`/auth/*` 接口；当前用户由 `SecurityContext` 提供。
- RBAC / 组织 / 菜单 / 数据权限（`module-iam`）：租户感知登录（可选 `tenantCode`）、部门物化 path 树、用户/角色/菜单/权限管理接口、`@DataScope`（ALL/DEPT/DEPT_AND_CHILDREN/SELF/CUSTOM）、动态菜单双过滤、角色分配与权限缓存失效；权限矩阵见 [docs/permission-matrix.md](./docs/permission-matrix.md)。
- 前端：Vue 3.5、TypeScript、Vite、Element Plus、Pinia、Vue Router 4、axios；Stage 11 起接入 ECharts 6.1.0（按需 chunk）用于报表图表；Stage 12-1 起含 ⌘K 全局搜索、开放平台应用/Webhook 管理、Markdown 知识库页面（无新依赖）；Stage 5 起含动态路由/权限指令/布局/暗黑主题/轻量 i18n 与 Vitest 单测；Stage 6 起含后台管理页面与通用组件（ProTable/SearchForm/EditDialog/DictSelect 等）；Stage 7 起含真实分片上传组件、消息铃铛与通知设置；Stage 8 起含审批流待办/实例/流程定义与 AntV X6 设计器；Stage 9 起含表单定义/实例页、`FormRenderer` 动态渲染器与简化 `FormDesigner`（拖拽/属性/校验/联动/布局/JSON 预览）。
- 前端权限接入（Stage 5）：Pinia auth store（Access 仅内存、Refresh 仅 sessionStorage）、axios 请求层（Result 解包、401 单飞 Refresh + 重试一次）、`/auth/me` 菜单树→动态路由、`v-auth`/`<Auth>`、多标签 keep-alive 布局、暗黑模式与主题色、i18n 骨架；见 [docs/stage5-acceptance.md](./docs/stage5-acceptance.md)。
- 后台管理（Stage 6）：V6 权限/字典种子；`iam.admin.*` 字典类型/字典数据、参数配置、审计日志/登录日志查询接口（全部 `@PreAuthorize` + tenant）；`/system/users` 列表接入 `@DataScope`；8 个页面（用户/部门/角色/菜单/字典/参数/审计/登录日志）与通用组件；见 [docs/stage6-acceptance.md](./docs/stage6-acceptance.md)。
- 审计 / 文件 / 消息（Stage 7）：同步流式 XLSX 审计/登录日志导出（脱敏复用）；`module-file` 的 MinIO 预签名直传/分片续传/秒传/缩略图/短时签名下载/回收站；`module-message` 的站内信/模板/订阅偏好/Notifier Mock/WebSocket（JWT 握手 + Redis Pub/Sub）/轻量调度（手动触发/失败重试/日志）；前端 FileUpload、NotificationBell、通知设置与 4 个 ops 页；见 [docs/stage7-acceptance.md](./docs/stage7-acceptance.md)。
- 审批流引擎（Stage 8，`module-workflow`）：流程定义 JSON + 版本（DRAFT 可改/publish 后不可变/同 key 单 ACTIVE）；执行引擎（会签 ALL/或签 ANY、条件网关安全 DSL、驳回到发起人/上一节点、转交、后加签、发起人撤回、超时 REMIND/AUTO_APPROVE、businessKey 幂等、实例行锁+条件更新并发）；审批人规则 USER/ROLE/DEPT_LEADER/STARTER_MANAGER/FORM_FIELD；14 类领域事件；前端待办/已办、实例、详情时间线与 AntV X6 简化设计器；见 [docs/stage8-acceptance.md](./docs/stage8-acceptance.md) 与 [docs/stage8-workflow.md](./docs/stage8-workflow.md)。
- 表单引擎（Stage 9，`module-form`）：V9 表 `form_instance`/`form_instance_field` + `wf_form_def.active_key`/`wf_instance.form_*`；13 种字段类型、规则/跨字段校验/联动/布局；定义版本化（DRAFT 可改、发布不可变、同 key 单 ACTIVE）；实例 + 可索引字段三列冗余与筛选；与审批流绑定（发起按记录版本校验、`$form.*` 条件、`FORM_FIELD` 审批人、旧实例按旧版本渲染、待办按 `settings.taskEditable` 编辑表单）；前端 FormRenderer（只读/编辑、前后端同文案、字典/上传/子表/签名 URL）+ 简化 FormDesigner（拖拽、属性、校验/联动、JSON 预览、保存/发布）；见 [docs/stage9-acceptance.md](./docs/stage9-acceptance.md) 与 [docs/stage9-form-engine.md](./docs/stage9-form-engine.md)。
- CRM 业务模块（Stage 10，`module-crm`）：V10 表 `crm_customer_transfer` / `crm_opportunity_stage_log` / `crm_opportunity_approval` / `crm_async_job` / `crm_import_error` 与 `crm_opportunity` 增列（dept_id、折扣/合同/审批字段）；客户/联系人/商机/跟进 CRUD（`@DataScope`、审计）；分配/转移历史 + 批量；跟进时间线；商机 6 阶段看板与拖拽流转/阶段日志；高级筛选/排序；异步导入导出（模板、逐行校验、进度、错误明细、xlsx 下载）；与审批流联动（formKey+businessKey、`$form.*` 条件、FORM_FIELD、审批结果回写）；前端客户/联系人/商机/跟进/看板/任务中心页面；见 [docs/stage10-acceptance.md](./docs/stage10-acceptance.md) 与 [docs/stage10-crm.md](./docs/stage10-crm.md)。
- 报表与数据看板（Stage 11，`module-report`）：V11 表 `report_dataset` / `report_access_rule` / `report_dashboard` / `report_widget` / `report_subscription` / `report_snapshot`；数据集只读 SELECT 护栏（JSqlParser 5.2 AST + 表白名单/敏感表 + `tenant_id` 谓词按表注入 + `:name` 参数绑定 + statement timeout 1–60s + 行上限 1–5000 + 可配置 Redis 结果缓存）；按角色行/列权限（ALL/SELF/DEPT 子树/CUSTOM + 隐藏列，独立于 `@DataScope`）；`REPORT_DB_*` 可选只读报表数据源（独立 Hikari 池 + MySQL `SET SESSION TRANSACTION READ ONLY`，未配置回退主库，结果/日志 `dataSource` 标明）；ECharts 看板（METRIC/LINE/BAR/PIE/TABLE，12 列栅格拖拽设计器、属性面板、预览/保存/发布/分享 token/角色可见性/自动刷新）；定时订阅（每条订阅一个 `sys_job` + `report.subscription` handler，真实 JobScheduler 触发 → 快照 → Stage 7 通知中心 SITE/EMAIL）；Excel（SXSSF）/PDF（Java2D 表格图像 → PDF 1.4）导出；前端 `views/report/*`（数据集管理/看板设计器/看板浏览/订阅）；见 [docs/stage11-acceptance.md](./docs/stage11-acceptance.md) 与 [docs/stage11-report.md](./docs/stage11-report.md)。
- 统一搜索 / 开放平台 / 知识库（Stage 12-1，`module-search` / `module-open` / `module-kb`）：V12 9 表（`search_document` + MySQL **FULLTEXT ngram**、`open_app`/`open_oauth_code`/`open_oauth_token`/`open_webhook`/`open_webhook_delivery`、`kb_space`/`kb_doc`/`kb_doc_version`）；`SearchEngine` 抽象 + MySQL FULLTEXT 引擎（短词 LIKE 回退）+ 可选 ES 镜像/故障回退；CRM/知识库写 after-commit 索引、`SearchIndexContributor`（crm / knowledge-base）+ `POST /search/rebuild`；全局搜索按资源权限码 + CRM 数据范围 + KB 空间/文档可见性过滤（不扩 `@DataScope`）；AppKey/AppSecret AES-256-GCM 一次性展示/轮换；`/open/api/**` HMAC-SHA256 + timestamp + nonce 防重放 + Redis 限流；简化 OAuth2 授权码（code/token 摘要存储、单次兑换）；Webhook 事件 after-commit 投递 + 签名 + PENDING 退避重试/人工重试/日志；公开 `/open/docs` HTML + OpenAPI JSON；知识库空间 PUBLIC/ROLES/PRIVATE、Markdown 文档树、草稿/发布/只追加版本/回滚；前端 `GlobalSearch`、`views/open/{app,webhook}`、`views/kb`；见 [docs/stage12a-acceptance.md](./docs/stage12a-acceptance.md) 与 [docs/stage12a-search-open-kb.md](./docs/stage12a-search-open-kb.md)。
- 计费（Stage 12-2，`module-billing`）：V13 11 表（`billing_plan`/`billing_plan_quota`/`billing_subscription`/`billing_subscription_quota`/`billing_usage`/`billing_bill`/`billing_bill_item`/`billing_invoice`/`billing_payment`/`billing_payment_callback_log`/`billing_event`）；套餐 CRUD（配额项/价格/周期/币种/超配额策略，`plan_version` 快照）；订阅状态机 PENDING→ACTIVE→CANCELLED/EXPIRED（开通/激活/续费/变更/取消/到期 tick，租户唯一 `active_flag`）；用量上报 dedupeKey 幂等 + 周期汇总 + REJECT/OVERAGE 配额；账单（基础费 + 超额×单价，DECIMAL(18,4)/BigDecimal HALF_UP 4 位，账期唯一，`JobScheduler` 周期任务）；发票 APPLIED→ISSUED/REJECTED/CANCELLED（Mock PDF 入 FileStorage + `FileUrlSigner` 短时效签名 URL）；支付（idempotencyKey 唯一创建；公开回调 HMAC-SHA256 + timestamp ±300s + nonce Redis 防重放 + `paymentNo:callbackId` 唯一幂等 + 原始回调日志 + duplicate_count → 回写账单/订阅 + `billing_event` 流水 + `@AuditLog`；退款）；跨租户 404；`@DataScope` 未扩散；前端 `views/billing/{plan,subscription,bill,payment}`；见 [docs/stage12b-acceptance.md](./docs/stage12b-acceptance.md) 与 [docs/stage12b-billing.md](./docs/stage12b-billing.md)。
- 基础设施：MySQL 8.4 LTS、Redis 7、MinIO 兼容对象存储（Silo）。
- 工具链：Spotless、ESLint、Prettier、Husky、commitlint、GitHub Actions。
- 后续接入：TanStack Query、VueUse、MapStruct、Lombok 等 AGENTS.md 中的技术栈留到对应阶段，不替换它们（ECharts 已在 Stage 11 按需接入）。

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
│   ├── module-iam/               # 认证授权 + RBAC/组织/菜单/数据范围 + 字典/参数/日志（rbac.*、datascope.*、admin.*）
│   ├── module-file/, module-message/  # Stage 7 已实现文件中心/消息中心
│   ├── module-workflow/              # Stage 8 审批流引擎（定义/执行/事件/超时 JobHandler）
│   ├── module-form/                  # Stage 9 表单引擎（schema 校验/定义版本/实例/审批流网关）
│   ├── module-crm/                   # Stage 10 CRM 业务模块（客户/联系人/商机/跟进/看板/导入导出/审批联动）
│   ├── module-report/                # Stage 11 报表与数据看板（数据集/行列权限/看板/订阅/导出）
│   ├── module-search/                # Stage 12-1 统一搜索（SearchEngine / MySQL FULLTEXT / 可选 ES / 权限过滤 / rebuild）
│   ├── module-open/                  # Stage 12-1 开放平台（AppKey/Secret、签名、限流、OAuth2、Webhook、公开文档）
│   ├── module-kb/                    # Stage 12-1 知识库（空间/文档树/Markdown/草稿发布/版本回滚/可见性）
│   ├── module-billing/               # Stage 12-2 计费（套餐/订阅/用量/账单/发票/支付回调/资金流水）
│   ├── module-tenant/ ... module-audit/  # 后续业务模块边界占位（org/permission/audit 等仍为空壳）
│   └── admin-api/                # 唯一可启动应用：Actuator + springdoc + 自测入口
│       ├── src/main/java/.../config/  # MyBatis-Plus(租户→分页→乐观锁)、MapperScan、springdoc 分组、审计配置
│       ├── src/main/java/.../test/    # Dev 可开关的 Stage 2/3/4 自测入口 + dataScope demo
│       └── src/main/resources/db/migration/  # V1 平台表、V2 工作流、V3 CRM、V4 种子、V5 RBAC/数据范围、V6 管理页权限/字典、V7 审计/文件/消息/调度、V8 审批流引擎、V9 表单引擎、V10 CRM 业务、V11 报表与数据看板、V12 搜索/开放平台/知识库、V13 计费
├── frontend/
│   ├── src/api/                  # http 请求层（Result 解包/401 单飞刷新）、/auth/*、system/*、files.ts、message.ts、health
│   ├── src/stores/               # auth/tabs/app/health/dict/notifications（Pinia；Access 只在内存）
│   ├── src/router/               # 守卫、/auth/me 菜单树→动态路由、懒加载视图映射
│   ├── src/layouts/              # DefaultLayout + 侧边栏/顶栏/多标签/子菜单
│   ├── src/views/                # login、dashboard、placeholder、error（403/404/500）
│   │   ├── system/               # user/dept/role/menu/dict/config/audit/loginlog（8 个真实管理页）
│   │   ├── ops/                  # file/notification/template/job/notification-settings（Stage 7 五个运营页）
│   │   ├── workflow/             # task/instance/definition（Stage 8 三个页面）+ components/WorkflowInstanceDetail.vue
│   │   ├── form/                 # definition（+ FormDesigner.vue）、instance（Stage 9 两个页面）
│   │   ├── crm/                  # customer/contact/opportunity（+ board）/followup/job（Stage 10 六个页面）
│   │   ├── report/               # dataset、dashboard（index/design/view）、subscription、components（ReportChart/ReportWidgetResult）（Stage 11）
│   │   ├── open/                 # app（应用管理）、webhook（订阅/投递日志）（Stage 12-1）
│   │   ├── kb/                   # 知识库树/Markdown 文档查看编辑/全文搜索/版本回滚（Stage 12-1）
│   │   └── billing/              # plan（套餐）/ subscription（订阅）/ bill（账单+发票）/ payment（支付单+资金流水）（Stage 12-2）
│   ├── src/components/           # ProTable/…/NotificationBell/FormRenderer/FormFieldControl/GlobalSearch（Stage 12-1 ⌘K）
│   ├── src/{directives,i18n,utils,types,test}/
│   └── src/**/__tests__/         # Vitest：28 文件 109 条（Stage 12-1 新增 GlobalSearch/OpenAppView/KbView；Stage 12-2 新增 4 个 Billing*View.spec）
├── docs/stage5-acceptance.md      # Stage 5 验收报告；证据 docs/evidence/stage5/
├── docs/stage6-acceptance.md      # Stage 6 验收报告；证据 docs/evidence/stage6/
├── docs/stage7-acceptance.md      # Stage 7 验收报告；证据 docs/evidence/stage7/
├── docs/stage8-acceptance.md      # Stage 8 验收报告；设计 docs/stage8-workflow.md；证据 docs/evidence/stage8/
├── docs/stage9-acceptance.md      # Stage 9 验收报告；schema 规范/设计 docs/stage9-form-engine.md；证据 docs/evidence/stage9/
├── docs/stage10-acceptance.md     # Stage 10 验收报告；设计/接口 docs/stage10-crm.md；证据 docs/evidence/stage10/
├── docs/stage11-acceptance.md     # Stage 11 验收报告；设计 docs/stage11-report.md；证据 docs/evidence/stage11/
├── docs/stage12a-acceptance.md    # Stage 12-1 验收报告；设计/安全 docs/stage12a-search-open-kb.md；证据 docs/evidence/stage12a/
├── docs/stage12b-acceptance.md    # Stage 12-2 验收报告；设计/验签幂等/拆微服务 docs/stage12b-billing.md；证据 docs/evidence/stage12b/
├── docs/evidence/stage7/          # API/WS E2E + UI smoke JSON + 8 张截图 + 导出 XLSX
├── docs/evidence/stage8/          # API E2E 52 + UI smoke 13 JSON + 9 张截图
├── docs/evidence/stage9/          # API E2E 76 + UI smoke 30 JSON + 11 张截图
├── docs/evidence/stage10/         # API E2E 75 + UI smoke 27 JSON + 18 张截图 + crm-ui-export.xlsx
├── docs/evidence/stage11/         # API E2E 131 + UI smoke 28 JSON + 13 张截图 + xlsx/pdf 导出件
├── docs/evidence/stage12a/        # API E2E 68 + UI smoke 21 JSON + 14 张截图 + gates.json（Stage 12-1）
├── docs/evidence/stage12b/        # API E2E 58 + UI smoke 22 JSON + 16 张截图 + gates.json（Stage 12-2）
├── .github/workflows/
│   ├── backend.yml               # 后端 lint + test
│   └── frontend.yml              # 前端 lint + format + test + build
├── .husky/                       # pre-commit / commit-msg hooks
├── docs/permission-matrix.md      # 角色 × 权限点 × 数据范围矩阵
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
Stage 1 已接入 JDBC、MyBatis-Plus 与 Flyway；Stage 3 已接入 Spring Data Redis（Lettuce）与 Spring Security 7。
Redis 连接配置在 `application-dev.yml` 的 `spring.data.redis.*`，读取 `REDIS_HOST`、`REDIS_PORT`、`REDIS_PASSWORD`。
JWT 签名密钥由 `JWT_SECRET` 提供（至少 32 字节；`.env.example` 有占位，可用 `openssl rand -hex 32` 生成）；
TTL、失败锁定次数、权限缓存时长在 `application.yml` 的 `platform.security.*`。**`.env` 不提交。**

### 2. 启动后端

```bash
# 将 .env 中的 DB_* / REDIS_* / JWT_SECRET 导出到当前 shell
set -a
source .env
set +a

# 一次性构建并安装全部模块（让 admin-api 能解析 common）
mvn -f backend/pom.xml clean install -DskipTests

# 改过 common 后必须先 install（否则 spring-boot:run 会加载 ~/.m2 的旧 common）
# 启动 admin-api；默认 dev profile，监听 http://localhost:8080
mvn -f backend/pom.xml -pl admin-api spring-boot:run
```

启动后可用：

| 地址 | 说明 |
| --- | --- |
| `http://localhost:8080/actuator/health` | 返回 `{"status":"UP"}` |
| `http://localhost:8080/auth/captcha` | 获取 `{uuid, imageBase64}` 验证码 |
| `http://localhost:8080/auth/login` | 用户名 + 密码 + 验证码登录，返回 Access/Refresh 双令牌、用户与权限码 |
| `http://localhost:8080/auth/refresh` | 用 Refresh Token 轮换新双令牌 |
| `http://localhost:8080/auth/me` | Bearer Access Token；返回用户、角色、权限码与菜单树 |
| `http://localhost:8080/system/depts`、`/system/users`、`/system/roles`、`/system/menus`、`/system/permissions` | RBAC/组织/菜单/权限管理 API（需 Bearer + 对应 `@PreAuthorize` 权限码；契约见 HANDOFF 与权限矩阵） |
| `http://localhost:8080/test/data-scope/customers` | 仅 `platform.test.enabled=true` 的 crm_customer `@DataScope` demo（需登录，非正式业务接口） |
| `http://localhost:8080/placeholder` | 示例 Controller；现在需要 Bearer 认证，未认证 401 |
| `http://localhost:8080/swagger-ui.html` | Swagger UI（Platform 组包含 `/auth/**`、`/system/**`、`/test/**`）；有 bearerAuth Authorize 按钮 |
| `http://localhost:8080/v3/api-docs` | OpenAPI JSON |
| `http://localhost:8080/open/docs` | **公开**开发者接入指南（HTML，无需登录）；`/open/docs/openapi.json` 为公开 OpenAPI 3.0.3 |
| `http://localhost:8080/search?keyword=...` | 全局搜索（Bearer + `search:global:use`；按权限过滤）；`POST /search/rebuild` 为重建索引（`search:index:rebuild`） |
| `/open/api/**` | 独立 AppKey HMAC 签名入口（不依赖 JWT）；管理接口 `/open/apps`、`/open/webhooks` 仍需 Bearer + `open:*` 权限 |

默认 profile 为 `dev`。生产用 `SPRING_PROFILES_ACTIVE=prod` 启动；生产默认关闭 springdoc，健康检查不显示细节。端口可用 `SERVER_PORT` 覆盖。

登录流程：`GET /auth/captcha` 取 `uuid` 和图片中的 4 位码 → `POST /auth/login` 传
`{"username":"admin","password":"Admin@123456","uuid":"...","code":"..."}` → 后续请求带
`Authorization: Bearer <accessToken>`。Access Token 30min，Refresh Token 7d 且每次使用即轮换；
登录体可选 `tenantCode`（缺省使用 `default` 租户；不存在/停用/过期返回标准 400；同名跨租户按
`(tenant_id, username)` 区分）。接口字段与错误契约详见 [HANDOFF.md](./HANDOFF.md) 的 Stage 3/4 交付记录。
`/auth/logout` 需要 Bearer，`POST /auth/refresh` 与 `/auth/captcha`、`/auth/login` 放行；其余接口默认需要认证。

管理 API 的权限点、角色模板与数据范围说明见 [docs/permission-matrix.md](./docs/permission-matrix.md)。
`@DataScope` 已接入 CRM（`crm_customer` / `crm_opportunity` 及联系人/跟进子表查询）与 `/system/users` 列表；其余管理列表仍是 `@PreAuthorize` + tenant 归属校验（Stage 10/11/12-1/12-2 未扩散；Stage 11 数据集行列权限是 `report_access_rule` 自己的规则；Stage 12-1 搜索过滤用 `DataScopeResolver` 计算后显式判断，KB 用空间/文档可见性，不在 search/open/kb 新增注解；Stage 12-2 计费仅租户隔离 + 权限码，未用 `@DataScope`）。

首次启动（或空库启动）时，Flyway 自动执行 `src/main/resources/db/migration/` 下的
`V1__init_platform.sql`、`V2__init_workflow.sql`、`V3__init_crm.sql`、`V4__init_seed.sql`、
`V5__rbac_data_scope.sql`，并写入默认租户、超管、角色、菜单/权限与字典；V5 增加 `sys_role_dept`、
`crm_customer.dept_id` 并校正 data_scope 2/3 标签；V6–V9 为管理页/审计文件消息/审批流/表单引擎，V10 为 CRM 业务，**V11 为报表与数据看板、V12 为搜索/开放平台/知识库、V13 为计费**（见各阶段验收报告）。不要手工执行 DDL；检查迁移记录：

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

打开 <http://localhost:5173> 进入登录页（租户默认 `default`，本地超管 `admin` / `Admin@123456`）。
登录成功后进入工作台，侧边栏菜单、动态路由和按钮权限全部来自 `GET /auth/me`（先调 `/auth/captcha`，
登录请求为 `POST /auth/login`，可带可选 `tenantCode`）。工作台卡片会通过 `/api` 代理显示后端健康状态为 `UP`。
代理目标可用 `frontend/.env.local` 的 `VITE_API_PROXY_TARGET` 覆盖（默认 `http://localhost:8080`）。
Access Token 只在 Pinia 内存；Refresh Token 只在 sessionStorage；F5 会自动 refresh、重新拉 `/auth/me` 并重建动态路由。
登录后“系统管理”下可使用用户/部门/角色/菜单/字典/参数配置/审计日志/登录日志页面（页面菜单与按钮仍由 `/auth/me` 驱动）。
`/system/users` 列表受 `@DataScope` 约束；其他管理列表仍为 `@PreAuthorize` + tenant 归属校验。

## 验证命令（Stage 13）

```bash
# 后端：Spotless 检查 + 单测 138 + JaCoCo 聚合报告（H2 test profile，不依赖外部 Redis）
mvn -B -ntp -f backend/pom.xml verify
node scripts/check-backend-coverage.mjs                 # 核心模块行覆盖 ≥70% 门禁（common/iam/workflow/form/crm/billing）

# 后端集成（真实 MySQL 8.4 + Redis 7；Testcontainers 或 IT_* 环境变量；默认 mvn test 不跑）
mvn -B -ntp -f backend/pom.xml -pl admin-api -am -Pit test-compile failsafe:integration-test failsafe:verify \
  -Dit.test=Stage13TestcontainersIT -Dfailsafe.failIfNoSpecifiedTests=false

# 前端：单测 34 files / 149 tests + 核心覆盖率门禁（lines≥70%）+ lint / format / 构建
pnpm --filter @enterprise-platform/frontend test:coverage
pnpm --filter @enterprise-platform/frontend lint
pnpm --filter @enterprise-platform/frontend format:check
pnpm --filter @enterprise-platform/frontend build

# 真实栈 Playwright E2E（先启动 MySQL/Redis/MinIO + 后端 8080 + Vite 5173；见 e2e/README.md）
pnpm e2e
```

CI/CD 使用统一流水线 [.github/workflows/ci.yml](./.github/workflows/ci.yml)（Stage 13 替代旧 backend.yml/frontend.yml）：
`backend`（Spotless + 127 单测 + JaCoCo aggregate + 覆盖率门禁）→ `frontend`（lint / format / test:coverage / build）→ `integration`（service containers mysql:8.4 + redis:7）→ `docker`（多阶段镜像构建 + Trivy 安全扫描 + main 推 GHCR）→ `e2e`（仅 `workflow_dispatch` 且 `run_e2e=true` 按需）。
部署与可观测：`docker-compose.prod.yml`（+ `docker-compose.tls.yml`）、`deploy/nginx/`、`deploy/k8s/`（可选）、`deploy/monitoring/`（Prometheus 告警 + Grafana 看板）；详见
[docs/stage13-cicd-observability.md](./docs/stage13-cicd-observability.md)、[docs/stage13-release-checklist.md](./docs/stage13-release-checklist.md)、[docs/stage13-acceptance.md](./docs/stage13-acceptance.md)。

## 自测入口（dev/test）

- 开关：`platform.test.enabled`（`application-dev.yml` 读取 `TEST_ENDPOINTS_ENABLED`，默认 true；设为 false 即关闭）。
  相关 `TestController`、`TestContextFilter` 只在开关为 true 时注册，生产 profile 默认不加载。
- 租户/用户模拟头：`X-Test-Tenant-Id`、`X-Test-User-Id`；Stage 3 已删除占位 admin Provider，
  **两个头同时提供**才得到完整的测试上下文（只给一个时缺失一侧为 0）；没有头也没有 JWT 时没有 TenantContext。
  `/test/**` 仅在开关开启时放行，否则走默认认证。
- `GET /test/errors/{business|unknown|unauthorized|forbidden}`、`POST /test/validation`、`GET /test/trace`、
  `GET /test/serialization`、`GET /test/security/forbidden`（方法级 `@PreAuthorize` 403 用例）、
  `POST|GET|PUT|DELETE /test/crud/configs`（基于真实 `sys_config`，验证 tenant_id、created_by、乐观锁、
  逻辑删除与跨租户隔离；写接口带 `@AuditLog`）。
- `GET|POST /test/data-scope/customers`、`GET|PUT /test/data-scope/customers/{id}`：crm_customer 数据范围 demo（需登录；
  用不同 `data_scope` 角色验证结果集差异；越权按 id 修改 → 404；`platform.test.enabled=true` 才注册）。
- 测试 profile 的 H2 `test-schema.sql` 创建 `sys_config`、`sys_audit_log`、IAM 认证/组织表、`sys_tenant`、`sys_dept`、
  `sys_role_dept`、`sys_role_menu`、`sys_role_permission`、`sys_user_role`、`crm_customer` 等及种子（admin BCrypt、SUPER_ADMIN、
  多阶段累计的测试权限/菜单节点；H2 下搜索为 LIKE、`search_document` 无 FULLTEXT 索引）；不执行 MySQL 专用 Flyway 脚本。
  AuthStore 在 test profile 使用内存替身（同一 Redis key 规范和 TTL 语义），staging/dev 才用真实 Redis。

## 当前阶段范围

- Stage 0：模块目录/POM、启动类、配置、健康检查、springdoc、占位 Controller、前端占位页、基础设施和 CI。
- Stage 1：V1–V4 迁移（28 张表：平台/工作流/CRM）与种子数据；MyBatis-Plus 3.5.17、Flyway 11.14.1。
- Stage 2：统一 Result/异常与校验、多租户上下文/拦截、自动填充、逻辑删除/乐观锁/分页、异步审计与脱敏、
  TraceId、Jackson（Long→String、时间格式）、springdoc 分组 + Bearer、自测入口与 22 个测试（Stage 2 时点）。
- Stage 3：Spring Security 7 无状态链、UserPrincipal/JwtAuthenticationFilter、Access JWT 30min 与
  Refresh 7d 轮换、验证码、失败锁定、登出黑名单、登录日志、权限缓存、`/auth/*` 与 10 个认证集成测试
  （共 32 tests）；真实 MySQL + Redis 的 F 1–9 验收 PASS。JWT 选用 JJWT 0.13.0。
- Stage 4：V5（`sys_role_dept`、crm_customer.dept_id、data_scope 2/3 校正）、tenantCode 多租户登录、部门物化 path、
  用户/角色/菜单/权限管理、`@DataScope` 五种范围（AOP + QueryWrapper）、动态菜单双过滤、角色分配缓存失效、
  数据范围 demo、权限矩阵文档、52 个测试（10 个 Stage3 集成 + 11 个 Stage4 集成 + 9 个数据范围单元 + 22 个既有）。
- Stage 5：前端骨架与权限接入——axios 请求层（Result 解包、401 单飞 refresh + 重试一次、刷新失败跳登录）、
  Pinia auth store（Access 仅内存 / Refresh 仅 sessionStorage）、`/auth/me` 菜单树→动态路由与 meta.perms 守卫、
  `v-auth`/`<Auth>`、多级折叠侧栏/顶栏/面包屑/多标签 keep-alive 布局、登录页（tenantCode 可选可折叠）、工作台占位、
  403/404/500、暗黑模式/主题色、zh-CN/en i18n 骨架；Vitest 40 条、真实 MySQL+Redis 无头浏览器验收 23/23 PASS，
  验收报告 [docs/stage5-acceptance.md](./docs/stage5-acceptance.md)。
- Stage 6：Flyway V6（dictdata 4 权限/F 菜单 + 辅助字典）、字典类型/数据/参数/审计/登录日志接口（`@PreAuthorize` + tenant）、`/system/users` 列表 `@DataScope`；8 个管理页与 8 个通用组件；测试 57（52 基线 + Stage6 5）、前端 48（40 基线 + ProTable 6 + DictSelect 2）；真实浏览器 E2E 62/62 PASS，
  报告 [docs/stage6-acceptance.md](./docs/stage6-acceptance.md)。
- Stage 7：同步流式 XLSX 审计/登录日志导出（`system:audit:export`/`system:loginlog:export`，脱敏复用；返回 XLSX 附件、不包 Result，单次≤50,000 行）；
  `module-file`（MinIO 预签名直传→确认、分片 init/part/list/complete/abort 断点续传、sha256 秒传、缩略图、HMAC 短时效签名下载、回收站恢复/彻底删、类型/大小/分片校验）；
  `module-message`（站内信未读/已读/全部已读、模板 CRUD、Notifier 接口 + Email/Sms Mock、订阅偏好、WebSocket JWT 握手 + Redis Pub/Sub、轻量调度 sys_job/sys_job_log 手动触发/失败重试/自动重试）；
  前端真实 `FileUpload`（分片/进度/秒传/断点续传）替换 UploadPlaceholder、`NotificationBell` 铃铛浮层、通知设置页与文件/通知/模板/任务 4 个 ops 页；`pnpm test` 11 files / 57 tests，真实 API/WS E2E 58/58 + UI smoke 13/13 PASS，
  报告 [docs/stage7-acceptance.md](./docs/stage7-acceptance.md)。
- Stage 8：V8（`wf_node_exec`、`wf_def.active_key`、`wf_task.node_exec_id`、`uk_wf_instance_key_business`、超时扫描 job、workflow_task_status 字典；**无新增权限/菜单**，复用 V4 workflow:* 14 权限/15 菜单）；`module-workflow` 审批流引擎（定义版本/不可变、会签/或签/条件网关/驳回/转交/后加签/撤回、自研安全 DSL、5 种审批人规则、超时 REMIND/AUTO_APPROVE、幂等、并发锁+条件更新、14 类事件）；前端 `views/workflow/*` 待办/已办/实例/详情时间线 + AntV X6 设计器；后端 **89 tests**（57+18）、前端 **13 files / 63 tests**（57+6），真实 API E2E **52/52** + UI smoke **13/13** PASS；报告 [docs/stage8-acceptance.md](./docs/stage8-acceptance.md)、设计 [docs/stage8-workflow.md](./docs/stage8-workflow.md)。
- Stage 9：V9（`wf_form_def.active_key` + `uk_wf_form_active`、`form_instance`、`form_instance_field(value_text/value_number/value_date)`、`wf_instance.form_key/form_version/form_instance_id`、`form_instance_status` 字典、新权限 3 个 `form:instance:list`/`form:instance:detail`/`workflow:task:editform`、新菜单 1132–1134、role1 授权）；`module-form` 版本化表单定义（13 类型/规则/跨字段/联动/布局）、实例与可索引字段冗余、渲染器/设计器、与审批流绑定（发起校验/`$form.*`/`FORM_FIELD`/旧实例旧版本/待办编辑表单）；前端 `views/form/*`、`FormRenderer`、`FormDesigner`；后端 **95 tests**（89+6）、前端 **15 files / 70 tests**（63+7），真实 API E2E **76/76** + UI smoke **30/30** PASS；报告 [docs/stage9-acceptance.md](./docs/stage9-acceptance.md)、设计/schema 规范 [docs/stage9-form-engine.md](./docs/stage9-form-engine.md)。
- Stage 10：V10（`crm_opportunity` 增列 dept_id/discount_rate/contract_no/contract_amount/approval_status/approval_instance_id + idx；新表 `crm_customer_transfer`/`crm_opportunity_stage_log`/`crm_opportunity_approval`/`crm_async_job`/`crm_import_error`；新权限 4 个 `crm:customer:import`/`crm:customer:transfer`/`crm:opportunity:stage`/`crm:opportunity:approval`；新菜单 1135–1140；字典 6 个 crm_* 新类型）；`module-crm` 客户/联系人/商机/跟进 CRUD（`@DataScope` + `@AuditLog`）、分配/转移历史 + 批量、跟进时间线、商机 6 阶段看板与拖拽/阶段日志、高级筛选/排序、异步导入导出（模板/逐行校验/进度/错误明细/xlsx 下载）、合同/折扣审批联动（formKey+businessKey、`$form.*` 条件、FORM_FIELD 审批人、APPROVED/REJECTED 回写）；前端 `views/crm/*`（客户/联系人/商机/看板/跟进/任务中心）；后端 **102 tests**（95+7）、前端 **18 files / 79 tests**（15/70+9），真实 API E2E **75/75** + UI smoke **27/27** PASS（18 张截图）；报告 [docs/stage10-acceptance.md](./docs/stage10-acceptance.md)、设计 [docs/stage10-crm.md](./docs/stage10-crm.md)。
- Stage 11：V11（`report_dataset`/`report_access_rule`/`report_dashboard`/`report_widget`/`report_subscription`/`report_snapshot`；V4 的 14 个 `report:*` 重命名为 `rpt:*` + 新增 6 个 `rpt:*` 权限（5133–5138）；新菜单 1141–1149）；`module-report` 数据集（SELECT-only 护栏/租户谓词注入/参数绑定/超时/行上限/缓存）、行列权限（ALL/SELF/DEPT 子树/CUSTOM + 隐藏列）、`REPORT_DB_*` 可选只读数据源、ECharts 看板（5 类组件/拖拽设计器/预览/发布/分享/角色可见/缓存）、定时订阅（`sys_job` + `report.subscription` + 快照 + 通知中心）、Excel/PDF 导出；前端 `views/report/*`（数据集/看板设计器/看板浏览/订阅）与 `ReportChart`；后端 **113 tests**（102+11）、前端 **21 files / 88 tests**（18/79+9），真实 API E2E **131/131** + UI smoke **28/28** PASS（13 张截图）；报告 [docs/stage11-acceptance.md](./docs/stage11-acceptance.md)、设计 [docs/stage11-report.md](./docs/stage11-report.md)。
- Stage 12-1：V12（9 表 `search_document` FULLTEXT ngram / `open_app` / `open_oauth_code` / `open_oauth_token` / `open_webhook` / `open_webhook_delivery` / `kb_space` / `kb_doc` / `kb_doc_version`；新增 20 权限 5139–5158 + 5 菜单，role1 158 权限 / 154 菜单）；`module-search`（SearchEngine / MySQL FULLTEXT + 可选 ES 回退 / after-commit 索引 / `search:global:use` / rebuild / 权限码+数据范围+KB ACL 过滤）；`module-open`（AppKey/Secret AES-GCM、签名+timestamp+nonce 防重放、Redis 限流、OAuth2 授权码、Webhook 签名/重试/日志、公开 /open/docs）；`module-kb`（Markdown 文档树、DRAFT/PUBLISHED、只追加版本+回滚、空间/角色/文档可见性）；前端 `GlobalSearch` + `views/open/{app,webhook}` + `views/kb`；后端 **118 tests**（113+5）、前端 **24 files / 94 tests**（21/88+6），真实 API E2E **68/68** + UI smoke **21/21** PASS（14 张截图）；报告 [docs/stage12a-acceptance.md](./docs/stage12a-acceptance.md)、设计 [docs/stage12a-search-open-kb.md](./docs/stage12a-search-open-kb.md)。
- Stage 12-2：V13（11 表 `billing_plan`/`billing_plan_quota`/`billing_subscription`/`billing_subscription_quota`/`billing_usage`/`billing_bill`/`billing_bill_item`/`billing_invoice`/`billing_payment`/`billing_payment_callback_log`/`billing_event`；`billing:bill:list` 复用 5114，新增 20 权限 5159–5167、5169–5179，复用/改名菜单 1121 + 新增 10 行 → 权限 178 / 有效菜单 164）；`module-billing` 套餐/订阅状态机/用量配额/账单周期/发票 PDF/支付回调 HMAC+timestamp+nonce+唯一幂等/退款/`billing_event` 流水/审计；后端 **124 tests**（118+6）、前端 **28 files / 109 tests**（24/94+4 files/15），真实 API E2E **58/58** + UI smoke **22/22** PASS（16 张截图）；报告 [docs/stage12b-acceptance.md](./docs/stage12b-acceptance.md)、设计 [docs/stage12b-billing.md](./docs/stage12b-billing.md)。
- Stage 13：工程化与上线 —— JaCoCo 核心模块行覆盖 **≥70%**（common 89.0% / iam 90.0% / workflow 90.8% / form 80.8% / crm 88.4% / billing 85.0%；全后端 84.5%）、Vitest 核心口径 **lines 79.76%**；后端 **127 tests**、前端 **33 files / 145 tests**（基线 124 / 28 files 109 全保留）；Testcontainers（MySQL 8.4 + Redis 7）集成 **6/6**；Playwright `e2e/` **7/7**（登录/权限、租户隔离、审批流+表单、CRM、报表、计费全链路）；统一 GitHub Actions（lint→单测→集成→镜像→Trivy→E2E 按需）；多阶段 Dockerfile + `docker-compose.prod.yml` + Nginx（HTTPS 模板/gzip/缓存/SPA/反代/安全头）+ 可选 K8s；Actuator + Micrometer + Prometheus `/actuator/prometheus` + 自定义慢 SQL/调度/回调指标 + traceId 贯穿（Nginx→后端→DB/审计→ECS JSON 日志）+ Grafana 15 panel 看板 + 10 条告警（promtool 单测触发）；Sentry（DSN 未配置禁用）/Web Vitals/Source Map 说明；**本阶段无新 DDL**（V1–V13 冻结）。实测：observability 11/11、prod-profile 5/5、Nginx TLS 4/4、备份恢复/回滚演练 7/7。报告 [docs/stage13-acceptance.md](./docs/stage13-acceptance.md)、设计 [docs/stage13-cicd-observability.md](./docs/stage13-cicd-observability.md)、上线清单 [docs/stage13-release-checklist.md](./docs/stage13-release-checklist.md)、证据 `docs/evidence/stage13/`。
- Stage 14：性能与安全加固 —— k6 压测（登录/auth/me/客户列表/审批待办/报表查询/计费账单；目标读 P95<300ms、错误<0.5%、login<800ms，全部 PASS）+ 慢 SQL 日志/EXPLAIN（`billing_bill` 列表与 `wf_task` todo filesort 消除；V14 3 索引 + `sys_tenant_archive` + `mobile` 扩列，真实 MySQL Flyway **V14 success=1**）+ Caffeine L1/Redis L2 两级缓存（权限/菜单/字典/报表，单飞/负缓存/TTL 抖动/写后 evict）+ 虚拟线程/Tomcat/Hikari/Redis 超时调优 + 前端按需 Element Plus/Sentry 懒加载（入口 JS -48%、CSS -64%，Lighthouse desktop 100/LCP 511ms/CLS 0，INP 32ms）；安全：注入（SQLi 回归全拦、Markdown XSS 白名单、Bearer 无 Cookie 的 CSRF 面）、越权（无权限角色跨 report/file/billing/KB/CRM/workflow 403 + 既有 Stage4 五范围）、`sys_user.mobile` AES-256-GCM 字段加密+审计脱敏、安全头+HSTS、captcha/login/callback 限流 429、Trivy 0 高危+ Dependabot、上传既有白名单/短签名 URL；数据保护：租户销毁（归档 `sys_tenant_archive`→软删→物理清理）与日志留存（audit 180d/login 90d）；报告 [docs/stage14-acceptance.md](./docs/stage14-acceptance.md)、[docs/stage14-performance.md](./docs/stage14-performance.md)、[docs/stage14-security.md](./docs/stage14-security.md)、证据 `docs/evidence/stage14/`。
- Stage 15-3：**演示库与演示数据种子** — 新建 `enterprise_platform_demo`（utf8mb4_0900_ai_ci）并授权 app；原 `enterprise_platform` 未改（67 表 COUNT(*) 基线/定稿逐表一致，操作前 mysqldump 备份在 /tmp 不入 git）。`DEMO_SEED_ENABLED=true` 开关的 `admin/demo/DemoDataSeeder` + `DemoSeedRunner`（默认关闭，`DEMO_SEED_REBUILD=true` 清理重建）在 Flyway 后执行；无新 DDL、种子不进 `db/migration`。三套范围：默认租户（id=1，only 展示业务数据）+ 星河科技 `xinghe`（STANDARD）+ 云帆制造 `yunfan`（ENTERPRISE）；每 demo 租户 19 用户 / 18 部门 / 5 角色 / 164 菜单 / 178 权限 / 30 客户 / 40 联系人 / 18 商机 / 103 跟进 / 3 流程定义 / 16 实例（APPROVED7·RUNNING6·REJECTED3）/ 4 表单版本 / 12 表单实例 / 2 数据集 / 1 看板（6 组件）/ 3 套餐 / 3 订阅 / 14 用量 / 2 账单 / 2 发票 / 2 支付 / 10 通知 / 5 KB 文档 / 1 应用 + 1 Webhook。审批流/表单实例/报表/计费账本均走既有 Service/引擎（含 HMAC 签名支付回调与发票 issue）。幂等实测（两次启动计数一致，SKIP alreadyComplete）；重建两轮通过；39/39 C 页面 Playwright 可达（placeholder 0、pageerror 0、E2E/S1x 前缀 0 命中）；后端 142 tests 与前端 37 files / 157 tests 基线不变。报告 [docs/demo-data.md](./docs/demo-data.md)、证据 `docs/evidence/stage15c/`、脚本 [scripts/demo/README.md](./scripts/demo/README.md)。演示账号 `admin / Admin@123456`、`xinghe_admin`/`yunfan_admin` / `Demo@123456`（tenantCode）。
- 当前边界：`@DataScope` 已接入 CRM（客户/商机及子表）与 `/system/users` **list()**，其他管理列表仍是 `@PreAuthorize` + tenant（不做 dataScope）；
  用户/角色/菜单/部门列表仍为后端 List（前端客户端筛选/分页）；`DictSelect`/`DictTag` 页面需 `system:dictdata:list`；
  Stage 15-1 用 V15 隐藏了 5 个旧占位菜单；Stage 15-2 的 V16 恢复 1003 租户管理、1026 权限点管理并落地真实页面（`/system/tenant`、`/system/permission`），1116 统一搜索、1117 开放平台、1122 知识库仍隐藏且旧权限 deprecated；当前 39 个 C 页面全部命中真实 view（0 个未命中），3 条 `/extend/*` 旧书签由 router 跳到现有页面；见 `docs/stage15a-placeholder-cleanup.md`、`docs/stage15b-tenant-permission.md`；Stage 15-3 新建 `enterprise_platform_demo` 演示库（原库未改，`DEMO_SEED_ENABLED` 开关，`DEMO_SEED_REBUILD=true` 可重建），39 个 C 页面均有演示数据可展示，见 `docs/demo-data.md` 与 `scripts/demo/README.md`。未命中时仍落 `RoutePlaceholder`；文件/消息的已知边界见 `docs/stage7-acceptance.md` §I；审批流边界（DAG 无结构环/无并行网关、DSL 无函数、设计器不持久化坐标、超时调度单实例轻量、事件为进程内 Spring 事件）见 `docs/stage8-workflow.md` §11。
- `/placeholder` 只用于证明 MVC 能返回 200，不是业务接口；Stage 3 起必须认证，未认证为 401，带有效 JWT
  仍返回初始的 `{"status":"ok"}` 形状。
- 当前后端实现认证授权、组织/RBAC/数据范围、字典/参数/审计/登录日志管理、文件中心、消息中心、审批流引擎、表单引擎（定义/实例/校验/设计器数据 API）、CRM 业务模块（客户/联系人/商机/跟进/看板/导入导出/审批联动）、报表/数据看板、统一搜索/开放平台/知识库、计费（套餐/订阅/用量/账单/发票/支付回调/资金流水）与轻量调度（WebSocket JWT 握手 + Redis Pub/Sub）；前端为可登录并带 8 个 system 管理页 + 5 个 ops 运营页 + 3 个 workflow 页（含 X6 设计器）+ 2 个 form 页 + 6 个 CRM 页（客户/联系人/商机/看板/跟进/任务中心）+ 报表页 + 开放平台应用/Webhook 页 + Markdown 知识库页 + 计费中心（套餐/订阅/账单与发票/支付与流水）页的后台；不引入 Spring Cloud。权限与接口见 `docs/permission-matrix.md` §9/§10/§11/§12/§13/§14/§15 与 `docs/stage7-acceptance.md`/`docs/stage8-acceptance.md`/`docs/stage9-acceptance.md`/`docs/stage10-acceptance.md`/`docs/stage11-acceptance.md`/`docs/stage12a-acceptance.md`/`docs/stage12b-acceptance.md`。
