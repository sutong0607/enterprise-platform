DROP TABLE IF EXISTS sys_audit_log;
DROP TABLE IF EXISTS sys_config;
DROP TABLE IF EXISTS sys_login_log;
DROP TABLE IF EXISTS sys_role_menu;
DROP TABLE IF EXISTS sys_menu;
DROP TABLE IF EXISTS sys_role_permission;
DROP TABLE IF EXISTS sys_permission;
DROP TABLE IF EXISTS sys_user_role;
DROP TABLE IF EXISTS sys_role;
DROP TABLE IF EXISTS sys_user;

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

CREATE TABLE sys_user (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  username VARCHAR(64) NOT NULL,
  password VARCHAR(100) NOT NULL,
  nickname VARCHAR(64),
  real_name VARCHAR(64),
  dept_id BIGINT NOT NULL DEFAULT 0,
  mobile VARCHAR(32),
  email VARCHAR(128),
  avatar VARCHAR(512),
  status TINYINT NOT NULL DEFAULT 1,
  deleted TINYINT NOT NULL DEFAULT 0,
  CONSTRAINT pk_sys_user PRIMARY KEY (id),
  CONSTRAINT uk_sys_user_username UNIQUE (tenant_id, username)
);

CREATE TABLE sys_role (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  role_code VARCHAR(64) NOT NULL,
  role_name VARCHAR(64),
  status TINYINT NOT NULL DEFAULT 1,
  deleted TINYINT NOT NULL DEFAULT 0,
  CONSTRAINT pk_sys_role PRIMARY KEY (id)
);

CREATE TABLE sys_user_role (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  user_id BIGINT NOT NULL,
  role_id BIGINT NOT NULL,
  deleted TINYINT NOT NULL DEFAULT 0,
  CONSTRAINT pk_sys_user_role PRIMARY KEY (id)
);

CREATE TABLE sys_permission (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  permission_code VARCHAR(128) NOT NULL,
  permission_name VARCHAR(128),
  module VARCHAR(64),
  resource VARCHAR(64),
  action VARCHAR(64),
  status TINYINT NOT NULL DEFAULT 1,
  deleted TINYINT NOT NULL DEFAULT 0,
  CONSTRAINT pk_sys_permission PRIMARY KEY (id)
);

CREATE TABLE sys_role_permission (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  role_id BIGINT NOT NULL,
  permission_id BIGINT NOT NULL,
  deleted TINYINT NOT NULL DEFAULT 0,
  CONSTRAINT pk_sys_role_permission PRIMARY KEY (id)
);

CREATE TABLE sys_menu (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  parent_id BIGINT NOT NULL DEFAULT 0,
  menu_name VARCHAR(64) NOT NULL,
  menu_type CHAR(1) NOT NULL,
  route_path VARCHAR(255),
  component_path VARCHAR(255),
  icon VARCHAR(128),
  permission_code VARCHAR(128),
  sort_no INT NOT NULL DEFAULT 0,
  visible TINYINT NOT NULL DEFAULT 1,
  status TINYINT NOT NULL DEFAULT 1,
  deleted TINYINT NOT NULL DEFAULT 0,
  CONSTRAINT pk_sys_menu PRIMARY KEY (id)
);

CREATE TABLE sys_role_menu (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  role_id BIGINT NOT NULL,
  menu_id BIGINT NOT NULL,
  deleted TINYINT NOT NULL DEFAULT 0,
  CONSTRAINT pk_sys_role_menu PRIMARY KEY (id)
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

-- Stage 3 auth test seed. The admin hash is the same Stage 1 seed for Admin@123456.
INSERT INTO sys_user (id, tenant_id, username, password, nickname, real_name, dept_id, mobile, email, status, deleted) VALUES
(1, 1, 'admin', '$2a$10$ilBaRYtUn3ZPx37oVpTngO9gEIGjjV2rROcwYZ7WRDgwW6atwGNNu', '超级管理员', '超级管理员', 1, '13800000000', 'admin@example.com', 1, 0);
INSERT INTO sys_role (id, tenant_id, role_code, role_name, status, deleted) VALUES
(1, 1, 'SUPER_ADMIN', '超级管理员', 1, 0);
INSERT INTO sys_user_role (id, tenant_id, user_id, role_id, deleted) VALUES
(1, 1, 1, 1, 0);
INSERT INTO sys_permission (id, tenant_id, permission_code, permission_name, module, resource, action, status, deleted) VALUES
(1, 1, 'dashboard:overview:view', '工作台查看', 'dashboard', 'overview', 'view', 1, 0),
(2, 1, 'system:user:list', '用户管理查看', 'system', 'user', 'list', 1, 0),
(3, 1, 'system:user:create', '用户管理新增', 'system', 'user', 'create', 1, 0),
(4, 1, 'system:role:list', '角色管理查看', 'system', 'role', 'list', 1, 0);
INSERT INTO sys_role_permission (id, tenant_id, role_id, permission_id, deleted) VALUES
(1, 1, 1, 1, 0),
(2, 1, 1, 2, 0),
(3, 1, 1, 3, 0),
(4, 1, 1, 4, 0);
INSERT INTO sys_menu (id, tenant_id, parent_id, menu_name, menu_type, route_path, component_path, icon, permission_code, sort_no, visible, status, deleted) VALUES
(100, 1, 0, '工作台', 'C', '/dashboard', 'dashboard/index', 'Odometer', 'dashboard:overview:view', 10, 1, 1, 0),
(200, 1, 0, '系统管理', 'M', '/system', NULL, 'Setting', NULL, 20, 1, 1, 0),
(201, 1, 200, '用户管理', 'C', '/system/user', 'system/user/index', 'User', 'system:user:list', 10, 1, 1, 0),
(202, 1, 201, '新增用户', 'F', NULL, NULL, NULL, 'system:user:create', 10, 0, 1, 0),
(203, 1, 200, '角色管理', 'C', '/system/role', 'system/role/index', 'UserFilled', 'system:role:list', 20, 1, 1, 0);
INSERT INTO sys_role_menu (id, tenant_id, role_id, menu_id, deleted) VALUES
(1, 1, 1, 100, 0),
(2, 1, 1, 200, 0),
(3, 1, 1, 201, 0),
(4, 1, 1, 202, 0),
(5, 1, 1, 203, 0);
