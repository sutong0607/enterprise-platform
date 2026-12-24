DROP TABLE IF EXISTS crm_customer;
DROP TABLE IF EXISTS sys_role_dept;
DROP TABLE IF EXISTS sys_login_log;
DROP TABLE IF EXISTS sys_role_menu;
DROP TABLE IF EXISTS sys_menu;
DROP TABLE IF EXISTS sys_role_permission;
DROP TABLE IF EXISTS sys_permission;
DROP TABLE IF EXISTS sys_user_role;
DROP TABLE IF EXISTS sys_role;
DROP TABLE IF EXISTS sys_user;
DROP TABLE IF EXISTS sys_dept;
DROP TABLE IF EXISTS sys_tenant;
DROP TABLE IF EXISTS sys_audit_log;
DROP TABLE IF EXISTS sys_config;
DROP TABLE IF EXISTS sys_dict_data;
DROP TABLE IF EXISTS sys_dict_type;

CREATE TABLE sys_config (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  config_key VARCHAR(128) NOT NULL,
  config_value VARCHAR(2000) NOT NULL DEFAULT '',
  config_name VARCHAR(128) NOT NULL,
  is_system TINYINT NOT NULL DEFAULT 0,
  remark VARCHAR(500),
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_sys_config PRIMARY KEY (id),
  CONSTRAINT uk_config_key UNIQUE (tenant_id, config_key)
);

CREATE TABLE sys_dict_type (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  dict_name VARCHAR(128) NOT NULL,
  dict_type VARCHAR(100) NOT NULL,
  status TINYINT NOT NULL DEFAULT 1,
  remark VARCHAR(500),
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_sys_dict_type PRIMARY KEY (id),
  CONSTRAINT uk_dict_type UNIQUE (tenant_id, dict_type)
);

CREATE TABLE sys_dict_data (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  dict_type VARCHAR(100) NOT NULL,
  dict_label VARCHAR(128) NOT NULL,
  dict_value VARCHAR(128) NOT NULL,
  css_class VARCHAR(64),
  list_class VARCHAR(64),
  is_default TINYINT NOT NULL DEFAULT 0,
  sort_no INT NOT NULL DEFAULT 0,
  status TINYINT NOT NULL DEFAULT 1,
  remark VARCHAR(500),
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_sys_dict_data PRIMARY KEY (id),
  CONSTRAINT uk_dict_data UNIQUE (tenant_id, dict_type, dict_value)
);

CREATE TABLE sys_audit_log (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  trace_id VARCHAR(64) NOT NULL DEFAULT '',
  user_id BIGINT NOT NULL DEFAULT 0,
  username VARCHAR(64),
  module VARCHAR(64) NOT NULL DEFAULT '',
  resource VARCHAR(64) NOT NULL DEFAULT '',
  action VARCHAR(64) NOT NULL DEFAULT '',
  http_method VARCHAR(16),
  request_uri VARCHAR(512),
  request_params VARCHAR(10000),
  success TINYINT NOT NULL DEFAULT 1,
  error_msg VARCHAR(1000),
  ip VARCHAR(64),
  user_agent VARCHAR(512),
  duration_ms BIGINT NOT NULL DEFAULT 0,
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  PRIMARY KEY (id)
);

CREATE TABLE sys_tenant (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  tenant_code VARCHAR(64) NOT NULL,
  tenant_name VARCHAR(128) NOT NULL,
  status TINYINT NOT NULL DEFAULT 1,
  expire_at DATETIME(3),
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_sys_tenant PRIMARY KEY (id),
  CONSTRAINT uk_tenant_code UNIQUE (tenant_code)
);

CREATE TABLE sys_dept (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  parent_id BIGINT NOT NULL DEFAULT 0,
  dept_name VARCHAR(128) NOT NULL,
  sort_no INT NOT NULL DEFAULT 0,
  leader_id BIGINT NOT NULL DEFAULT 0,
  phone VARCHAR(32),
  email VARCHAR(128),
  status TINYINT NOT NULL DEFAULT 1,
  path VARCHAR(512) NOT NULL DEFAULT '',
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_sys_dept PRIMARY KEY (id)
);

CREATE TABLE sys_user (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  username VARCHAR(64) NOT NULL,
  password VARCHAR(100) NOT NULL,
  nickname VARCHAR(64) NOT NULL DEFAULT '',
  real_name VARCHAR(64),
  dept_id BIGINT NOT NULL DEFAULT 0,
  mobile VARCHAR(32),
  email VARCHAR(128),
  gender TINYINT NOT NULL DEFAULT 0,
  avatar VARCHAR(512),
  status TINYINT NOT NULL DEFAULT 1,
  remark VARCHAR(500),
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_sys_user PRIMARY KEY (id),
  CONSTRAINT uk_sys_user_username UNIQUE (tenant_id, username)
);

CREATE TABLE sys_role (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  role_code VARCHAR(64) NOT NULL,
  role_name VARCHAR(64) NOT NULL,
  data_scope VARCHAR(16) NOT NULL DEFAULT '4',
  sort_no INT NOT NULL DEFAULT 0,
  status TINYINT NOT NULL DEFAULT 1,
  remark VARCHAR(500),
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_sys_role PRIMARY KEY (id),
  CONSTRAINT uk_sys_role_code UNIQUE (tenant_id, role_code)
);

CREATE TABLE sys_user_role (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  user_id BIGINT NOT NULL,
  role_id BIGINT NOT NULL,
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_sys_user_role PRIMARY KEY (id),
  CONSTRAINT uk_sys_user_role UNIQUE (tenant_id, user_id, role_id)
);

CREATE TABLE sys_permission (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  permission_code VARCHAR(128) NOT NULL,
  permission_name VARCHAR(128) NOT NULL,
  module VARCHAR(64) NOT NULL,
  resource VARCHAR(64) NOT NULL,
  action VARCHAR(64) NOT NULL,
  description VARCHAR(500),
  status TINYINT NOT NULL DEFAULT 1,
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_sys_permission PRIMARY KEY (id),
  CONSTRAINT uk_sys_permission_code UNIQUE (tenant_id, permission_code)
);

CREATE TABLE sys_role_permission (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  role_id BIGINT NOT NULL,
  permission_id BIGINT NOT NULL,
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_sys_role_permission PRIMARY KEY (id),
  CONSTRAINT uk_sys_role_permission UNIQUE (tenant_id, role_id, permission_id)
);

CREATE TABLE sys_menu (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  parent_id BIGINT NOT NULL DEFAULT 0,
  menu_name VARCHAR(64) NOT NULL,
  menu_type CHAR(1) NOT NULL DEFAULT 'C',
  route_path VARCHAR(255),
  component_path VARCHAR(255),
  redirect VARCHAR(255),
  icon VARCHAR(128),
  permission_code VARCHAR(128),
  sort_no INT NOT NULL DEFAULT 0,
  visible TINYINT NOT NULL DEFAULT 1,
  status TINYINT NOT NULL DEFAULT 1,
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_sys_menu PRIMARY KEY (id)
);

CREATE TABLE sys_role_menu (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  role_id BIGINT NOT NULL,
  menu_id BIGINT NOT NULL,
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_sys_role_menu PRIMARY KEY (id),
  CONSTRAINT uk_sys_role_menu UNIQUE (tenant_id, role_id, menu_id)
);

CREATE TABLE sys_role_dept (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  role_id BIGINT NOT NULL,
  dept_id BIGINT NOT NULL,
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_sys_role_dept PRIMARY KEY (id),
  CONSTRAINT uk_sys_role_dept UNIQUE (tenant_id, role_id, dept_id)
);

CREATE TABLE sys_login_log (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  user_id BIGINT NOT NULL DEFAULT 0,
  username VARCHAR(64),
  login_type VARCHAR(32) NOT NULL DEFAULT 'PASSWORD',
  success TINYINT NOT NULL DEFAULT 1,
  ip VARCHAR(64),
  user_agent VARCHAR(512),
  message VARCHAR(500),
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_sys_login_log PRIMARY KEY (id)
);

-- Stage 4 demo table: only the columns used by the data-scope demo entity.
CREATE TABLE crm_customer (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  customer_no VARCHAR(64) NOT NULL,
  customer_name VARCHAR(255) NOT NULL,
  owner_id BIGINT NOT NULL DEFAULT 0,
  dept_id BIGINT NOT NULL DEFAULT 0,
  status TINYINT NOT NULL DEFAULT 1,
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_crm_customer PRIMARY KEY (id),
  CONSTRAINT uk_crm_customer_no UNIQUE (tenant_id, customer_no)
);

-- Stage 3/4 auth seed. The admin hash is the Stage 1 seed for Admin@123456.
INSERT INTO sys_tenant (id, tenant_id, tenant_code, tenant_name, status, expire_at) VALUES
(1, 1, 'default', '默认租户', 1, '2099-12-31 23:59:59.000');
INSERT INTO sys_dept (id, tenant_id, parent_id, dept_name, sort_no, leader_id, status, path) VALUES
(1, 1, 0, '总部', 1, 1, 1, '/1/');
INSERT INTO sys_user (id, tenant_id, username, password, nickname, real_name, dept_id, mobile, email, status, deleted) VALUES
(1, 1, 'admin', '$2a$10$ilBaRYtUn3ZPx37oVpTngO9gEIGjjV2rROcwYZ7WRDgwW6atwGNNu', '超级管理员', '超级管理员', 1, '13800000000', 'admin@example.com', 1, 0);
INSERT INTO sys_role (id, tenant_id, role_code, role_name, data_scope, sort_no, status, deleted) VALUES
(1, 1, 'SUPER_ADMIN', '超级管理员', '1', 1, 1, 0);
INSERT INTO sys_user_role (id, tenant_id, user_id, role_id, deleted) VALUES
(1, 1, 1, 1, 0);
INSERT INTO sys_permission (id, tenant_id, permission_code, permission_name, module, resource, action, status, deleted) VALUES
(1, 1, 'dashboard:overview:view', '工作台查看', 'dashboard', 'overview', 'view', 1, 0),
(2, 1, 'system:user:list', '用户列表', 'system', 'user', 'list', 1, 0),
(3, 1, 'system:user:create', '用户新增', 'system', 'user', 'create', 1, 0),
(4, 1, 'system:user:update', '用户修改', 'system', 'user', 'update', 1, 0),
(5, 1, 'system:user:delete', '用户删除', 'system', 'user', 'delete', 1, 0),
(6, 1, 'system:user:reset', '用户重置密码', 'system', 'user', 'reset', 1, 0),
(7, 1, 'system:role:list', '角色列表', 'system', 'role', 'list', 1, 0),
(8, 1, 'system:role:create', '角色新增', 'system', 'role', 'create', 1, 0),
(9, 1, 'system:role:update', '角色修改', 'system', 'role', 'update', 1, 0),
(10, 1, 'system:role:delete', '角色删除', 'system', 'role', 'delete', 1, 0),
(11, 1, 'system:role:assign', '角色分配', 'system', 'role', 'assign', 1, 0),
(12, 1, 'system:menu:list', '菜单列表', 'system', 'menu', 'list', 1, 0),
(13, 1, 'system:menu:create', '菜单新增', 'system', 'menu', 'create', 1, 0),
(14, 1, 'system:menu:update', '菜单修改', 'system', 'menu', 'update', 1, 0),
(15, 1, 'system:menu:delete', '菜单删除', 'system', 'menu', 'delete', 1, 0),
(16, 1, 'system:dept:list', '部门列表', 'system', 'dept', 'list', 1, 0),
(17, 1, 'system:dept:create', '部门新增', 'system', 'dept', 'create', 1, 0),
(18, 1, 'system:dept:update', '部门修改', 'system', 'dept', 'update', 1, 0),
(19, 1, 'system:dept:delete', '部门删除', 'system', 'dept', 'delete', 1, 0),
(20, 1, 'system:permission:list', '权限点列表', 'system', 'permission', 'list', 1, 0),
(21, 1, 'system:dict:list', '字典类型查看', 'system', 'dict', 'list', 1, 0),
(22, 1, 'system:dict:create', '字典类型新增', 'system', 'dict', 'create', 1, 0),
(23, 1, 'system:dict:update', '字典类型修改', 'system', 'dict', 'update', 1, 0),
(24, 1, 'system:dict:delete', '字典类型删除', 'system', 'dict', 'delete', 1, 0),
(25, 1, 'system:dictdata:list', '字典数据查看', 'system', 'dictdata', 'list', 1, 0),
(26, 1, 'system:dictdata:create', '字典数据新增', 'system', 'dictdata', 'create', 1, 0),
(27, 1, 'system:dictdata:update', '字典数据修改', 'system', 'dictdata', 'update', 1, 0),
(28, 1, 'system:dictdata:delete', '字典数据删除', 'system', 'dictdata', 'delete', 1, 0),
(29, 1, 'system:config:list', '参数配置查看', 'system', 'config', 'list', 1, 0),
(30, 1, 'system:config:create', '参数配置新增', 'system', 'config', 'create', 1, 0),
(31, 1, 'system:config:update', '参数配置修改', 'system', 'config', 'update', 1, 0),
(32, 1, 'system:config:delete', '参数配置删除', 'system', 'config', 'delete', 1, 0),
(33, 1, 'system:audit:list', '审计日志查看', 'system', 'audit', 'list', 1, 0),
(34, 1, 'system:loginlog:list', '登录日志查看', 'system', 'loginlog', 'list', 1, 0);
INSERT INTO sys_role_permission (id, tenant_id, role_id, permission_id, deleted) VALUES
(1, 1, 1, 1, 0), (2, 1, 1, 2, 0), (3, 1, 1, 3, 0), (4, 1, 1, 4, 0), (5, 1, 1, 5, 0),
(6, 1, 1, 6, 0), (7, 1, 1, 7, 0), (8, 1, 1, 8, 0), (9, 1, 1, 9, 0), (10, 1, 1, 10, 0),
(11, 1, 1, 11, 0), (12, 1, 1, 12, 0), (13, 1, 1, 13, 0), (14, 1, 1, 14, 0), (15, 1, 1, 15, 0),
(16, 1, 1, 16, 0), (17, 1, 1, 17, 0), (18, 1, 1, 18, 0), (19, 1, 1, 19, 0), (20, 1, 1, 20, 0);
INSERT INTO sys_role_permission (id, tenant_id, role_id, permission_id, deleted) VALUES
(21, 1, 1, 21, 0), (22, 1, 1, 22, 0), (23, 1, 1, 23, 0), (24, 1, 1, 24, 0), (25, 1, 1, 25, 0),
(26, 1, 1, 26, 0), (27, 1, 1, 27, 0), (28, 1, 1, 28, 0), (29, 1, 1, 29, 0), (30, 1, 1, 30, 0),
(31, 1, 1, 31, 0), (32, 1, 1, 32, 0), (33, 1, 1, 33, 0), (34, 1, 1, 34, 0);
INSERT INTO sys_menu (id, tenant_id, parent_id, menu_name, menu_type, route_path, component_path, icon, permission_code, sort_no, visible, status, deleted) VALUES
(100, 1, 0, '工作台', 'C', '/dashboard', 'dashboard/index', 'Odometer', 'dashboard:overview:view', 10, 1, 1, 0),
(200, 1, 0, '系统管理', 'M', '/system', NULL, 'Setting', NULL, 20, 1, 1, 0),
(201, 1, 200, '用户管理', 'C', '/system/user', 'system/user/index', 'User', 'system:user:list', 10, 1, 1, 0),
(202, 1, 201, '新增用户', 'F', NULL, NULL, NULL, 'system:user:create', 10, 0, 1, 0),
(203, 1, 200, '角色管理', 'C', '/system/role', 'system/role/index', 'UserFilled', 'system:role:list', 20, 1, 1, 0),
(204, 1, 200, '字典管理', 'C', '/system/dict', 'system/dict/index', 'Collection', 'system:dict:list', 30, 1, 1, 0),
(205, 1, 200, '参数配置', 'C', '/system/config', 'system/config/index', 'Tools', 'system:config:list', 40, 1, 1, 0),
(206, 1, 200, '审计日志', 'C', '/system/audit', 'system/audit/index', 'Document', 'system:audit:list', 50, 1, 1, 0),
(207, 1, 200, '登录日志', 'C', '/system/loginlog', 'system/loginlog/index', 'List', 'system:loginlog:list', 60, 1, 1, 0);
INSERT INTO sys_role_menu (id, tenant_id, role_id, menu_id, deleted) VALUES
(1, 1, 1, 100, 0), (2, 1, 1, 200, 0), (3, 1, 1, 201, 0), (4, 1, 1, 202, 0), (5, 1, 1, 203, 0),
(6, 1, 1, 204, 0), (7, 1, 1, 205, 0), (8, 1, 1, 206, 0), (9, 1, 1, 207, 0);

-- Stage 6 dictionary seed for DictSelect/DictTag integration tests.
INSERT INTO sys_dict_type (id, tenant_id, dict_name, dict_type, status, deleted) VALUES
(1, 1, '用户状态', 'user_status', 1, 0),
(2, 1, '菜单类型', 'menu_type', 1, 0),
(3, 1, '数据权限范围', 'data_scope', 1, 0),
(4, 1, '性别', 'gender', 1, 0),
(5, 1, '操作结果', 'log_result', 1, 0),
(6, 1, '是否', 'yes_no', 1, 0);
INSERT INTO sys_dict_data (id, tenant_id, dict_type, dict_label, dict_value, css_class, is_default, sort_no, status, deleted) VALUES
(1, 1, 'user_status', '启用', '1', 'success', 1, 10, 1, 0),
(2, 1, 'user_status', '停用', '0', 'danger', 0, 20, 1, 0),
(3, 1, 'menu_type', '目录', 'M', 'info', 1, 10, 1, 0),
(4, 1, 'menu_type', '菜单', 'C', 'primary', 0, 20, 1, 0),
(5, 1, 'menu_type', '按钮', 'F', 'warning', 0, 30, 1, 0),
(6, 1, 'data_scope', '全部', '1', 'primary', 1, 10, 1, 0),
(7, 1, 'data_scope', '本部门', '2', 'success', 0, 20, 1, 0),
(8, 1, 'data_scope', '本部门及下级', '3', 'info', 0, 30, 1, 0),
(9, 1, 'data_scope', '仅本人', '4', 'warning', 0, 40, 1, 0),
(10, 1, 'data_scope', '自定义', '5', 'danger', 0, 50, 1, 0),
(11, 1, 'gender', '未知', '0', 'info', 1, 10, 1, 0),
(12, 1, 'gender', '男', '1', 'primary', 0, 20, 1, 0),
(13, 1, 'gender', '女', '2', 'danger', 0, 30, 1, 0),
(14, 1, 'log_result', '成功', '1', 'success', 1, 10, 1, 0),
(15, 1, 'log_result', '失败', '0', 'danger', 0, 20, 1, 0),
(16, 1, 'yes_no', '是', '1', 'primary', 1, 10, 1, 0),
(17, 1, 'yes_no', '否', '0', 'info', 0, 20, 1, 0);
