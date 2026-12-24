# Enterprise Platform Frontend

Vue 3.5 + TypeScript + Vite + Pinia + Vue Router 4 + Element Plus（Stage 5 权限骨架 + Stage 6 管理后台与通用组件 + Stage 7 上传/消息/运营页 + Stage 8 审批流页面与 AntV X6 设计器 + Stage 9 表单渲染器/设计器/表单页面 + Stage 10 CRM 页面/商机看板/任务中心 + Stage 11 报表数据集/看板设计器/看板浏览/订阅 + ECharts）。
仓库级说明、后端与基础设施启动命令见根目录 [README](../README.md)，完整阶段进度见 [HANDOFF](../HANDOFF.md)。

## 启动

```bash
# 仓库根目录
pnpm install
pnpm dev                    # http://localhost:5173 ，/api 代理到 http://localhost:8080
```

后端需先启动。登录页租户默认 `default`（可折叠切换），本地超管 `admin` / `Admin@123456`。
验证码来自 `GET /api/auth/captcha`；登录为 `POST /api/auth/login`（可选 `tenantCode`），
登录成功后调 `/auth/me` 获取权限码与菜单树。

## 脚本

```bash
pnpm test          # Vitest（21 files / 88 tests）
pnpm lint          # ESLint --max-warnings=0
pnpm format:check  # Prettier
pnpm build         # vue-tsc -b && vite build
pnpm dev
```

## 目录与约定

```text
src/
├── api/http.ts        # axios 单例、Result 解包、ApiError、401 单飞 refresh + 重试一次
├── api/auth.ts        # /auth/captcha|login|refresh|logout|me
├── api/system.ts      # /system/users|roles|depts|menus|permissions|dicts|configs|audit-logs|login-logs
├── api/report.ts      # /report/{datasets,dashboards,subscriptions,export,options,share}（Stage 11）
├── stores/auth.ts     # accessToken 仅内存；refreshToken 仅 sessionStorage；hasPerm；login/refresh/loadMe/logout
├── stores/tabs.ts     # 多标签（sessionStorage ep.ui.tabs）
├── stores/app.ts      # 暗黑/主题色/折叠（localStorage ep.ui.prefs）
├── stores/dict.ts     # 字典 options 缓存：GET /system/dicts/options/{dictType}
├── router/            # index 守卫；menuRoutes（菜单树→路由）；viewLoader（glob 懒加载）
├── layouts/           # DefaultLayout + 侧边栏/顶栏/标签/递归菜单
├── views/             # login / dashboard / placeholder / error（403/404/500）+ system/*（8 页）+ ops/*（5 页）+ workflow/{task,instance,definition}（Stage 8）+ form/{definition,instance}（Stage 9）+ crm/{customer,contact,opportunity,opportunity/board,followup,job}（Stage 10）+ report/{dataset,dashboard（index/design/view）,subscription,components/{ReportChart,ReportWidgetResult}}（Stage 11）+ billing/{plan,subscription,bill,payment}（Stage 12-2）
│   └── system/        # user/dept/role/menu/dict/config/audit/loginlog（8 个真实管理页）
├── components/        # Auth + ProTable/SearchForm/EditDialog/DictSelect/DictTag/PermissionTreeSelect/ConfirmDelete/FileUpload/NotificationBell/FormRenderer/FormFieldControl/GlobalSearch
├── directives/auth.ts # v-auth
├── i18n/              # zh-CN / en 轻量骨架
├── utils/             # table、format、confirm、notify、redirect、storage、theme、formSchema、reportChart、kbTree（知识库树）、markdown（安全 Markdown 渲染）
└── types/             # api、auth、system、table、workflow、form、ops、crm、report、search、open、kb
```

- **不硬编码菜单/权限/字典**：`/auth/me` 的 `menus`（M 目录 / C 页面 / F 按钮）与 `permissions` 是唯一来源。
  `componentPath`（如 `system/user/index`）映射到 `src/views/system/user/index.vue`；未建页面回退
  `views/placeholder/index.vue`（`RoutePlaceholder`）。按钮用 `v-auth` / `<Auth>`。
- **字典**：页面中的状态下拉、标签、数据范围、菜单类型、性别、日志结果、是/否全部走 `DictSelect` / `DictTag`
  → `GET /system/dicts/options/{dictType}`，不硬编码枚举；修改字典后 `dictStore.invalidate` 刷新缓存。
  访问含字典组件的页面需要 `system:dictdata:list`。
- **通用组件**：`ProTable` 提供 `load(query)` 服务端分页/列头排序/列设置/密度/多选/骨架屏/错误重试/空状态；
  用户页与角色页因后端仍返回 List，使用客户端筛选 + `localTableResult` 分页。
- **Token 策略**：Access Token 只存在 Pinia 内存，禁止 localStorage/sessionStorage；Refresh Token 只在
  `sessionStorage['ep.auth.refreshToken']`（一次性轮换）。F5 后守卫用 Refresh 调 `/auth/refresh` → `/auth/me` →
  重建动态路由；刷新失败清态并跳 `/login?reason=expired&redirect=…`。
- **路由守卫**：公开白名单 `/login /403 /404 /500`；未登录 → `/login`；`meta.perms` 再校验（不足 → `/403`）；
  未知路径由 catch-all 404 兜底；`safeRedirect` 只接受站内绝对路径。
- 请求层：成功统一解包 `Result{code,message,data,traceId}`；`ApiError` 带 `code/httpStatus/traceId`；错误提示统一经
  `utils/notify.ts`；登录/刷新接口带 `skipAuth`/`skipAuthRefresh`；`silent` 由登录页内联展示后端 message。
- **数据范围**：`/system/users` 列表受后端 `@DataScope` 约束（页面正文有说明）；其他管理列表仍只有
  `@PreAuthorize` + tenant 归属校验；前端不做范围假过滤。
- Stage 7：`FileUpload` 真实上传（分片/进度/秒传/断点续传）替换 `UploadPlaceholder`（已删除）；`NotificationBell` + `stores/notifications.ts`（未读数/已读/跳转，WS 断线重连 + 25s 心跳）；
  `views/ops/{file,notification,template,job,notification-settings}` 5 页；audit/loginlog 页有导出按钮；Vite `/ws` 代理到后端。见 `docs/stage7-acceptance.md`。
- Stage 6 实现了 8 个 system 页面；租户管理、权限点管理等未建 componentPath 的菜单继续回退 `RoutePlaceholder`。
- Stage 9：`components/FormRenderer.vue`（按 schema 动态渲染；props `schema/layout/readonly/disabled`；v-model 只含可见字段；expose `validate()`；`FormRenderer.validate()` 文案与后端 `FormDataValidator` 一致，摘要 `data-testid=form-renderer-summary`；只读时选项 label/子表表格/附件签名 URL）；`components/FormFieldControl.vue`（13 类型控件：字典 SELECT 用 `DictSelect`、附件用 `FileUpload`、子表在 Renderer）；`utils/formSchema.ts`（`validateForm`/`computeFieldStates`/`evaluateFormExpression`，镜像后端规则/联动/表达式）；`views/form/definition/FormDesigner.vue`（13 类型调色板拖拽/点击、画布重排、属性面板、校验/跨字段/联动/布局配置、JSON 预览、`save`/`publish` emit）；`views/form/{definition,instance}/index.vue`；工作流发起弹窗「绑定表单」、`WorkflowInstanceDetail` 只读 FormRenderer（`hideForm`）、待办「编辑表单」块；`types/workflow.ts`/`api/workflow.ts` 增加 form 字段与 `updateTaskFormData`。

- Stage 10：`types/crm.ts`、`api/crm.ts`、`views/crm/useCrmOptions.ts`；`views/crm/customer/index.vue`（高级筛选 + ProTable + 新增/编辑 + 分配/转移 + 批量分配/转移/删除 + 导入 dialog + 导出 + 详情抽屉/联系人/商机/转移历史/跟进时间线/快速跟进）；`views/crm/contact/index.vue`、`views/crm/followup/index.vue`（CRUD + 筛选）；`views/crm/opportunity/index.vue`（高级筛选、CRUD、阶段流转 dialog、审批发起 dialog、详情抽屉/阶段日志/审批记录/跟进）；`views/crm/opportunity/board.vue`（6 阶段看板 + 原生 HTML5 拖拽调 `POST /crm/opportunities/{id}/stage`，无 `crm:opportunity:stage` 权限不可拖）；`views/crm/job/index.vue`（`?jobId` 当前任务进度卡 + 任务列表 + 错误明细 dialog + 导出 xlsx 下载，PENDING/RUNNING 时 1.2s 轮询）。复用 `ProTable/SearchForm/DictSelect/DictTag/ConfirmDelete`、`v-auth`、`notifySuccess`、`saveBlob`、`formatDateTime`；字典 `crm_*` + `workflow_status` + `gender`；无新前端依赖。新增 `views/crm/__tests__/CustomerView.spec.ts`（3）、`OpportunityBoard.spec.ts`（3，含 dragstart→dragover→drop 调 stage API 与权限禁用）、`JobCenter.spec.ts`（3，含进度/错误明细/下载）；前端 **18 files / 79 tests**；真实 UI smoke 27/27（RID `1LXANX`，18 张截图）。见 [docs/stage10-acceptance.md](../docs/stage10-acceptance.md)、[docs/stage10-crm.md](../docs/stage10-crm.md)。
- Stage 11：`types/report.ts`、`api/report.ts`、`utils/reportChart.ts`（`buildChartOption`/`metricValue`/`formatCell`：LINE/BAR xField·yFields·seriesField、PIE nameField·valueField、METRIC valueField、重复 x 求和）；`views/report/components/ReportChart.vue`（**echarts 6.1.0** 按需注册 Line/Bar/Pie + Grid/Legend/Tooltip + CanvasRenderer，响应式 resize/dispose）与 `ReportWidgetResult.vue`（METRIC 大字 / TABLE / 图表 / 错误）；`views/report/dataset/index.vue`（ProTable + SQL/参数/字段编辑 + 测试运行 + 行列权限 + 导出/删除）；`views/report/dashboard/index.vue`（可浏览卡片 + 管理 ProTable + 预览/发布/分享/删除）；`dashboard/design.vue`（组件库 drag→画布、画布 drag 移动、resize handle、属性面板选数据集/字段映射/参数 JSON/布局、保存/预览/发布/分享）；`dashboard/view.vue`（`?id=`/`?share=` + 自动刷新 + 导出）；`views/report/subscription/index.vue`（ProTable + 新建/编辑 dialog（目标/Cron/接收人 USER·ROLE·EMAIL/通道/参数/启用）+ 立即运行 + 运行记录）。新增 `views/report/__tests__/{DatasetView,DashboardDesign,reportChart}.spec.ts`（3+3+3）→ 前端 **21 files / 88 tests**；真实 UI smoke 28/28（RID `1O5WIX`，13 张截图）。同时 `router/index.ts` 守卫恢复路径保留 query/hash（修复整页刷新丢 `?id=`/`?share=` 的既有缺陷）。见 [docs/stage11-acceptance.md](../docs/stage11-acceptance.md)、[docs/stage11-report.md](../docs/stage11-report.md)。

- Stage 12-1：`types/search.ts`/`api/search.ts`（`searchGlobal`/`rebuildSearchIndex`）、`components/GlobalSearch.vue`（顶栏按钮 + `⌘K`/`Ctrl+K` 监听；`append-to-body` 弹窗避免被带 `backdrop-filter` 的 header 建立 fixed 包含块；按分类显示 title/snippet/total/engine/tookMs，点击 `router.push(hit.url)`；空关键词不发请求；空态）；`types/open.ts`/`api/open.ts`、`views/open/app/index.vue`（ProTable 应用管理：创建/编辑、回调白名单/scopes/限流、启停、轮换/删除、一次性 AppSecret 弹窗+复制、`v-auth` open:app:*）；`views/open/webhook/index.vue`（订阅 CRUD、事件多选/自建、一次性 `whsec_` secret、投递日志 dialog（状态/尝试/HTTP/错误/重试））；`types/kb.ts`/`api/kb.ts`、`views/kb/index.vue`（空间下拉 + 树（目录/发布/草稿标签）+ 统一全文搜索 `/search?types=KB_DOC`、Markdown 查看、编辑 dialog、发布/版本历史 dialog 展开+回滚、删除、新建空间、`?docId=` 直达）；`utils/kbTree.ts`、`utils/markdown.ts`（先 HTML escape 的白名单 Markdown 渲染器，支持标题/粗体/斜体/代码块/行内代码/安全链接/引用/列表/换行，防 XSS）；**无新前端依赖**。单测 `components/__tests__/GlobalSearch.spec.ts`（2）、`views/open/__tests__/OpenAppView.spec.ts`（2）、`views/kb/__tests__/KbView.spec.ts`（2）→ 前端 **24 files / 94 tests**；真实 UI smoke 21/21（RID `1PL9XE`，14 张 PNG，0 pageerror/0 5xx）。见 [docs/stage12a-acceptance.md](../docs/stage12a-acceptance.md)、[docs/stage12a-search-open-kb.md](../docs/stage12a-search-open-kb.md)。
- Stage 12-2：`types/billing.ts`、`api/billing.ts`、`utils/money.ts`（仅显示格式化，金额计算在服务端 BigDecimal）；`views/billing/plan/index.vue`（ProTable 套餐 CRUD + 配额项动态编辑 + 超配额策略/周期/版本）；`views/billing/subscription/index.vue`（开通 dialog 选套餐、激活/续费/变更/取消、上报用量 dialog 带幂等键、配额已用/包含展示）；`views/billing/bill/index.vue`（账单列表/详情明细 dialog/生成账单/申请发票/创建支付单/下载账单 + 发票 Tab 申请/开具/驳回/撤销/下载 PDF）；`views/billing/payment/index.vue`（支付单列表/退款 + 资金流水 Tab 按事件/业务类型筛选）；`v-auth` 权限按钮、ProTable 复用；**无新依赖**。单测 `views/billing/__tests__/Billing{Plan,Subscription,Bill,Payment}View.spec.ts`（4+4+4+3）→ 前端 **28 files / 109 tests**；真实 UI smoke **22/22**（RID `1R8NDL`，16 张 PNG，0 pageerror / 0 5xx）。见 [docs/stage12b-acceptance.md](../docs/stage12b-acceptance.md)、[docs/stage12b-billing.md](../docs/stage12b-billing.md)。

## 验收

- Stage 12-2：[docs/stage12b-acceptance.md](../docs/stage12b-acceptance.md)、[docs/stage12b-billing.md](../docs/stage12b-billing.md)、`docs/evidence/stage12b/`（API E2E 58/58 + UI smoke 22/22 + 16 张截图 + gates.json）。
- Stage 9：[docs/stage9-acceptance.md](../docs/stage9-acceptance.md)、[docs/stage9-form-engine.md](../docs/stage9-form-engine.md)、`docs/evidence/stage9/`（API E2E 76/76 + UI smoke 30/30 + 11 张截图）；`FormRenderer`/`FormFieldControl`/`FormDesigner`、`views/form/{definition,instance}`、`utils/formSchema.ts`；前端 15 files / 70 tests。
- Stage 8：[docs/stage8-acceptance.md](../docs/stage8-acceptance.md)、`docs/stage8-workflow.md`、`docs/evidence/stage8/`（API E2E 52/52 + UI smoke 13/13 + 9 张截图）；`views/workflow/{task,instance,definition}` + `WorkflowInstanceDetail` + AntV X6 `WorkflowDesigner`（拖拽节点、端口连线、属性面板、JSON 编辑、保存/发布）；前端 13 files / 63 tests。
- Stage 7：[docs/stage7-acceptance.md](../docs/stage7-acceptance.md)、`docs/evidence/stage7/`（API/WS E2E 58/58 + UI smoke 13/13 + 8 张截图）。
- Stage 6：[docs/stage6-acceptance.md](../docs/stage6-acceptance.md)、`docs/evidence/stage6/`（62/62 浏览器检查 JSON + 12 张截图）。
- Stage 5：[docs/stage5-acceptance.md](../docs/stage5-acceptance.md)、`docs/evidence/stage5/`（23/23）。
