-- Stage 11 report & dashboards.
-- New report tables (datasets, row/column access rules, dashboards/widgets, subscriptions/snapshots)
-- and the V11 capability permission points. V1-V10 stay untouched.

CREATE TABLE `report_dataset` (
  `id` BIGINT NOT NULL COMMENT '主键ID（雪花）',
  `tenant_id` BIGINT NOT NULL DEFAULT 0 COMMENT '租户ID',
  `dataset_name` VARCHAR(128) NOT NULL COMMENT '数据集名称',
  `description` VARCHAR(500) NULL COMMENT '说明',
  `sql_template` TEXT NOT NULL COMMENT '只读 SELECT 模板（:name 占位符绑定，禁止拼接）',
  `params_json` TEXT NULL COMMENT '参数定义 JSON：[{name,label,type,defaultValue,required}]',
  `fields_json` TEXT NULL COMMENT '字段定义 JSON：[{name,label,type}]',
  `timeout_seconds` INT NOT NULL DEFAULT 15 COMMENT '语句超时秒数',
  `max_rows` INT NOT NULL DEFAULT 1000 COMMENT '返回行数上限',
  `cache_seconds` INT NOT NULL DEFAULT 0 COMMENT '结果缓存秒数（0 不缓存）',
  `created_by` BIGINT NOT NULL DEFAULT 0 COMMENT '创建人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_by` BIGINT NOT NULL DEFAULT 0 COMMENT '更新人ID',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  `deleted` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除，1 已删除',
  `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  PRIMARY KEY (`id`),
  KEY `idx_report_dataset_name` (`tenant_id`, `dataset_name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='报表数据集';

CREATE TABLE `report_access_rule` (
  `id` BIGINT NOT NULL COMMENT '主键ID（雪花）',
  `tenant_id` BIGINT NOT NULL DEFAULT 0 COMMENT '租户ID',
  `dataset_id` BIGINT NOT NULL COMMENT '数据集ID',
  `role_id` BIGINT NOT NULL COMMENT '角色ID',
  `rule_type` VARCHAR(16) NOT NULL DEFAULT 'ALL' COMMENT '行过滤类型：ALL/SELF/DEPT/CUSTOM',
  `row_column` VARCHAR(128) NULL COMMENT 'SELF/DEPT 使用的行过滤列（可带表别名）',
  `filter_expr` VARCHAR(1000) NULL COMMENT 'CUSTOM 行过滤条件（仅允许绑定参数，如 o.owner_id = :currentUserId）',
  `hidden_columns` VARCHAR(1000) NULL COMMENT '隐藏列，逗号分隔',
  `created_by` BIGINT NOT NULL DEFAULT 0 COMMENT '创建人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_by` BIGINT NOT NULL DEFAULT 0 COMMENT '更新人ID',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  `deleted` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除，1 已删除',
  `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_report_rule_role` (`tenant_id`, `dataset_id`, `role_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='报表数据集行列权限规则（按角色）';

CREATE TABLE `report_dashboard` (
  `id` BIGINT NOT NULL COMMENT '主键ID（雪花）',
  `tenant_id` BIGINT NOT NULL DEFAULT 0 COMMENT '租户ID',
  `dashboard_name` VARCHAR(128) NOT NULL COMMENT '看板名称',
  `description` VARCHAR(500) NULL COMMENT '说明',
  `grid_cols` INT NOT NULL DEFAULT 12 COMMENT '栅格列数',
  `status` VARCHAR(16) NOT NULL DEFAULT 'DRAFT' COMMENT '状态：DRAFT/PUBLISHED',
  `visible_roles_json` TEXT NULL COMMENT '可见角色ID JSON 数组，空=拥有浏览权限即可见',
  `share_enabled` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否开启分享链接',
  `share_token` VARCHAR(64) NULL COMMENT '分享令牌（唯一）',
  `refresh_seconds` INT NOT NULL DEFAULT 0 COMMENT '前端自动刷新秒数（0 关闭）',
  `cache_seconds` INT NOT NULL DEFAULT 60 COMMENT '结果缓存秒数（0 不缓存）',
  `published_at` DATETIME(3) NULL COMMENT '发布时间',
  `created_by` BIGINT NOT NULL DEFAULT 0 COMMENT '创建人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_by` BIGINT NOT NULL DEFAULT 0 COMMENT '更新人ID',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  `deleted` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除，1 已删除',
  `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_report_dashboard_share` (`share_token`),
  KEY `idx_report_dashboard_status` (`tenant_id`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='报表看板';

CREATE TABLE `report_widget` (
  `id` BIGINT NOT NULL COMMENT '主键ID（雪花）',
  `tenant_id` BIGINT NOT NULL DEFAULT 0 COMMENT '租户ID',
  `dashboard_id` BIGINT NOT NULL COMMENT '看板ID',
  `title` VARCHAR(128) NOT NULL COMMENT '组件标题',
  `widget_type` VARCHAR(16) NOT NULL COMMENT '组件类型：METRIC/LINE/BAR/PIE/TABLE',
  `dataset_id` BIGINT NOT NULL COMMENT '绑定数据集ID',
  `params_json` TEXT NULL COMMENT '组件参数 JSON 对象',
  `field_map_json` TEXT NULL COMMENT '字段映射 JSON',
  `options_json` TEXT NULL COMMENT '图表选项 JSON',
  `pos_x` INT NOT NULL DEFAULT 0 COMMENT '栅格列位置（0 开始）',
  `pos_y` INT NOT NULL DEFAULT 0 COMMENT '栅格行位置（0 开始）',
  `width` INT NOT NULL DEFAULT 4 COMMENT '栅格列宽',
  `height` INT NOT NULL DEFAULT 4 COMMENT '栅格行高',
  `sort_no` INT NOT NULL DEFAULT 0 COMMENT '排序号',
  `created_by` BIGINT NOT NULL DEFAULT 0 COMMENT '创建人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_by` BIGINT NOT NULL DEFAULT 0 COMMENT '更新人ID',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  `deleted` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除，1 已删除',
  `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  PRIMARY KEY (`id`),
  KEY `idx_report_widget_dashboard` (`tenant_id`, `dashboard_id`),
  KEY `idx_report_widget_dataset` (`tenant_id`, `dataset_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='报表看板组件';

CREATE TABLE `report_subscription` (
  `id` BIGINT NOT NULL COMMENT '主键ID（雪花）',
  `tenant_id` BIGINT NOT NULL DEFAULT 0 COMMENT '租户ID',
  `subscription_name` VARCHAR(128) NOT NULL COMMENT '订阅名称',
  `target_type` VARCHAR(16) NOT NULL COMMENT '目标类型：DASHBOARD/DATASET',
  `target_id` BIGINT NOT NULL COMMENT '目标ID',
  `cron_expression` VARCHAR(128) NOT NULL COMMENT 'Spring 6 段 Cron 表达式',
  `recipients_json` TEXT NOT NULL COMMENT '接收人 JSON：[{type:USER|ROLE|EMAIL,value}]',
  `channels` VARCHAR(64) NOT NULL DEFAULT 'SITE' COMMENT '通道，逗号分隔：SITE/EMAIL',
  `params_json` TEXT NULL COMMENT '数据集参数 JSON（DATASET 目标）',
  `enabled` TINYINT(1) NOT NULL DEFAULT 1 COMMENT '是否启用',
  `job_id` BIGINT NULL COMMENT 'sys_job 主键',
  `last_run_at` DATETIME(3) NULL COMMENT '最近运行时间',
  `last_status` VARCHAR(16) NULL COMMENT '最近状态：SUCCESS/FAILED',
  `last_message` VARCHAR(1000) NULL COMMENT '最近执行摘要',
  `created_by` BIGINT NOT NULL DEFAULT 0 COMMENT '创建人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_by` BIGINT NOT NULL DEFAULT 0 COMMENT '更新人ID',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  `deleted` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除，1 已删除',
  `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  PRIMARY KEY (`id`),
  KEY `idx_report_subscription_job` (`tenant_id`, `job_id`),
  KEY `idx_report_subscription_target` (`tenant_id`, `target_type`, `target_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='报表定时订阅';

CREATE TABLE `report_snapshot` (
  `id` BIGINT NOT NULL COMMENT '主键ID（雪花）',
  `tenant_id` BIGINT NOT NULL DEFAULT 0 COMMENT '租户ID',
  `subscription_id` BIGINT NOT NULL COMMENT '订阅ID',
  `trigger_type` VARCHAR(16) NOT NULL DEFAULT 'SCHEDULE' COMMENT '触发方式：SCHEDULE/MANUAL',
  `status` VARCHAR(16) NOT NULL COMMENT '状态：SUCCESS/FAILED',
  `title` VARCHAR(255) NOT NULL COMMENT '快照标题',
  `summary` VARCHAR(2000) NULL COMMENT '摘要（写入通知正文）',
  `snapshot_json` LONGTEXT NULL COMMENT '快照内容 JSON',
  `recipient_count` INT NOT NULL DEFAULT 0 COMMENT '解析出的接收人数',
  `notified_count` INT NOT NULL DEFAULT 0 COMMENT '通知成功人数',
  `error_message` VARCHAR(1000) NULL COMMENT '失败原因',
  `created_by` BIGINT NOT NULL DEFAULT 0 COMMENT '创建人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_by` BIGINT NOT NULL DEFAULT 0 COMMENT '更新人ID',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  `deleted` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除，1 已删除',
  `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  PRIMARY KEY (`id`),
  KEY `idx_report_snapshot_sub` (`tenant_id`, `subscription_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='报表订阅运行快照';

-- The V4 report placeholders used the `report:` prefix; Stage 11 standardises the public
-- capability codes on `rpt:` (permission ids and role grants are unchanged by the rename).
UPDATE `sys_permission`
  SET `permission_code` = CONCAT('rpt:', SUBSTRING(`permission_code`, 8))
  WHERE `module` = 'report' AND `permission_code` LIKE 'report:%';

UPDATE `sys_menu`
  SET `permission_code` = CONCAT('rpt:', SUBSTRING(`permission_code`, 8))
  WHERE `permission_code` LIKE 'report:%';

-- V11 capability permissions (granted to SUPER_ADMIN below).
INSERT INTO `sys_permission` (`id`, `tenant_id`, `permission_code`, `permission_name`, `module`, `resource`, `action`, `description`, `status`) VALUES
(5133, 1, 'rpt:dataset:rule', '数据集-行列权限配置', 'report', 'dataset', 'rule', NULL, 1),
(5134, 1, 'rpt:dashboard:view', '数据看板-浏览', 'report', 'dashboard', 'view', NULL, 1),
(5135, 1, 'rpt:dashboard:publish', '数据看板-发布', 'report', 'dashboard', 'publish', NULL, 1),
(5136, 1, 'rpt:subscription:run', '报表订阅-立即运行', 'report', 'subscription', 'run', NULL, 1),
(5137, 1, 'rpt:export:excel', '报表-导出Excel', 'report', 'export', 'excel', NULL, 1),
(5138, 1, 'rpt:export:pdf', '报表-导出PDF', 'report', 'export', 'pdf', NULL, 1);

INSERT INTO `sys_role_permission` (`id`, `tenant_id`, `role_id`, `permission_id`) VALUES
(133, 1, 1, 5133),
(134, 1, 1, 5134),
(135, 1, 1, 5135),
(136, 1, 1, 5136),
(137, 1, 1, 5137),
(138, 1, 1, 5138);

-- New pages: hidden dashboard designer / viewer routes + new button points.
INSERT INTO `sys_menu` (`id`, `tenant_id`, `parent_id`, `menu_name`, `menu_type`, `route_path`, `component_path`, `redirect`, `icon`, `permission_code`, `sort_no`, `visible`, `status`) VALUES
(1141, 1, 1100, '看板设计器', 'C', '/report/dashboard/design', 'report/dashboard/design', NULL, 'Edit', 'rpt:dashboard:list', 90, 0, 1),
(1142, 1, 1100, '看板浏览', 'C', '/report/dashboard/view', 'report/dashboard/view', NULL, 'View', 'rpt:dashboard:view', 91, 0, 1),
(1143, 1, 1106, '发布', 'F', NULL, NULL, NULL, NULL, 'rpt:dashboard:publish', 50, 0, 1),
(1144, 1, 1106, '导出Excel', 'F', NULL, NULL, NULL, NULL, 'rpt:export:excel', 60, 0, 1),
(1145, 1, 1106, '导出PDF', 'F', NULL, NULL, NULL, NULL, 'rpt:export:pdf', 70, 0, 1),
(1146, 1, 1101, '行列权限', 'F', NULL, NULL, NULL, NULL, 'rpt:dataset:rule', 50, 0, 1),
(1147, 1, 1111, '立即运行', 'F', NULL, NULL, NULL, NULL, 'rpt:subscription:run', 40, 0, 1),
(1148, 1, 1101, '导出Excel', 'F', NULL, NULL, NULL, NULL, 'rpt:export:excel', 60, 0, 1),
(1149, 1, 1101, '导出PDF', 'F', NULL, NULL, NULL, NULL, 'rpt:export:pdf', 70, 0, 1);

INSERT INTO `sys_role_menu` (`id`, `tenant_id`, `role_id`, `menu_id`) VALUES
(141, 1, 1, 1141),
(142, 1, 1, 1142),
(143, 1, 1, 1143),
(144, 1, 1, 1144),
(145, 1, 1, 1145),
(146, 1, 1, 1146),
(147, 1, 1, 1147),
(148, 1, 1, 1148),
(149, 1, 1, 1149);
