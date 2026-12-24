-- Stage 8: approval workflow engine.
-- V1-V7 are frozen. This migration adds the execution-state tables/columns, the unique
-- business-key guard and the timeout scan seed. Existing workflow:* permissions and menus
-- from V4 are reused unchanged.

ALTER TABLE `wf_def`
  ADD COLUMN `active_key` VARCHAR(64) NULL COMMENT '仅 ACTIVE 版本为 def_key，其余 NULL（唯一索引保证同 key 单 ACTIVE）' AFTER `status`,
  ADD UNIQUE KEY `uk_wf_def_active` (`tenant_id`, `active_key`);

CREATE TABLE `wf_node_exec` (
  `id` BIGINT NOT NULL COMMENT '主键ID（雪花）',
  `tenant_id` BIGINT NOT NULL DEFAULT 0 COMMENT '租户ID',
  `instance_id` BIGINT NOT NULL COMMENT '流程实例ID',
  `node_key` VARCHAR(64) NOT NULL COMMENT '节点标识',
  `node_name` VARCHAR(128) NOT NULL COMMENT '节点名称',
  `node_type` VARCHAR(16) NOT NULL COMMENT '节点类型：START/APPROVAL/CONDITION/END',
  `visit_no` INT NOT NULL DEFAULT 1 COMMENT '同一实例同一节点的访问序号（驳回到上一节点时递增）',
  `status` VARCHAR(16) NOT NULL DEFAULT 'RUNNING' COMMENT '节点状态：RUNNING/APPROVED/REJECTED/CANCELED',
  `approve_mode` VARCHAR(16) NULL COMMENT '审批方式：ALL 会签，ANY 或签',
  `required_count` INT NOT NULL DEFAULT 0 COMMENT '需要通过的审批人数（会签为候选人数，后加签递增）',
  `approve_count` INT NOT NULL DEFAULT 0 COMMENT '已通过的审批人数',
  `entered_at` DATETIME(3) NOT NULL COMMENT '进入时间',
  `finished_at` DATETIME(3) NULL COMMENT '完成时间',
  `due_at` DATETIME(3) NULL COMMENT '超时时间',
  `timeout_action` VARCHAR(16) NULL COMMENT '超时动作：REMIND / AUTO_APPROVE',
  `reminded_at` DATETIME(3) NULL COMMENT '已发送超时提醒的时间',
  `timeout_at` DATETIME(3) NULL COMMENT '已执行超时自动通过的时间',
  `branch_target` VARCHAR(64) NULL COMMENT '条件网关命中的目标节点',
  `created_by` BIGINT NOT NULL DEFAULT 0 COMMENT '创建人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_by` BIGINT NOT NULL DEFAULT 0 COMMENT '更新人ID',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  `deleted` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除，1 已删除',
  `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_wf_node_visit` (`tenant_id`, `instance_id`, `node_key`, `visit_no`),
  KEY `idx_wf_node_instance` (`tenant_id`, `instance_id`),
  KEY `idx_wf_node_due` (`tenant_id`, `status`, `due_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='流程节点执行状态表';

ALTER TABLE `wf_task`
  ADD COLUMN `node_exec_id` BIGINT NOT NULL DEFAULT 0 COMMENT '节点执行ID（wf_node_exec.id）' AFTER `instance_id`,
  ADD KEY `idx_wf_task_node_exec` (`tenant_id`, `node_exec_id`, `status`);

ALTER TABLE `wf_instance`
  ADD UNIQUE KEY `uk_wf_instance_key_business` (`tenant_id`, `def_key`, `business_key`);

INSERT INTO `sys_job` (`id`, `tenant_id`, `job_name`, `job_group`, `invoke_target`, `cron_expression`, `misfire_policy`, `concurrent_flag`, `status`, `retry_count`, `retry_interval_seconds`, `remark`) VALUES
(3, 1, '流程超时扫描', 'DEFAULT', 'workflow.timeout.scan', '0 * * * * *', 'DEFAULT', 1, 1, 0, 0, 'Stage 8 种子任务：每分钟扫描超时审批节点');

INSERT INTO `sys_dict_type` (`id`, `tenant_id`, `dict_name`, `dict_type`, `status`, `remark`) VALUES
(14, 1, '审批任务状态', 'workflow_task_status', 1, 'Stage 8 字典种子');

INSERT INTO `sys_dict_data` (`id`, `tenant_id`, `dict_type`, `dict_label`, `dict_value`, `css_class`, `list_class`, `is_default`, `sort_no`, `status`, `remark`) VALUES
(41, 1, 'workflow_task_status', '待处理', 'PENDING', 'primary', NULL, 1, 10, 1, NULL),
(42, 1, 'workflow_task_status', '已通过', 'APPROVED', 'success', NULL, 0, 20, 1, NULL),
(43, 1, 'workflow_task_status', '已驳回', 'REJECTED', 'danger', NULL, 0, 30, 1, NULL),
(44, 1, 'workflow_task_status', '已转交', 'TRANSFERRED', 'warning', NULL, 0, 40, 1, NULL),
(45, 1, 'workflow_task_status', '已取消', 'CANCELED', 'info', NULL, 0, 50, 1, NULL);
