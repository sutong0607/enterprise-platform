-- Stage 4: role custom department scope + CRM department dimension.
-- data_scope mapping is the Stage 4 contract:
-- 1 ALL, 2 DEPT, 3 DEPT_AND_CHILDREN, 4 SELF, 5 CUSTOM.

CREATE TABLE `sys_role_dept` (
  `id` BIGINT NOT NULL COMMENT '主键ID（雪花）',
  `tenant_id` BIGINT NOT NULL DEFAULT 0 COMMENT '租户ID',
  `role_id` BIGINT NOT NULL COMMENT '角色ID',
  `dept_id` BIGINT NOT NULL COMMENT '自定义数据范围部门ID',
  `created_by` BIGINT NOT NULL DEFAULT 0 COMMENT '创建人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_by` BIGINT NOT NULL DEFAULT 0 COMMENT '更新人ID',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  `deleted` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除，1 已删除',
  `version` INT NOT NULL DEFAULT 0 COMMENT '乐观版本号',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_role_dept` (`tenant_id`, `role_id`, `dept_id`),
  KEY `idx_role_dept_dept` (`tenant_id`, `dept_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='角色自定义数据范围部门关联表';

ALTER TABLE `crm_customer`
  ADD COLUMN `dept_id` BIGINT NOT NULL DEFAULT 0 COMMENT '数据归属部门ID' AFTER `owner_id`,
  ADD KEY `idx_customer_dept` (`tenant_id`, `dept_id`, `status`);

ALTER TABLE `sys_role`
  MODIFY COLUMN `data_scope` VARCHAR(16) NOT NULL DEFAULT '4'
  COMMENT '数据范围：1 全部，2 本部门，3 本部门及下级，4 本人，5 自定义';

UPDATE `sys_dict_data`
SET `dict_label` = '本部门', `sort_no` = 20
WHERE `dict_type` = 'data_scope' AND `dict_value` = '2';

UPDATE `sys_dict_data`
SET `dict_label` = '本部门及下级', `sort_no` = 30
WHERE `dict_type` = 'data_scope' AND `dict_value` = '3';
