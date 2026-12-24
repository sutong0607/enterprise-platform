-- Stage 6: admin pages (dict/config/log) permissions and auxiliary dictionaries.
--
-- V4 already seeds the dict/config/audit/loginlog page menus and their CRUD/list
-- permissions. The only genuinely new capability is dictionary-data management
-- (dictionary type management keeps the existing system:dict:* set). Four new
-- permissions and three F menu nodes are added here and granted to SUPER_ADMIN.

INSERT INTO `sys_permission` (`id`, `tenant_id`, `permission_code`, `permission_name`, `module`, `resource`, `action`, `description`, `status`) VALUES
(5119, 1, 'system:dictdata:list', '字典数据查看', 'system', 'dictdata', 'list', NULL, 1),
(5120, 1, 'system:dictdata:create', '字典数据-新增', 'system', 'dictdata', 'create', NULL, 1),
(5121, 1, 'system:dictdata:update', '字典数据-修改', 'system', 'dictdata', 'update', NULL, 1),
(5122, 1, 'system:dictdata:delete', '字典数据-删除', 'system', 'dictdata', 'delete', NULL, 1);

INSERT INTO `sys_menu` (`id`, `tenant_id`, `parent_id`, `menu_name`, `menu_type`, `route_path`, `component_path`, `redirect`, `icon`, `permission_code`, `sort_no`, `visible`, `status`) VALUES
(1126, 1, 1030, '字典项新增', 'F', NULL, NULL, NULL, NULL, 'system:dictdata:create', 40, 0, 1),
(1127, 1, 1030, '字典项修改', 'F', NULL, NULL, NULL, NULL, 'system:dictdata:update', 50, 0, 1),
(1128, 1, 1030, '字典项删除', 'F', NULL, NULL, NULL, NULL, 'system:dictdata:delete', 60, 0, 1);

INSERT INTO `sys_role_permission` (`id`, `tenant_id`, `role_id`, `permission_id`) VALUES
(119, 1, 1, 5119),
(120, 1, 1, 5120),
(121, 1, 1, 5121),
(122, 1, 1, 5122);

INSERT INTO `sys_role_menu` (`id`, `tenant_id`, `role_id`, `menu_id`) VALUES
(126, 1, 1, 1126),
(127, 1, 1, 1127),
(128, 1, 1, 1128);

INSERT INTO `sys_dict_type` (`id`, `tenant_id`, `dict_name`, `dict_type`, `status`, `remark`) VALUES
(11, 1, '操作结果', 'log_result', 1, 'Stage 6 字典种子'),
(12, 1, '是否', 'yes_no', 1, 'Stage 6 字典种子');

INSERT INTO `sys_dict_data` (`id`, `tenant_id`, `dict_type`, `dict_label`, `dict_value`, `css_class`, `list_class`, `is_default`, `sort_no`, `status`, `remark`) VALUES
(34, 1, 'log_result', '成功', '1', 'success', NULL, 1, 10, 1, NULL),
(35, 1, 'log_result', '失败', '0', 'danger', NULL, 0, 20, 1, NULL),
(36, 1, 'yes_no', '是', '1', 'primary', NULL, 1, 10, 1, NULL),
(37, 1, 'yes_no', '否', '0', 'info', NULL, 0, 20, 1, NULL);
