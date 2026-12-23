# STAGES · 14 阶段开发计划（唯一阶段事实来源）

模型：deepseek-v4-1-flash；强度档位：Minimal / Low / High / Max（Default≈High；Xhigh 不用）
节奏：按阶段顺序；每阶段 = 开发 → 验收（逐项 通过/失败+证据）→ PASS 后 commit+合并+打 tag → 更新 HANDOFF.md

## 强度速查
Stage0 Minimal｜Stage1 Max｜Stage2 High｜Stage3 High｜Stage4 Max｜Stage5 High｜
Stage6 Minimal｜Stage7 High｜Stage8 Max｜Stage9 High｜Stage10 High｜Stage11 High｜
Stage12 High（计费子项 Max）｜Stage13 High｜Stage14 Max

---

## Stage 0 · 约束初始化 + 仓库骨架 ｜ Minimal
目标：AGENTS.md/HANDOFF.md/.gitignore/git 初始化；前后端骨架；docker-compose(留 CI/生产)
任务：AGENTS+HANDOFF；Vite(Vue3+TS+Element Plus+Pinia+Router)；Maven 多模块；actuator health；springdoc；两个 GitHub Actions workflow
验收：AGENTS 四段齐全；HANDOFF 14 阶段表；.gitignore 覆盖 env/target/node_modules；git 有初始 commit 且干净；
本机 MySQL 可连 + Redis ping=PONG；/actuator/health=UP；启动无 ERROR；前端显示健康；swagger 200；两个 workflow 文件

## Stage 1 · 数据库与 Flyway ｜ Max
目标：全部表结构 + 种子数据，Flyway 自动迁移
任务：加 flyway-core/flyway-mysql/mysql-connector-j/MyBatis-Plus(或JPA)；Flyway 配置；
V1 平台表(sys_* ~19 张，sys_audit_log RANGE 按月分区)、V2 流程表(wf_*)、V3 CRM 表(crm_*)、V4 种子(租户/超管/角色/菜单/权限/字典)
规范：InnoDB/utf8mb4_0900_ai_ci/bigint 雪花/必备审计字段/COMMENT/禁物理外键/金额 decimal(18,4)/时间 datetime(3)/单表索引≤6
验收：Flyway success + flyway_schema_history 无失败；SHOW TABLES 一致；关键表含 tenant_id+审计字段；
无物理外键；索引≤6；sys_audit_log 有 PARTITION BY RANGE；种子非空且权限码 模块:资源:动作；空库可重跑

## Stage 2 · 公共基础设施 ｜ High
目标：Result/PageResult/ErrorCode/BusinessException/全局异常；TenantContext+多租户拦截；
MetaObjectHandler 自动填充；逻辑删除/乐观锁/分页插件；@AuditLog AOP(脱敏,异步)；TraceIdFilter；Jackson 配置；springdoc；单测
验收：mvn test 全绿；异常/校验返回标准 Result；tenant_id 自动填；跨租户查询隔离；审计落库且脱敏；traceId 贯穿；文档分组+鉴权

## Stage 3 · 认证授权 ｜ High
目标：Spring Security 7 + JWT 双令牌
任务：SecurityConfig(无状态/放行登录验证码文档/方法级安全)；Access 30min + Refresh 7d(Redis 可吊销)；
登录+图形验证码；Refresh 轮换；登出黑名单；BCrypt+失败锁定+登录日志；UserPrincipal+JwtFilter；401/403 统一 JSON；
权限缓存；/auth/login|refresh|logout|captcha|me；集成测试
验收：captcha 有值；登录返回双令牌+用户+权限码；错密不泄露账号；连续错锁定；无 token=401 标准 JSON；带 token=200；
旧 Refresh 失效；登出后 401；集成测试全绿

## Stage 4 · RBAC/组织/菜单/数据权限 ｜ Max
目标：RBAC + 数据权限 + 动态菜单
任务：部门树(path 物化路径)；用户/角色 CRUD；菜单树+按钮权限点+角色分配；权限码 模块:资源:动作；
@DataScope(本人/本部门/本部门及下级/自定义/全部) AOP 注入查询条件；动态菜单按权限过滤；租户隔离校验；越权集成测试；权限矩阵文档
验收：两角色菜单不同；无权限接口 403；不同 dataScope 结果不同；跨租户 403/404；越权改被拒；新建角色默认最小；越权用例全绿

## Stage 5 · 前端骨架与权限接入 ｜ High
目标：可登录、动态路由、按钮级权限、统一请求层
任务：axios 封装(Result 解包/401 自动刷新重试/失败跳登录)；Pinia auth store(Access 仅内存)；
路由守卫+动态路由+404+meta 权限；v-auth/<Auth>；布局(多级菜单/顶栏/多标签页缓存/面包屑)；
登录页/工作台占位/403/404/500；暗黑/主题/i18n；请求层单测
验收：登录进工作台；换角色菜单不同；无权限按钮不显示；刷新保活；Access 过期自动刷新；Refresh 失效跳登录；校验一致；单测全绿

## Stage 6 · 后台管理页面与通用组件 ｜ Minimal
目标：管理后台可用
任务：SearchForm/ProTable(分页/排序/列设置/密度/批量)/编辑弹窗/字典选择/上传/权限选择树；
用户/部门/角色/菜单/字典/参数/审计/登录日志页；分页接后端；二次确认；表单校验一致；加载/空/错/骨架
验收：CRUD 可用；分页排序正确；批量二次确认；字典来自接口；改角色菜单重登生效；空/错状态；无权限按钮隐藏

## Stage 7 · 审计/文件/消息 ｜ High
目标：运营基础能力
任务：审计查询+导出；文件(MinIO 预签名/分片/断点续传/秒传 sha256/图片处理/下载签名/回收站)；
消息(模板/站内信已读/邮件短信通道抽象/WebSocket Redis Pub/Sub)；定时任务轻量调度；前端上传组件/消息铃铛/通知设置
验收：100MB+ 分片上传+续传+秒传；非法类型大小拒绝；签名短时效；站内信实时已读；WS 鉴权；定时任务可触发可重试；审计导出脱敏

## Stage 8 · 审批流引擎 ｜ Max
目标：可配置、可运行的审批流程引擎
任务：流程定义 JSON(节点/审批人规则/条件网关/结束)+版本；执行引擎(发起→任务→审批/驳回/转交/加签/撤回→条件流转→结束)；
审批人规则(指定人/角色/部门负责人/上级/表单字段)；会签与或签；超时提醒自动流转；businessKey 幂等；
领域事件；定义 CRUD/发布/发起/待办已办/审批动作/实例查询；前端待办/详情/流程设计器
验收：全流程无死锁；会签全过才前进；或签一人过；条件分支正确；转交加签撤回正确；幂等；并发乐观锁；超时触发；测试全绿；事件可达

## Stage 9 · 表单引擎 ｜ High
目标：JSON Schema 动态表单 + 与流程打通
任务：表单定义(字段类型/校验/联动/布局)+版本；渲染器(只读/编辑)；实例 JSON+关键字段冗余列；
与审批流节点绑定；设计器(Formily-Vue 或简化)；数据权限
验收：按 schema 正确渲染；前后端校验一致；请假表单绑定流程跑通；旧实例按旧版本渲染；冗余列可筛；越权被拒；设计器可存可发布

## Stage 10 · CRM 业务模块 ｜ High
目标：完整业务模块，验证平台可复用
任务：客户/联系人/商机/跟进 CRUD(数据权限+审计)；客户分配；跟进时间线；商机看板拖拽；
高级筛选；导入导出(EasyExcel 异步+进度+错误明细)；与审批流联动(合同/折扣)；前端页面/看板/详情；集成测试
验收：数据范围不同；审计记录；拖拽更新；导入成功+错误明细；异步导进度；审批流转；复用通用组件

## Stage 11 · 报表与数据看板 ｜ High
目标：可配置报表与可视化
任务：数据集(参数化 SQL/字段定义/行列权限)；ECharts 拖拽看板(指标卡/折线/柱状/饼图/表格)；
定时报表(订阅+邮件/站内信)；导出 Excel/PDF；走从库查询
验收：参数化 SQL 正确；注入被拦；行列权限不同；看板保存预览分享；定时通知；导出正确；走从库；超时保护

## Stage 12 · 搜索/开放平台/计费 ｜ High（计费 Max）
目标：扩展能力，可分子项分批
任务：A 统一搜索(MySQL→ES 同步+全局搜索)；B 开放平台(AppKey/Secret/OAuth2/Webhook/限流/文档)；
C 计费(套餐/订阅/用量/账单/发票/支付回调幂等，独立模块)；D 知识库(文档树/权限/全文搜索/版本)
验收：ES 有同步且搜索按权限过滤；AppKey 验签+限流；重复回调只记一次；伪造回调拒绝；金额 decimal 精确+审计；知识库越权不可见

## Stage 13 · 测试/CI/CD/可观测/部署 ｜ High
目标：达到可上线标准
任务：覆盖率≥70%；Testcontainers 集成测试；Playwright E2E 主流程；CI(lint→单测→集成→镜像→安全扫描)；
CD(compose 生产模板，可选 K8s)；(Actuator+Micrometer+Prometheus+OTel+结构化日志+Grafana+告警)；Sentry/Web Vitals；
Nginx(HTTPS/gzip/缓存/SPA 回退/反代)；上线清单(Flyway/备份/回滚/灰度)
验收：覆盖率达标；集成与 E2E 通过；CI 全绿+镜像；一键部署；监控指标与看板；traceId 贯穿；告警触发；回滚演练成功

## Stage 14 · 性能与安全加固 ｜ Max
目标：压测达标、安全可过等保
任务：k6/JMeter 压测；EXPLAIN 优化慢 SQL+索引；多级缓存；虚拟线程/线程池调优；前端首屏优化；
缓存击穿/穿透/雪崩；安全专项(SQL 注入/XSS/CSRF/越权/敏感字段加密脱敏/CSP/限流/依赖扫描)；
数据保护(注销销毁/导出审计/日志留存)；基线报告
验收：压测达标；慢 SQL 已处理；走索引；缓存防护；注入类全拦；越权全绿；敏感字段加密脱敏；
无高危依赖；报告清晰；Lighthouse LCP/INP/CLS 达标

---

## 门禁规则
- 关键项（越权、上传、流程死锁、安全、幂等）任一失败 = FAIL，修到全绿才进下一阶段
- 样式/文案类失败记 backlog，可带病前进
- 连续两次 FAIL → 强度升到 Max；仍不行 → 换更强模型
- 每阶段 PASS 后：更新 HANDOFF.md 进度 + git commit + 合并 main + tag stage-N-done
