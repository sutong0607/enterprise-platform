# HANDOFF · Enterprise Platform

> 项目一句话：Enterprise Platform 是一个多租户运营管理平台，用模块化单体承载 IAM、租户、组织、权限、审计、文件、消息、工作流、表单与 CRM 等企业运营能力。
>
> 最后更新：2026-12-23（Asia/Shanghai）
> 当前阶段：阶段 0-A · 约束与仓库初始化（完成后进入 Stage 0）

## 14 阶段进度表

> 状态图例：⬜ 未开始 / 🟨 进行中 / ✅ 已完成。当前全部 ⬜。
> Stage 1–13 的正式名称尚未下发，暂记为「待阶段任务单确认」，不臆造范围；阶段 0-A 是进入 Stage 0 前的仓库初始化，单独记录，不计入这 14 个阶段。

| 阶段 | 主题 | 进度 |
| --- | --- | --- |
| Stage 0 | 仓库与骨架 | ⬜ |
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

## 下一步：Stage 0

1. 按 AGENTS.md 工作方式，先复述 Stage 0 理解并给出 ≤10 步计划，等确认后再写代码。
2. 确认 `git status` 干净并使用 `stage-0` 分支；按 AGENTS.md 的技术栈和目录约定推进 Stage 0（仓库与骨架），不写业务逻辑。
3. 阶段验收 PASS 后，按 Git 规则提交并更新本进度表。

## 阶段 0-A 交付记录

- `AGENTS.md`：已按任务原文写入（技术栈、目录约定、编码规范、工作方式、Git 规则）。
- `HANDOFF.md`：本文件，含项目一句话、14 阶段进度表（全部 ⬜）、技术栈、下一步 Stage 0。
- `.gitignore`：忽略 `target/`、`node_modules/`、`dist/`、`.env` / `.env.*`（保留 `.env.example`）、`.idea/`、`.DS_Store`、`*.log` 等。
- Git：`git init -b main`，首次提交 `chore(stage0): init repo, AGENTS.md, HANDOFF.md`（提交 `.gitignore`、`.env.example`、`docs/STATE.md`），随后建立 `stage-0` 分支。

## 待确认事项（进入 Stage 0 前）

- 上一条任务进行中已在工作区生成过一版骨架草稿（backend/、frontend/、docker-compose.yml；Spring Boot 3.5.16、Vue Router 5.7.6 等），与本次 AGENTS.md 指定的 Spring Boot 4.0.x、Vue Router 4 等不一致。0-A 未修改这些文件，也未继续写业务代码；它们未包含在 0-A 的提交中，已用 `git stash` 保存为 `stash@{0}`（`pre-0A Stage 0 skeleton draft (stack differs from AGENTS.md)`），工作区保持干净。Stage 0 开始前需确认如何对齐（恢复草稿后修改，或丢弃重做）。
