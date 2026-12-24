# Stage 8 API E2E summary

PASS [setup] workflow:* 14 个 V4 权限码可查询
PASS [setup] E2E 角色获得全部 workflow:* 权限
PASS [setup] 创建并登录 3 个审批用户（a/b/c）
PASS [extra] 创建流程定义得到 DRAFT v1
PASS [extra] DRAFT 可编辑
PASS [extra] publish 后 ACTIVE
PASS [extra] 发布后不可修改（400，不可变）
PASS [extra] 同 defKey 自动创建 v2 DRAFT
PASS [extra] 发布 v2 后旧 ACTIVE 变 ARCHIVED 且同 key 只有一个 ACTIVE
PASS [extra] 停用 ACTIVE 定义 → ARCHIVED
PASS [extra] 停用后无 ACTIVE 定义，发起被拒（400）
PASS [extra] 含环 DAG 被拒绝（“环”）
PASS [extra] 缺少 START 被拒绝
PASS [extra] 条件网关缺少默认边被拒绝
PASS [extra] 非法 condition 表达式被拒绝（自研 DSL 校验）
PASS [1] 发起成功：RUNNING，当前节点 review，生成 a/b 两个会签任务
PASS [1] 会签第一人通过：仍 RUNNING（approveCount=1/2），不前进
PASS [1] 会签第二人通过：进入条件网关并按 $amount>=1000 走 finance 分支
PASS [1] 财务通过 → END → 实例 APPROVED（无死锁）
PASS [2] 驳回前：a 已通过但会签未满，实例仍 RUNNING
PASS [2] b 驳回（默认 TO_STARTER）→ 实例 REJECTED、节点 REJECTED、任务无 PENDING
PASS [2] 驳回记录与 APPROVE 记录均保留
PASS [3] 或签 a 一人通过 → 实例 APPROVED、b 任务 CANCELED、只推进一次
PASS [4] formData.amount=5000 → 网关命中 finance 分支并创建财务待办
PASS [4] variables.amount=100 → 默认边 → END，实例直接 APPROVED，无 finance 节点
PASS [5] 转交：a 任务 TRANSFERRED、c 生成 TRANSFER 待办、节点仍 RUNNING、记录含 TRANSFER
PASS [5] 转交后的 c 审批通过：只记 1 个会签通过，节点仍 RUNNING
PASS [5] b 通过后转交场景会签完成 → APPROVED
PASS [5] 后加签：a 任务视为 APPROVED，b 新增 ADD_SIGN 待办，requiredCount=2/approveCount=1，仍 RUNNING
PASS [5] 被加签人 b 通过后节点才完成 → APPROVED
PASS [5] 非发起人撤回被拒（403 “只有发起人”）
PASS [5] 发起人（admin）撤回：实例 CANCELED，待办任务全部 CANCELED，节点 CANCELED
PASS [5] 实例级撤回入口同样生效（CANCELED）
PASS [6] 第一次发起成功（RUNNING）
PASS [6] 同 (defKey, businessKey) 第二次被拒（400，幂等拒绝）
PASS [6] 列表仅存在 1 个该 businessKey 的实例
PASS [7] 两个并发审批请求恰好 1 个 200、1 个 400（实例锁 + 条件更新）
PASS [7] 实例 APPROVED，仅 1 条 APPROVE 记录，1 个任务 APPROVED/1 个 CANCELED，无 PENDING，end 节点仅 1 个
PASS [8] V8 种子任务 workflow.timeout.scan 存在（复用 JobScheduler）
PASS [8] 执行 workflow.timeout.scan job：job 执行成功
PASS [8] REMIND：节点超时后发送提醒（remindedAt 非空），实例仍 RUNNING，待办仍 PENDING
PASS [8] 审批人 a 收到站内信超时提醒（title 审批超时提醒）
PASS [8] 再次扫描不重复提醒（remindedAt 防重）
PASS [8] AUTO_APPROVE：实例在超时后自动 APPROVED，节点 APPROVED，任务 CANCELED，记录 TIMEOUT_APPROVE
PASS [extra] 实例列表按 defKey/status/keyword/mine 过滤
PASS [extra] a 的待办列表包含该任务，带实例标题/处理人/到期信息字段
PASS [extra] GET /workflow/tasks/counts 返回 todo/done 数字
PASS [extra] a 通过后任务出现在已办（APPROVED）
PASS [extra] 计数 done 增加
PASS [9] 后端全量门禁 89 tests 通过（阶段结束时复核）
PASS [9] 前端单测 63 tests 通过（阶段结束时复核）
PASS [10] 业务日志监听器（@TransactionalEventListener AFTER_COMMIT）收到领域事件：12 类关键事件齐全
