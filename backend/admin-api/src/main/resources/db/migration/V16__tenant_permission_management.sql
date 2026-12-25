-- Stage 15-2: bring back the two real management pages retired in Stage 15-1.
-- V1..V15 stay frozen. Only the two placeholder pages that now have a real implementation are
-- restored; 1116/1117/1122 stay hidden/deprecated.
--
-- 1) 1003 租户管理 + 1026 权限点管理: visible=1 and grant the C pages plus their 8 F buttons to
--    the built-in SUPER_ADMIN (role id 1). V15 deleted the original role_menu ids (3-6/26-29),
--    so re-use those deterministic ids; the rows are absent after V15 in every seeded database.
UPDATE `sys_menu`
SET `visible` = 1
WHERE `id` IN (1003, 1026)
  AND `deleted` = 0;

INSERT IGNORE INTO `sys_role_menu` (`id`, `tenant_id`, `role_id`, `menu_id`) VALUES
(3, 1, 1, 1003), (4, 1, 1, 1004), (5, 1, 1, 1005), (6, 1, 1, 1006),
(26, 1, 1, 1026), (27, 1, 1, 1027), (28, 1, 1, 1028), (29, 1, 1, 1029);

-- 2) Tenant package label (display / management metadata only; not wired to billing_plan or to
--    max_user_count enforcement). max_user_count + expire_at were already present since V1.
ALTER TABLE `sys_tenant`
  ADD COLUMN `package_code` VARCHAR(64) NOT NULL DEFAULT 'STANDARD'
    COMMENT '租户套餐编码（tenant_package 字典）' AFTER `max_user_count`;

INSERT INTO `sys_dict_type` (`id`, `tenant_id`, `dict_name`, `dict_type`, `status`, `remark`) VALUES
(22, 1, '租户套餐', 'tenant_package', 1, 'Stage 15-2 租户管理套餐选项（展示/管理元数据，不对应计费套餐）');

INSERT INTO `sys_dict_data` (`id`, `tenant_id`, `dict_type`, `dict_label`, `dict_value`, `is_default`, `sort_no`, `status`, `remark`) VALUES
(68, 1, 'tenant_package', '基础版', 'BASIC', 0, 10, 1, 'Stage 15-2 租户套餐'),
(69, 1, 'tenant_package', '标准版', 'STANDARD', 1, 20, 1, 'Stage 15-2 租户套餐（新建租户默认）'),
(70, 1, 'tenant_package', '企业版', 'ENTERPRISE', 0, 30, 1, 'Stage 15-2 租户套餐');
