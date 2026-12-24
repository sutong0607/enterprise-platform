-- Stage 12-1: unified search, open platform and knowledge base. V1-V11 stay untouched.

CREATE TABLE `search_document` (
  `id` BIGINT NOT NULL COMMENT '主键ID（雪花）',
  `tenant_id` BIGINT NOT NULL DEFAULT 0 COMMENT '租户ID',
  `doc_type` VARCHAR(32) NOT NULL COMMENT '文档类型：CUSTOMER/OPPORTUNITY/KB_DOC',
  `doc_id` VARCHAR(64) NOT NULL COMMENT '源业务主键',
  `title` VARCHAR(255) NOT NULL COMMENT '标题',
  `content` TEXT NULL COMMENT '检索正文（脱敏后的业务摘要）',
  `url` VARCHAR(512) NULL COMMENT '前端跳转地址',
  `permission_code` VARCHAR(128) NULL COMMENT '查看该文档所需的权限码',
  `owner_id` BIGINT NULL COMMENT 'CRM 负责人ID',
  `dept_id` BIGINT NULL COMMENT 'CRM 归属部门ID（数据范围）',
  `resource_created_by` BIGINT NULL COMMENT '源业务记录创建人（SELF 数据范围）',
  `space_id` BIGINT NULL COMMENT '知识库空间ID',
  `space_owner_id` BIGINT NULL COMMENT '知识库空间创建人',
  `space_visibility` VARCHAR(16) NULL COMMENT '知识库空间可见性',
  `space_roles_json` TEXT NULL COMMENT '知识库空间可见角色ID JSON',
  `doc_visibility` VARCHAR(16) NULL COMMENT '知识库文档可见性',
  `doc_roles_json` TEXT NULL COMMENT '知识库文档可见角色ID JSON',
  `created_by` BIGINT NOT NULL DEFAULT 0 COMMENT '创建人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_by` BIGINT NOT NULL DEFAULT 0 COMMENT '更新人ID',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  `deleted` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除，1 已删除',
  `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_search_doc` (`tenant_id`, `doc_type`, `doc_id`),
  FULLTEXT KEY `ft_search_content` (`title`, `content`) WITH PARSER ngram
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='统一搜索索引文档（MySQL FULLTEXT ngram）';

CREATE TABLE `open_app` (
  `id` BIGINT NOT NULL COMMENT '主键ID（雪花）',
  `tenant_id` BIGINT NOT NULL DEFAULT 0 COMMENT '租户ID',
  `app_name` VARCHAR(128) NOT NULL COMMENT '应用名称',
  `app_key` VARCHAR(64) NOT NULL COMMENT 'AppKey（全局唯一）',
  `secret_cipher` VARCHAR(1024) NOT NULL COMMENT 'AppSecret AES-GCM 密文（不返回）',
  `secret_prefix` VARCHAR(16) NULL COMMENT '密钥展示前缀（仅辅助识别）',
  `description` VARCHAR(500) NULL COMMENT '应用说明',
  `redirect_uris` VARCHAR(1000) NULL COMMENT 'OAuth2 回调地址，逗号分隔',
  `scopes` VARCHAR(500) NOT NULL DEFAULT 'profile' COMMENT '允许的 OAuth2 scope，逗号分隔',
  `rate_limit_per_minute` INT NOT NULL DEFAULT 60 COMMENT '每分钟限流次数（按 AppKey）',
  `status` VARCHAR(16) NOT NULL DEFAULT 'ENABLED' COMMENT '状态：ENABLED/DISABLED',
  `owner_id` BIGINT NOT NULL DEFAULT 0 COMMENT '应用负责人ID',
  `created_by` BIGINT NOT NULL DEFAULT 0 COMMENT '创建人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_by` BIGINT NOT NULL DEFAULT 0 COMMENT '更新人ID',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  `deleted` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除，1 已删除',
  `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_open_app_key` (`app_key`),
  KEY `idx_open_app_tenant` (`tenant_id`, `app_name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='开放平台应用（AppKey/AppSecret）';

CREATE TABLE `open_oauth_code` (
  `id` BIGINT NOT NULL COMMENT '主键ID（雪花）',
  `tenant_id` BIGINT NOT NULL DEFAULT 0 COMMENT '租户ID',
  `app_id` BIGINT NOT NULL COMMENT '应用ID',
  `code_hash` VARCHAR(64) NOT NULL COMMENT '授权码 SHA-256 摘要',
  `user_id` BIGINT NOT NULL COMMENT '授权用户ID',
  `redirect_uri` VARCHAR(512) NOT NULL COMMENT '授权时使用的回调地址',
  `scopes` VARCHAR(500) NULL COMMENT '授权 scope',
  `expires_at` DATETIME(3) NOT NULL COMMENT '过期时间',
  `used` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否已兑换',
  `used_at` DATETIME(3) NULL COMMENT '兑换时间',
  `created_by` BIGINT NOT NULL DEFAULT 0 COMMENT '创建人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_by` BIGINT NOT NULL DEFAULT 0 COMMENT '更新人ID',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  `deleted` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除，1 已删除',
  `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_open_code_hash` (`code_hash`),
  KEY `idx_open_code_app` (`tenant_id`, `app_id`, `expires_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='OAuth2 授权码（简化授权码模式，一次兑换）';

CREATE TABLE `open_oauth_token` (
  `id` BIGINT NOT NULL COMMENT '主键ID（雪花）',
  `tenant_id` BIGINT NOT NULL DEFAULT 0 COMMENT '租户ID',
  `app_id` BIGINT NOT NULL COMMENT '应用ID',
  `user_id` BIGINT NOT NULL COMMENT '授权用户ID',
  `token_hash` VARCHAR(64) NOT NULL COMMENT '访问令牌 SHA-256 摘要',
  `scopes` VARCHAR(500) NULL COMMENT '授权 scope',
  `expires_at` DATETIME(3) NOT NULL COMMENT '过期时间',
  `revoked` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否吊销',
  `created_by` BIGINT NOT NULL DEFAULT 0 COMMENT '创建人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_by` BIGINT NOT NULL DEFAULT 0 COMMENT '更新人ID',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  `deleted` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除，1 已删除',
  `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_open_token_hash` (`token_hash`),
  KEY `idx_open_token_user` (`tenant_id`, `app_id`, `user_id`, `expires_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='OAuth2 访问令牌（仅存摘要）';

CREATE TABLE `open_webhook` (
  `id` BIGINT NOT NULL COMMENT '主键ID（雪花）',
  `tenant_id` BIGINT NOT NULL DEFAULT 0 COMMENT '租户ID',
  `app_id` BIGINT NOT NULL COMMENT '所属应用ID',
  `webhook_name` VARCHAR(128) NOT NULL COMMENT '订阅名称',
  `url` VARCHAR(1000) NOT NULL COMMENT '投递地址（http/https）',
  `event_types` VARCHAR(1000) NOT NULL COMMENT '订阅事件类型，逗号分隔，* 代表全部',
  `secret_cipher` VARCHAR(1024) NOT NULL COMMENT 'Webhook 签名密钥 AES-GCM 密文',
  `status` VARCHAR(16) NOT NULL DEFAULT 'ENABLED' COMMENT '状态：ENABLED/DISABLED',
  `description` VARCHAR(500) NULL COMMENT '说明',
  `created_by` BIGINT NOT NULL DEFAULT 0 COMMENT '创建人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_by` BIGINT NOT NULL DEFAULT 0 COMMENT '更新人ID',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  `deleted` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除，1 已删除',
  `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  PRIMARY KEY (`id`),
  KEY `idx_open_webhook_app` (`tenant_id`, `app_id`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Webhook 事件订阅';

CREATE TABLE `open_webhook_delivery` (
  `id` BIGINT NOT NULL COMMENT '主键ID（雪花）',
  `tenant_id` BIGINT NOT NULL DEFAULT 0 COMMENT '租户ID',
  `webhook_id` BIGINT NOT NULL COMMENT 'Webhook 订阅ID',
  `event_id` VARCHAR(64) NOT NULL COMMENT '事件唯一ID（幂等键）',
  `event_type` VARCHAR(64) NOT NULL COMMENT '事件类型',
  `payload_json` LONGTEXT NOT NULL COMMENT '投递请求体 JSON',
  `status` VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT '状态：PENDING/SUCCESS/FAILED',
  `attempts` INT NOT NULL DEFAULT 0 COMMENT '已尝试次数',
  `max_attempts` INT NOT NULL DEFAULT 3 COMMENT '最大尝试次数',
  `next_retry_at` DATETIME(3) NULL COMMENT '下次自动重试时间',
  `last_http_status` INT NULL COMMENT '最近一次 HTTP 状态码',
  `last_error` VARCHAR(1000) NULL COMMENT '最近一次错误',
  `response_body` VARCHAR(1000) NULL COMMENT '最近一次响应体摘要',
  `delivered_at` DATETIME(3) NULL COMMENT '成功投递时间',
  `created_by` BIGINT NOT NULL DEFAULT 0 COMMENT '创建人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_by` BIGINT NOT NULL DEFAULT 0 COMMENT '更新人ID',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  `deleted` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除，1 已删除',
  `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  PRIMARY KEY (`id`),
  KEY `idx_open_delivery_webhook` (`tenant_id`, `webhook_id`, `created_at`),
  KEY `idx_open_delivery_retry` (`status`, `next_retry_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Webhook 投递日志（含重试状态）';

CREATE TABLE `kb_space` (
  `id` BIGINT NOT NULL COMMENT '主键ID（雪花）',
  `tenant_id` BIGINT NOT NULL DEFAULT 0 COMMENT '租户ID',
  `space_name` VARCHAR(128) NOT NULL COMMENT '知识库空间名称',
  `description` VARCHAR(500) NULL COMMENT '说明',
  `visibility` VARCHAR(16) NOT NULL DEFAULT 'PUBLIC' COMMENT '可见性：PUBLIC/ROLES/PRIVATE',
  `visible_roles_json` TEXT NULL COMMENT '可见角色ID JSON 数组',
  `owner_id` BIGINT NOT NULL DEFAULT 0 COMMENT '空间所有者ID',
  `created_by` BIGINT NOT NULL DEFAULT 0 COMMENT '创建人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_by` BIGINT NOT NULL DEFAULT 0 COMMENT '更新人ID',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  `deleted` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除，1 已删除',
  `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  PRIMARY KEY (`id`),
  KEY `idx_kb_space_tenant` (`tenant_id`, `space_name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='知识库空间（角色/私有可见性）';

CREATE TABLE `kb_doc` (
  `id` BIGINT NOT NULL COMMENT '主键ID（雪花）',
  `tenant_id` BIGINT NOT NULL DEFAULT 0 COMMENT '租户ID',
  `space_id` BIGINT NOT NULL COMMENT '空间ID',
  `parent_id` BIGINT NOT NULL DEFAULT 0 COMMENT '父节点ID，0 为根',
  `doc_name` VARCHAR(255) NOT NULL COMMENT '目录/文档名称',
  `doc_type` VARCHAR(16) NOT NULL DEFAULT 'DOC' COMMENT '类型：DIR 目录 / DOC 文档',
  `content` LONGTEXT NULL COMMENT 'Markdown 正文（草稿即当前内容）',
  `visibility` VARCHAR(16) NOT NULL DEFAULT 'INHERIT' COMMENT '文档可见性：INHERIT/RESTRICTED/PRIVATE',
  `visible_roles_json` TEXT NULL COMMENT 'RESTRICTED 时的可见角色ID JSON',
  `status` VARCHAR(16) NOT NULL DEFAULT 'DRAFT' COMMENT '状态：DRAFT/PUBLISHED',
  `current_version` INT NOT NULL DEFAULT 0 COMMENT '最新已发布版本号（含回滚生成）',
  `published_version` INT NOT NULL DEFAULT 0 COMMENT '当前线上版本号',
  `sort_no` INT NOT NULL DEFAULT 0 COMMENT '同级排序号',
  `created_by` BIGINT NOT NULL DEFAULT 0 COMMENT '创建人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_by` BIGINT NOT NULL DEFAULT 0 COMMENT '更新人ID',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  `deleted` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除，1 已删除',
  `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  PRIMARY KEY (`id`),
  KEY `idx_kb_doc_tree` (`tenant_id`, `space_id`, `parent_id`, `sort_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='知识库文档/目录节点（草稿/发布）';

CREATE TABLE `kb_doc_version` (
  `id` BIGINT NOT NULL COMMENT '主键ID（雪花）',
  `tenant_id` BIGINT NOT NULL DEFAULT 0 COMMENT '租户ID',
  `doc_id` BIGINT NOT NULL COMMENT '文档ID',
  `version_no` INT NOT NULL COMMENT '版本号，从 1 递增',
  `doc_name` VARCHAR(255) NOT NULL COMMENT '该版本标题',
  `content` LONGTEXT NULL COMMENT '该版本 Markdown 正文',
  `remark` VARCHAR(500) NULL COMMENT '版本备注 / 回滚说明',
  `created_by` BIGINT NOT NULL DEFAULT 0 COMMENT '发布人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_by` BIGINT NOT NULL DEFAULT 0 COMMENT '更新人ID',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  `deleted` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除，1 已删除',
  `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_kb_version_doc` (`tenant_id`, `doc_id`, `version_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='知识库文档版本（只追加，回滚生成新版本）';

-- Stage 12-1 capability permissions (all granted to SUPER_ADMIN role 1 below).
INSERT INTO `sys_permission` (`id`, `tenant_id`, `permission_code`, `permission_name`, `module`, `resource`, `action`, `description`, `status`) VALUES
(5139, 1, 'search:global:use', '全局搜索-使用', 'search', 'global', 'use', NULL, 1),
(5140, 1, 'search:index:rebuild', '搜索索引-重建', 'search', 'index', 'rebuild', NULL, 1),
(5141, 1, 'open:app:list', '开放平台-应用查看', 'open', 'app', 'list', NULL, 1),
(5142, 1, 'open:app:create', '开放平台-应用新建', 'open', 'app', 'create', NULL, 1),
(5143, 1, 'open:app:update', '开放平台-应用修改（禁用/轮换密钥）', 'open', 'app', 'update', NULL, 1),
(5144, 1, 'open:app:delete', '开放平台-应用删除', 'open', 'app', 'delete', NULL, 1),
(5145, 1, 'open:webhook:list', '开放平台-Webhook查看', 'open', 'webhook', 'list', NULL, 1),
(5146, 1, 'open:webhook:create', '开放平台-Webhook新建', 'open', 'webhook', 'create', NULL, 1),
(5147, 1, 'open:webhook:update', '开放平台-Webhook修改/重试', 'open', 'webhook', 'update', NULL, 1),
(5148, 1, 'open:webhook:delete', '开放平台-Webhook删除', 'open', 'webhook', 'delete', NULL, 1),
(5149, 1, 'kb:space:list', '知识库-空间查看', 'kb', 'space', 'list', NULL, 1),
(5150, 1, 'kb:space:create', '知识库-空间新建', 'kb', 'space', 'create', NULL, 1),
(5151, 1, 'kb:space:update', '知识库-空间修改', 'kb', 'space', 'update', NULL, 1),
(5152, 1, 'kb:doc:list', '知识库-文档列表', 'kb', 'doc', 'list', NULL, 1),
(5153, 1, 'kb:doc:read', '知识库-文档阅读', 'kb', 'doc', 'read', NULL, 1),
(5154, 1, 'kb:doc:edit', '知识库-文档编辑', 'kb', 'doc', 'edit', NULL, 1),
(5155, 1, 'kb:doc:publish', '知识库-文档发布', 'kb', 'doc', 'publish', NULL, 1),
(5156, 1, 'kb:doc:rollback', '知识库-版本回滚', 'kb', 'doc', 'rollback', NULL, 1),
(5157, 1, 'kb:doc:delete', '知识库-文档删除', 'kb', 'doc', 'delete', NULL, 1),
(5158, 1, 'kb:space:delete', '知识库-空间删除', 'kb', 'space', 'delete', NULL, 1);

INSERT INTO `sys_role_permission` (`id`, `tenant_id`, `role_id`, `permission_id`) VALUES
(139, 1, 1, 5139), (140, 1, 1, 5140), (141, 1, 1, 5141), (142, 1, 1, 5142),
(143, 1, 1, 5143), (144, 1, 1, 5144), (145, 1, 1, 5145), (146, 1, 1, 5146),
(147, 1, 1, 5147), (148, 1, 1, 5148), (149, 1, 1, 5149), (150, 1, 1, 5150),
(151, 1, 1, 5151), (152, 1, 1, 5152), (153, 1, 1, 5153), (154, 1, 1, 5154),
(155, 1, 1, 5155), (156, 1, 1, 5156), (157, 1, 1, 5157), (158, 1, 1, 5158);

-- New visible pages: 开放平台 (应用管理 + Webhook) and 知识库.
INSERT INTO `sys_menu` (`id`, `tenant_id`, `parent_id`, `menu_name`, `menu_type`, `route_path`, `component_path`, `redirect`, `icon`, `permission_code`, `sort_no`, `visible`, `status`) VALUES
(1150, 1, 0, '开放平台', 'M', '/open', NULL, NULL, 'Link', NULL, 80, 1, 1),
(1151, 1, 1150, '应用管理', 'C', '/open/app', 'open/app/index', NULL, 'Key', 'open:app:list', 10, 1, 1),
(1152, 1, 1150, 'Webhook', 'C', '/open/webhook', 'open/webhook/index', NULL, 'Connection', 'open:webhook:list', 20, 1, 1),
(1160, 1, 0, '知识库', 'M', '/kb', NULL, NULL, 'Reading', NULL, 75, 1, 1),
(1161, 1, 1160, '知识库', 'C', '/kb/doc', 'kb/index', NULL, 'Notebook', 'kb:doc:list', 10, 1, 1);

INSERT INTO `sys_role_menu` (`id`, `tenant_id`, `role_id`, `menu_id`) VALUES
(150, 1, 1, 1150), (151, 1, 1, 1151), (152, 1, 1, 1152), (153, 1, 1, 1160), (154, 1, 1, 1161);
