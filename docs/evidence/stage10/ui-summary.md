# Stage 10 CRM UI smoke summary

RID 1LXANX · 27/27 checks

PASS 客户管理页面可达，ProTable 列表加载（含通用组件）
PASS UI 新增客户成功并出现在列表中（DictTag 显示级别/来源）
PASS API 回读 UI 创建的客户（level=A, source=WEB, email 保存）
PASS UI 分配客户成功：负责人/部门变更并写入转移历史
PASS 客户详情抽屉展示基本信息、联系人与分配历史
PASS 客户跟进时间线（倒序）显示新增跟进并包含跟进人
PASS 导入提交后跳转到任务中心并带 jobId
PASS 任务中心当前导入任务显示进度条/处理数/成功失败计数并完成
PASS 导入错误明细对话框显示行号/字段/错误说明/原始行
PASS UI 导出任务完成并触发 xlsx 下载
PASS 导出的 xlsx 含表头与 UI 创建/导入的客户
PASS UI 新建商机成功并出现在列表（默认 LEAD / 10%）
PASS API 回读 UI 创建商机（amount 12000, owner 默认客户负责人）
PASS 看板 6 个阶段列、按阶段展示商机卡片与金额/数量合计
PASS 看板 HTML5 拖拽卡片 LEAD→QUALIFIED 触发阶段流转（winRate 30）
PASS 继续拖拽 QUALIFIED→WON 同步 status=WON / winRate=100，并写入阶段日志
PASS 商机列表可按关键字筛选（含待审批商机）
PASS UI 发起合同/折扣审批成功：审批 RUNNING + 绑定表单校验 + FORM_FIELD 审批人
PASS API 审批通过后 CRM 审批状态回写 APPROVED
PASS 刷新列表后可看到审批状态“已通过”标签
PASS 商机详情抽屉显示阶段流转日志与审批记录
PASS 商机详情显示阶段日志（线索→需求确认→赢单）
PASS 联系人页可加载并通过 UI 新增联系人（挂客户，DictTag 性别）
PASS 跟进记录页可按关键字筛选并显示 DictTag 方式/时间
PASS 任务中心页展示导入/导出任务列表（类型、状态、进度、成功/失败）
PASS 全程 0 个页面 JS 异常（pageerror）
PASS 全程 0 个 5xx 响应

Screenshots: 01-crm-customer-list.png, 02-crm-customer-create-dialog.png, 04-crm-customer-assign-dialog.png, 03-crm-customer-detail-timeline.png, 05-crm-import-dialog.png, 06-crm-job-progress.png, 07-crm-import-errors.png, 10-crm-opportunity-create.png, 09-crm-opportunity-list.png, 11-crm-board-before-drag.png, 12-crm-board-after-drag.png, 13-crm-board-won.png, 14-crm-approval-dialog.png, 15-crm-approval-approved.png, 16-crm-opportunity-detail.png, 08-crm-contact-list.png, 17-crm-followup-list.png, 18-crm-job-center.png
