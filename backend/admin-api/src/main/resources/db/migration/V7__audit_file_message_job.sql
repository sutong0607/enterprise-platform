-- Stage 7: audit export, file center (presigned / multipart / instant), message center,
-- notification preferences and lightweight scheduler support.
-- V1-V6 are frozen; every new table/column/seed lives in this migration.

CREATE TABLE `sys_file_upload` (
  `id` BIGINT NOT NULL COMMENT '主键ID（雪花）',
  `tenant_id` BIGINT NOT NULL DEFAULT 0 COMMENT '租户ID',
  `upload_id` VARCHAR(128) NOT NULL COMMENT '业务上传会话ID（UUID）',
  `mode` VARCHAR(16) NOT NULL COMMENT '上传模式：DIRECT 预签名直传，MULTIPART 分片',
  `file_id` BIGINT NOT NULL DEFAULT 0 COMMENT '对应的 sys_file 主键',
  `storage_upload_id` VARCHAR(512) NULL COMMENT '对象存储分片上传ID',
  `bucket` VARCHAR(128) NOT NULL COMMENT '对象存储桶',
  `object_key` VARCHAR(512) NOT NULL COMMENT '对象键',
  `original_name` VARCHAR(255) NOT NULL COMMENT '原始文件名',
  `file_size` BIGINT NOT NULL DEFAULT 0 COMMENT '文件大小（字节）',
  `content_type` VARCHAR(128) NULL COMMENT 'MIME 类型',
  `extension` VARCHAR(32) NULL COMMENT '扩展名',
  `chunk_size` BIGINT NOT NULL DEFAULT 0 COMMENT '分片大小（字节）',
  `total_chunks` INT NOT NULL DEFAULT 0 COMMENT '分片总数',
  `sha256` CHAR(64) NULL COMMENT '客户端提供的 SHA-256（可选）',
  `status` VARCHAR(16) NOT NULL DEFAULT 'INIT' COMMENT '状态：INIT/UPLOADING/COMPLETED/ABORTED/EXPIRED',
  `expires_at` DATETIME(3) NULL COMMENT '会话过期时间',
  `created_by` BIGINT NOT NULL DEFAULT 0 COMMENT '创建人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_by` BIGINT NOT NULL DEFAULT 0 COMMENT '更新人ID',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  `deleted` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除，1 已删除',
  `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_file_upload` (`tenant_id`, `upload_id`),
  KEY `idx_file_upload_file` (`tenant_id`, `file_id`),
  KEY `idx_file_upload_status` (`tenant_id`, `status`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='文件上传会话表';

CREATE TABLE `sys_notification_preference` (
  `id` BIGINT NOT NULL COMMENT '主键ID（雪花）',
  `tenant_id` BIGINT NOT NULL DEFAULT 0 COMMENT '租户ID',
  `user_id` BIGINT NOT NULL COMMENT '用户ID',
  `notification_type` VARCHAR(32) NOT NULL COMMENT '通知类型：SYSTEM/TODO/ANNOUNCEMENT',
  `channel` VARCHAR(16) NOT NULL COMMENT '通道：SITE/EMAIL/SMS',
  `enabled` TINYINT(1) NOT NULL DEFAULT 1 COMMENT '是否订阅：1 是，0 否',
  `created_by` BIGINT NOT NULL DEFAULT 0 COMMENT '创建人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_by` BIGINT NOT NULL DEFAULT 0 COMMENT '更新人ID',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  `deleted` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除，1 已删除',
  `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_notification_preference` (`tenant_id`, `user_id`, `notification_type`, `channel`),
  KEY `idx_notification_pref_user` (`tenant_id`, `user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='通知订阅偏好表';

ALTER TABLE `sys_notification`
  ADD COLUMN `link_url` VARCHAR(512) NULL COMMENT '站内跳转链接' AFTER `content`;

ALTER TABLE `sys_job`
  ADD COLUMN `retry_count` INT NOT NULL DEFAULT 0 COMMENT '失败后自动重试次数' AFTER `misfire_policy`,
  ADD COLUMN `retry_interval_seconds` INT NOT NULL DEFAULT 0 COMMENT '重试间隔（秒）' AFTER `retry_count`;

ALTER TABLE `sys_job_log`
  ADD COLUMN `attempt` INT NOT NULL DEFAULT 1 COMMENT '第几次尝试' AFTER `job_group`,
  ADD COLUMN `retry_of` BIGINT NULL COMMENT '被重试的原日志ID' AFTER `attempt`,
  ADD COLUMN `trigger_type` VARCHAR(16) NOT NULL DEFAULT 'MANUAL' COMMENT '触发方式：MANUAL/SCHEDULE/RETRY' AFTER `retry_of`;

-- New capability permissions (existing ops:file:* / ops:notification:* / ops:template:* /
-- ops:job:* codes from V4 are reused unchanged).
INSERT INTO `sys_permission` (`id`, `tenant_id`, `permission_code`, `permission_name`, `module`, `resource`, `action`, `description`, `status`) VALUES
(5123, 1, 'ops:file:restore', '文件管理-恢复', 'ops', 'file', 'restore', NULL, 1),
(5124, 1, 'ops:file:purge', '文件管理-彻底删除', 'ops', 'file', 'purge', NULL, 1),
(5125, 1, 'ops:notification:settings', '通知设置查看', 'ops', 'notification', 'settings', NULL, 1);

INSERT INTO `sys_menu` (`id`, `tenant_id`, `parent_id`, `menu_name`, `menu_type`, `route_path`, `component_path`, `redirect`, `icon`, `permission_code`, `sort_no`, `visible`, `status`) VALUES
(1129, 1, 1042, '通知设置', 'C', '/ops/notification-settings', 'ops/notification-settings/index', NULL, 'Setting', 'ops:notification:settings', 50, 1, 1),
(1130, 1, 1043, '恢复', 'F', NULL, NULL, NULL, NULL, 'ops:file:restore', 40, 0, 1),
(1131, 1, 1043, '彻底删除', 'F', NULL, NULL, NULL, NULL, 'ops:file:purge', 50, 0, 1);

INSERT INTO `sys_role_permission` (`id`, `tenant_id`, `role_id`, `permission_id`) VALUES
(123, 1, 1, 5123),
(124, 1, 1, 5124),
(125, 1, 1, 5125);

INSERT INTO `sys_role_menu` (`id`, `tenant_id`, `role_id`, `menu_id`) VALUES
(129, 1, 1, 1129),
(130, 1, 1, 1130),
(131, 1, 1, 1131);

INSERT INTO `sys_dict_type` (`id`, `tenant_id`, `dict_name`, `dict_type`, `status`, `remark`) VALUES
(13, 1, '通知类型', 'notification_type', 1, 'Stage 7 字典种子');

INSERT INTO `sys_dict_data` (`id`, `tenant_id`, `dict_type`, `dict_label`, `dict_value`, `css_class`, `list_class`, `is_default`, `sort_no`, `status`, `remark`) VALUES
(38, 1, 'notification_type', '系统通知', 'SYSTEM', 'primary', NULL, 1, 10, 1, NULL),
(39, 1, 'notification_type', '待办提醒', 'TODO', 'warning', NULL, 0, 20, 1, NULL),
(40, 1, 'notification_type', '公告', 'ANNOUNCEMENT', 'success', NULL, 0, 30, 1, NULL);

-- Sample templates so the notification page has usable starting material.
INSERT INTO `sys_notification_template` (`id`, `tenant_id`, `template_code`, `template_name`, `channel`, `title_template`, `content_template`, `status`, `remark`) VALUES
(1, 1, 'SITE_NOTICE', '站内信通用模板', 'SITE', '{{title}}', '{{content}}', 1, 'Stage 7 种子模板：{{title}} / {{content}}'),
(2, 1, 'EMAIL_NOTICE', '邮件通用模板', 'EMAIL', '{{title}}', '{{content}}', 1, 'Stage 7 种子模板（Mock 通道）');

-- Sample jobs: heartbeat succeeds; flaky fails on attempt 1 and succeeds when retried.
INSERT INTO `sys_job` (`id`, `tenant_id`, `job_name`, `job_group`, `invoke_target`, `cron_expression`, `misfire_policy`, `concurrent_flag`, `status`, `retry_count`, `retry_interval_seconds`, `remark`) VALUES
(1, 1, '系统心跳', 'DEFAULT', 'system.heartbeat', '0 0 3 * * *', 'DEFAULT', 1, 1, 0, 0, 'Stage 7 种子任务：每日 03:00 输出心跳日志'),
(2, 1, '失败重试演练', 'DEFAULT', 'system.flaky', '0 0 4 * * *', 'DEFAULT', 1, 0, 0, 0, 'Stage 7 种子任务：首次执行失败，手动重试后成功');
