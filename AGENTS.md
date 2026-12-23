# AGENTS.md · Enterprise Platform（多租户运营管理平台）

## 技术栈（不得擅自替换）
前端：Vue 3.5 + TS + Vite + Pinia + Vue Router 4 + Element Plus
     + TanStack Query(Vue) + VueUse + axios + ECharts
后端：JDK 21 + Spring Boot 4.0.x + Spring Security 7 + MyBatis-Plus
     + MySQL 8.4 LTS + Redis 7 + Flyway + springdoc-openapi + MapStruct + Lombok
部署：Docker Compose → 可选 K8s；CI 用 GitHub Actions

## 目录约定
backend/{common,module-iam,module-tenant,module-org,module-permission,module-audit,
module-file,module-message,module-workflow,module-form,module-crm,admin-api}
frontend/src/{api,components,layouts,router,stores,views,directives,hooks,utils,types}

## 架构与编码规范
- 模块化单体；模块间只通过 service 接口调用，禁止跨模块查表
- 统一返回 Result{code,message,data,traceId}；分页 PageResult<T>
- 业务表必备 tenant_id, created_by, created_at, updated_by, updated_at, deleted, version
- 禁止物理外键；禁止 select *；索引 idx_/uk_，单表 ≤ 6
- 权限码 模块:资源:动作；权限三层 @PreAuthorize + @DataScope + 前端 v-auth
- 数据库变更一律 Flyway（V{n}__desc.sql）；禁止手改库
- 金额 decimal(18,4)；时间 datetime(3)；禁止 float
- 日志脱敏；后端必须校验租户归属与数据范围
- 异常：BusinessException(ErrorCode) → 全局处理器统一转 Result
- 接口写 OpenAPI 注解；DTO 用 Jakarta Validation

## 工作方式（必须遵守）
1. 先复述理解 + 给计划（≤10 步）→ 等我确认 → 再写代码
2. 一次只做一个阶段；不顺手改无关代码
3. 新建/修改文件前先列文件清单
4. 写完自检：能否编译？是否有测试？是否符合规范？
5. 不确定先问，不臆造字段或接口
6. 阶段结束：跑验收清单；PASS 后更新 HANDOFF.md 进度
7. 每个新会话开始：先读 HANDOFF.md 与 docs/STAGES.md，确认当前 Stage 与下一步再动手；
   不要跳阶段；阶段结束按 STAGES.md 的验收清单自检并更新 HANDOFF.md。

## Git 规则
- 阶段开始：确认 git status 干净，创建分支 stage-N
- 阶段结束 PASS 后：commit（Conventional Commits）→ 合并 main → tag stage-N-done
- 严禁提交 .env / 密钥 / target / node_modules
- 大改动前先 git tag 存档
