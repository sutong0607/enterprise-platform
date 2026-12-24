-- Stage 10 CRM business module.
-- Extends the V3/V5 CRM tables (never edits V1-V9) with opportunity department scope,
-- contract/discount approval columns, transfer history, stage log, approval records and
-- a unified async job table for customer import/export with per-row error details.

ALTER TABLE `crm_opportunity`
  ADD COLUMN `dept_id` BIGINT NOT NULL DEFAULT 0 COMMENT '数据归属部门ID' AFTER `owner_id`,
  ADD COLUMN `discount_rate` DECIMAL(5,2) NULL COMMENT '折扣率（百分比 0-100）' AFTER `next_follow_at`,
  ADD COLUMN `contract_no` VARCHAR(64) NULL COMMENT '合同编号' AFTER `discount_rate`,
  ADD COLUMN `contract_amount` DECIMAL(18,4) NULL COMMENT '合同金额' AFTER `contract_no`,
  ADD COLUMN `approval_status` VARCHAR(16) NULL COMMENT '最近一次审批状态' AFTER `contract_amount`,
  ADD COLUMN `approval_instance_id` BIGINT NULL COMMENT '最近一次审批流程实例ID' AFTER `approval_status`,
  ADD KEY `idx_opportunity_dept` (`tenant_id`, `dept_id`, `status`);

CREATE TABLE `crm_customer_transfer` (
  `id` BIGINT NOT NULL COMMENT '主键ID（雪花）',
  `tenant_id` BIGINT NOT NULL DEFAULT 0 COMMENT '租户ID',
  `customer_id` BIGINT NOT NULL COMMENT '客户ID',
  `transfer_type` VARCHAR(16) NOT NULL DEFAULT 'ASSIGN' COMMENT '操作类型：ASSIGN/TRANSFER',
  `from_owner_id` BIGINT NOT NULL DEFAULT 0 COMMENT '原负责人ID',
  `to_owner_id` BIGINT NOT NULL DEFAULT 0 COMMENT '新负责人ID',
  `from_dept_id` BIGINT NOT NULL DEFAULT 0 COMMENT '原归属部门ID',
  `to_dept_id` BIGINT NOT NULL DEFAULT 0 COMMENT '新归属部门ID',
  `reason` VARCHAR(255) NULL COMMENT '分配/转移原因',
  `created_by` BIGINT NOT NULL DEFAULT 0 COMMENT '创建人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_by` BIGINT NOT NULL DEFAULT 0 COMMENT '更新人ID',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  `deleted` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除，1 已删除',
  `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  PRIMARY KEY (`id`),
  KEY `idx_transfer_customer` (`tenant_id`, `customer_id`, `created_at`),
  KEY `idx_transfer_to_owner` (`tenant_id`, `to_owner_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='CRM 客户分配/转移历史';

CREATE TABLE `crm_opportunity_stage_log` (
  `id` BIGINT NOT NULL COMMENT '主键ID（雪花）',
  `tenant_id` BIGINT NOT NULL DEFAULT 0 COMMENT '租户ID',
  `opportunity_id` BIGINT NOT NULL COMMENT '商机ID',
  `from_stage` VARCHAR(32) NULL COMMENT '原阶段',
  `to_stage` VARCHAR(32) NOT NULL COMMENT '新阶段',
  `from_status` VARCHAR(16) NULL COMMENT '原状态',
  `to_status` VARCHAR(16) NOT NULL COMMENT '新状态',
  `remark` VARCHAR(255) NULL COMMENT '流转说明',
  `operator_id` BIGINT NOT NULL DEFAULT 0 COMMENT '操作人ID',
  `created_by` BIGINT NOT NULL DEFAULT 0 COMMENT '创建人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_by` BIGINT NOT NULL DEFAULT 0 COMMENT '更新人ID',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  `deleted` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除，1 已删除',
  `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  PRIMARY KEY (`id`),
  KEY `idx_stage_log_opportunity` (`tenant_id`, `opportunity_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='CRM 商机阶段流转记录';

CREATE TABLE `crm_opportunity_approval` (
  `id` BIGINT NOT NULL COMMENT '主键ID（雪花）',
  `tenant_id` BIGINT NOT NULL DEFAULT 0 COMMENT '租户ID',
  `opportunity_id` BIGINT NOT NULL COMMENT '商机ID',
  `instance_id` BIGINT NOT NULL COMMENT '工作流实例ID',
  `def_key` VARCHAR(64) NOT NULL COMMENT '流程定义KEY',
  `form_key` VARCHAR(64) NULL COMMENT '绑定表单KEY',
  `business_key` VARCHAR(128) NOT NULL COMMENT '工作流业务键',
  `discount_rate` DECIMAL(5,2) NULL COMMENT '申请折扣率（百分比）',
  `contract_no` VARCHAR(64) NULL COMMENT '合同编号',
  `contract_amount` DECIMAL(18,4) NULL COMMENT '合同金额',
  `status` VARCHAR(16) NOT NULL DEFAULT 'RUNNING' COMMENT '审批状态：RUNNING/APPROVED/REJECTED/CANCELED',
  `remark` VARCHAR(500) NULL COMMENT '申请说明',
  `created_by` BIGINT NOT NULL DEFAULT 0 COMMENT '创建人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_by` BIGINT NOT NULL DEFAULT 0 COMMENT '更新人ID',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  `deleted` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除，1 已删除',
  `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_opp_approval_instance` (`tenant_id`, `instance_id`),
  KEY `idx_opp_approval_opportunity` (`tenant_id`, `opportunity_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='CRM 商机合同/折扣审批记录';

CREATE TABLE `crm_async_job` (
  `id` BIGINT NOT NULL COMMENT '主键ID（雪花）',
  `tenant_id` BIGINT NOT NULL DEFAULT 0 COMMENT '租户ID',
  `job_type` VARCHAR(32) NOT NULL COMMENT '任务类型：CUSTOMER_IMPORT/CUSTOMER_EXPORT',
  `status` VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT '状态：PENDING/RUNNING/SUCCESS/FAILED',
  `file_name` VARCHAR(255) NULL COMMENT '原始文件名',
  `result_file_name` VARCHAR(255) NULL COMMENT '结果文件名',
  `total_rows` INT NOT NULL DEFAULT 0 COMMENT '总行数',
  `processed_rows` INT NOT NULL DEFAULT 0 COMMENT '已处理行数',
  `success_rows` INT NOT NULL DEFAULT 0 COMMENT '成功行数',
  `failed_rows` INT NOT NULL DEFAULT 0 COMMENT '失败行数',
  `params_json` TEXT NULL COMMENT '查询条件/参数JSON',
  `error_message` VARCHAR(1000) NULL COMMENT '任务级错误信息',
  `file_data` LONGBLOB NULL COMMENT '导入源文件或导出结果文件',
  `created_by` BIGINT NOT NULL DEFAULT 0 COMMENT '创建人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_by` BIGINT NOT NULL DEFAULT 0 COMMENT '更新人ID',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  `deleted` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除，1 已删除',
  `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  PRIMARY KEY (`id`),
  KEY `idx_async_job_type` (`tenant_id`, `job_type`, `created_at`),
  KEY `idx_async_job_status` (`tenant_id`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='CRM 异步导入导出任务';

CREATE TABLE `crm_import_error` (
  `id` BIGINT NOT NULL COMMENT '主键ID（雪花）',
  `tenant_id` BIGINT NOT NULL DEFAULT 0 COMMENT '租户ID',
  `job_id` BIGINT NOT NULL COMMENT '导入任务ID',
  `row_no` INT NOT NULL COMMENT 'Excel 行号（含表头，从 1 开始）',
  `field_name` VARCHAR(64) NULL COMMENT '出错字段',
  `message` VARCHAR(500) NOT NULL COMMENT '错误说明',
  `raw_row` VARCHAR(1000) NULL COMMENT '原始行摘要',
  `created_by` BIGINT NOT NULL DEFAULT 0 COMMENT '创建人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_by` BIGINT NOT NULL DEFAULT 0 COMMENT '更新人ID',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  `deleted` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除，1 已删除',
  `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  PRIMARY KEY (`id`),
  KEY `idx_import_error_job` (`tenant_id`, `job_id`, `row_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='CRM 客户导入逐行错误明细';

-- Stage 10 capability permissions (the 18 V4 crm:* codes stay unchanged).
INSERT INTO `sys_permission` (`id`, `tenant_id`, `permission_code`, `permission_name`, `module`, `resource`, `action`, `description`, `status`) VALUES
(5129, 1, 'crm:customer:import', '客户管理-导入', 'crm', 'customer', 'import', NULL, 1),
(5130, 1, 'crm:customer:transfer', '客户管理-转移', 'crm', 'customer', 'transfer', NULL, 1),
(5131, 1, 'crm:opportunity:stage', '商机管理-阶段流转', 'crm', 'opportunity', 'stage', NULL, 1),
(5132, 1, 'crm:opportunity:approval', '商机管理-发起审批', 'crm', 'opportunity', 'approval', NULL, 1);

INSERT INTO `sys_menu` (`id`, `tenant_id`, `parent_id`, `menu_name`, `menu_type`, `route_path`, `component_path`, `redirect`, `icon`, `permission_code`, `sort_no`, `visible`, `status`) VALUES
(1135, 1, 1081, '商机看板', 'C', '/crm/opportunity-board', 'crm/opportunity/board', NULL, 'DataBoard', 'crm:opportunity:list', 50, 1, 1),
(1136, 1, 1081, '任务中心', 'C', '/crm/job', 'crm/job/index', NULL, 'UploadFilled', 'crm:customer:list', 60, 1, 1),
(1137, 1, 1082, '导入', 'F', NULL, NULL, NULL, NULL, 'crm:customer:import', 60, 0, 1),
(1138, 1, 1082, '转移', 'F', NULL, NULL, NULL, NULL, 'crm:customer:transfer', 70, 0, 1),
(1139, 1, 1092, '阶段流转', 'F', NULL, NULL, NULL, NULL, 'crm:opportunity:stage', 60, 0, 1),
(1140, 1, 1092, '发起审批', 'F', NULL, NULL, NULL, NULL, 'crm:opportunity:approval', 70, 0, 1);

INSERT INTO `sys_role_permission` (`id`, `tenant_id`, `role_id`, `permission_id`) VALUES
(129, 1, 1, 5129),
(130, 1, 1, 5130),
(131, 1, 1, 5131),
(132, 1, 1, 5132);

INSERT INTO `sys_role_menu` (`id`, `tenant_id`, `role_id`, `menu_id`) VALUES
(135, 1, 1, 1135),
(136, 1, 1, 1136),
(137, 1, 1, 1137),
(138, 1, 1, 1138),
(139, 1, 1, 1139),
(140, 1, 1, 1140);

INSERT INTO `sys_dict_type` (`id`, `tenant_id`, `dict_name`, `dict_type`, `status`, `remark`) VALUES
(16, 1, '客户类型', 'crm_customer_type', 1, 'Stage 10 字典种子'),
(17, 1, '客户来源', 'crm_customer_source', 1, 'Stage 10 字典种子'),
(18, 1, '跟进方式', 'crm_follow_type', 1, 'Stage 10 字典种子'),
(19, 1, 'CRM 任务状态', 'crm_job_status', 1, 'Stage 10 字典种子'),
(20, 1, '客户状态', 'crm_customer_status', 1, 'Stage 10 字典种子'),
(21, 1, '商机状态', 'crm_opportunity_status', 1, 'Stage 10 字典种子');

INSERT INTO `sys_dict_data` (`id`, `tenant_id`, `dict_type`, `dict_label`, `dict_value`, `css_class`, `list_class`, `is_default`, `sort_no`, `status`, `remark`) VALUES
(47, 1, 'crm_customer_type', '企业', '1', 'primary', NULL, 1, 10, 1, NULL),
(48, 1, 'crm_customer_type', '个人', '2', 'info', NULL, 0, 20, 1, NULL),
(49, 1, 'crm_customer_source', '官网', 'WEB', 'primary', NULL, 1, 10, 1, NULL),
(50, 1, 'crm_customer_source', '转介绍', 'REFERRAL', 'success', NULL, 0, 20, 1, NULL),
(51, 1, 'crm_customer_source', '展会', 'EXHIBITION', 'warning', NULL, 0, 30, 1, NULL),
(52, 1, 'crm_customer_source', '电话', 'PHONE', 'info', NULL, 0, 40, 1, NULL),
(53, 1, 'crm_customer_source', '其他', 'OTHER', 'info', NULL, 0, 50, 1, NULL),
(54, 1, 'crm_follow_type', '电话', 'PHONE', 'primary', NULL, 1, 10, 1, NULL),
(55, 1, 'crm_follow_type', '微信', 'WECHAT', 'success', NULL, 0, 20, 1, NULL),
(56, 1, 'crm_follow_type', '邮件', 'EMAIL', 'info', NULL, 0, 30, 1, NULL),
(57, 1, 'crm_follow_type', '拜访', 'VISIT', 'warning', NULL, 0, 40, 1, NULL),
(58, 1, 'crm_follow_type', '其他', 'OTHER', 'info', NULL, 0, 50, 1, NULL),
(59, 1, 'crm_job_status', '等待中', 'PENDING', 'info', NULL, 1, 10, 1, NULL),
(60, 1, 'crm_job_status', '处理中', 'RUNNING', 'primary', NULL, 0, 20, 1, NULL),
(61, 1, 'crm_job_status', '已完成', 'SUCCESS', 'success', NULL, 0, 30, 1, NULL),
(62, 1, 'crm_job_status', '失败', 'FAILED', 'danger', NULL, 0, 40, 1, NULL),
(63, 1, 'crm_customer_status', '正常', '1', 'success', NULL, 1, 10, 1, NULL),
(64, 1, 'crm_customer_status', '停用', '0', 'danger', NULL, 0, 20, 1, NULL),
(65, 1, 'crm_opportunity_status', '进行中', 'OPEN', 'primary', NULL, 1, 10, 1, NULL),
(66, 1, 'crm_opportunity_status', '已赢单', 'WON', 'success', NULL, 0, 20, 1, NULL),
(67, 1, 'crm_opportunity_status', '已输单', 'LOST', 'danger', NULL, 0, 30, 1, NULL);
