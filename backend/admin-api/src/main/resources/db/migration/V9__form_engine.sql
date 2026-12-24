-- Stage 9: form engine.
-- V1-V8 are frozen. This migration adds form instances + their indexable field values,
-- links workflow instances to an immutable form version, adds the "one ACTIVE per formKey"
-- guard and the new capability permissions/menu/dictionary seeds.

ALTER TABLE `wf_form_def`
  ADD COLUMN `active_key` VARCHAR(64) NULL COMMENT '仅 ACTIVE 版本为 form_key，其余 NULL（唯一索引保证同 key 单 ACTIVE）' AFTER `status`,
  ADD UNIQUE KEY `uk_wf_form_active` (`tenant_id`, `active_key`);

ALTER TABLE `wf_instance`
  ADD COLUMN `form_key` VARCHAR(64) NULL COMMENT '绑定的表单定义 key（未绑定表单时为 NULL）' AFTER `variables_json`,
  ADD COLUMN `form_version` INT NULL COMMENT '发起时记录的表单版本（历史实例始终按该版本 schema 渲染）' AFTER `form_key`,
  ADD COLUMN `form_instance_id` BIGINT NULL COMMENT '关联 form_instance.id' AFTER `form_version`,
  ADD KEY `idx_wf_instance_form` (`tenant_id`, `form_key`, `form_version`);

CREATE TABLE `form_instance` (
  `id` BIGINT NOT NULL COMMENT '主键ID（雪花）',
  `tenant_id` BIGINT NOT NULL DEFAULT 0 COMMENT '租户ID',
  `form_key` VARCHAR(64) NOT NULL COMMENT '表单定义 key',
  `form_name` VARCHAR(128) NOT NULL COMMENT '表单名称快照（创建时）',
  `form_version` INT NOT NULL COMMENT '表单版本（引用不可变版本）',
  `business_key` VARCHAR(128) NOT NULL COMMENT '业务键（与流程实例对应）',
  `data_json` LONGTEXT NOT NULL COMMENT '表单数据 JSON（已按该版本 schema 规范化）',
  `status` VARCHAR(16) NOT NULL DEFAULT 'SUBMITTED' COMMENT '状态：SUBMITTED 已提交',
  `wf_instance_id` BIGINT NULL COMMENT '关联流程实例 wf_instance.id',
  `created_by` BIGINT NOT NULL DEFAULT 0 COMMENT '创建人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_by` BIGINT NOT NULL DEFAULT 0 COMMENT '更新人ID',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  `deleted` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除，1 已删除',
  `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  PRIMARY KEY (`id`),
  KEY `idx_form_instance_key` (`tenant_id`, `form_key`, `form_version`, `created_at`),
  KEY `idx_form_instance_business` (`tenant_id`, `form_key`, `business_key`),
  KEY `idx_form_instance_wf` (`tenant_id`, `wf_instance_id`),
  KEY `idx_form_instance_creator` (`tenant_id`, `created_by`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='表单实例表';

CREATE TABLE `form_instance_field` (
  `id` BIGINT NOT NULL COMMENT '主键ID（雪花）',
  `tenant_id` BIGINT NOT NULL DEFAULT 0 COMMENT '租户ID',
  `instance_id` BIGINT NOT NULL COMMENT '表单实例ID（form_instance.id）',
  `field_key` VARCHAR(64) NOT NULL COMMENT '可索引字段 key',
  `value_text` VARCHAR(1000) NULL COMMENT '文本型值（文本/选项/多选/级联/开关等）',
  `value_number` DECIMAL(38,10) NULL COMMENT '数值型值',
  `value_date` DATETIME(3) NULL COMMENT '日期型值（DATE / DATE_RANGE 的起始日）',
  `created_by` BIGINT NOT NULL DEFAULT 0 COMMENT '创建人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_by` BIGINT NOT NULL DEFAULT 0 COMMENT '更新人ID',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  `deleted` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除，1 已删除',
  `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_form_field_instance_key` (`tenant_id`, `instance_id`, `field_key`),
  KEY `idx_form_field_text` (`tenant_id`, `field_key`, `value_text`(191)),
  KEY `idx_form_field_number` (`tenant_id`, `field_key`, `value_number`),
  KEY `idx_form_field_date` (`tenant_id`, `field_key`, `value_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='表单实例可索引字段值表';

-- New capability permissions. The five V4 form:definition:* codes stay unchanged.
INSERT INTO `sys_permission` (`id`, `tenant_id`, `permission_code`, `permission_name`, `module`, `resource`, `action`, `description`, `status`) VALUES
(5126, 1, 'form:instance:list', '表单实例查看', 'form', 'instance', 'list', NULL, 1),
(5127, 1, 'form:instance:detail', '表单实例详情', 'form', 'instance', 'detail', NULL, 1),
(5128, 1, 'workflow:task:editform', '待办任务-修改表单', 'workflow', 'task', 'editform', NULL, 1);

INSERT INTO `sys_menu` (`id`, `tenant_id`, `parent_id`, `menu_name`, `menu_type`, `route_path`, `component_path`, `redirect`, `icon`, `permission_code`, `sort_no`, `visible`, `status`) VALUES
(1132, 1, 1075, '表单实例', 'C', '/form/instance', 'form/instance/index', NULL, 'Tickets', 'form:instance:list', 20, 1, 1),
(1133, 1, 1132, '详情', 'F', NULL, NULL, NULL, NULL, 'form:instance:detail', 10, 0, 1),
(1134, 1, 1069, '修改表单', 'F', NULL, NULL, NULL, NULL, 'workflow:task:editform', 60, 0, 1);

INSERT INTO `sys_role_permission` (`id`, `tenant_id`, `role_id`, `permission_id`) VALUES
(126, 1, 1, 5126),
(127, 1, 1, 5127),
(128, 1, 1, 5128);

INSERT INTO `sys_role_menu` (`id`, `tenant_id`, `role_id`, `menu_id`) VALUES
(132, 1, 1, 1132),
(133, 1, 1, 1133),
(134, 1, 1, 1134);

INSERT INTO `sys_dict_type` (`id`, `tenant_id`, `dict_name`, `dict_type`, `status`, `remark`) VALUES
(15, 1, '表单实例状态', 'form_instance_status', 1, 'Stage 9 字典种子');

INSERT INTO `sys_dict_data` (`id`, `tenant_id`, `dict_type`, `dict_label`, `dict_value`, `css_class`, `list_class`, `is_default`, `sort_no`, `status`, `remark`) VALUES
(46, 1, 'form_instance_status', '已提交', 'SUBMITTED', 'primary', NULL, 1, 10, 1, NULL);
