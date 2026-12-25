DROP TABLE IF EXISTS sys_tenant_archive;
DROP TABLE IF EXISTS billing_plan;
DROP TABLE IF EXISTS billing_plan_quota;
DROP TABLE IF EXISTS billing_subscription;
DROP TABLE IF EXISTS billing_subscription_quota;
DROP TABLE IF EXISTS billing_usage;
DROP TABLE IF EXISTS billing_bill;
DROP TABLE IF EXISTS billing_bill_item;
DROP TABLE IF EXISTS billing_invoice;
DROP TABLE IF EXISTS billing_payment;
DROP TABLE IF EXISTS billing_payment_callback_log;
DROP TABLE IF EXISTS billing_event;
DROP TABLE IF EXISTS report_snapshot;
DROP TABLE IF EXISTS kb_doc_version;
DROP TABLE IF EXISTS kb_doc;
DROP TABLE IF EXISTS kb_space;
DROP TABLE IF EXISTS open_webhook_delivery;
DROP TABLE IF EXISTS open_webhook;
DROP TABLE IF EXISTS open_oauth_token;
DROP TABLE IF EXISTS open_oauth_code;
DROP TABLE IF EXISTS open_app;
DROP TABLE IF EXISTS search_document;
DROP TABLE IF EXISTS report_subscription;
DROP TABLE IF EXISTS report_widget;
DROP TABLE IF EXISTS report_dashboard;
DROP TABLE IF EXISTS report_access_rule;
DROP TABLE IF EXISTS report_dataset;
DROP TABLE IF EXISTS wf_task_record;
DROP TABLE IF EXISTS wf_task;
DROP TABLE IF EXISTS wf_node_exec;
DROP TABLE IF EXISTS form_instance_field;
DROP TABLE IF EXISTS form_instance;
DROP TABLE IF EXISTS wf_instance;
DROP TABLE IF EXISTS wf_def;
DROP TABLE IF EXISTS wf_form_def;
DROP TABLE IF EXISTS crm_import_error;
DROP TABLE IF EXISTS crm_async_job;
DROP TABLE IF EXISTS crm_opportunity_approval;
DROP TABLE IF EXISTS crm_opportunity_stage_log;
DROP TABLE IF EXISTS crm_customer_transfer;
DROP TABLE IF EXISTS crm_follow_up;
DROP TABLE IF EXISTS crm_opportunity;
DROP TABLE IF EXISTS crm_contact;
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
  contact_name VARCHAR(64),
  contact_phone VARCHAR(32),
  contact_email VARCHAR(128),
  status TINYINT NOT NULL DEFAULT 1,
  expire_at DATETIME(3),
  max_user_count INT NOT NULL DEFAULT 0,
  package_code VARCHAR(64) NOT NULL DEFAULT 'STANDARD',
  remark VARCHAR(500),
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
  mobile VARCHAR(255),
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

-- Stage 10: full CRM tables (V3/V5 schema + Stage 10 V10 additions) for H2 tests.
CREATE TABLE crm_customer (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  customer_no VARCHAR(64) NOT NULL,
  customer_name VARCHAR(255) NOT NULL,
  short_name VARCHAR(128),
  customer_type TINYINT NOT NULL DEFAULT 1,
  industry VARCHAR(64),
  customer_level VARCHAR(16),
  customer_source VARCHAR(64),
  phone VARCHAR(32),
  email VARCHAR(128),
  website VARCHAR(255),
  address VARCHAR(500),
  owner_id BIGINT NOT NULL DEFAULT 0,
  dept_id BIGINT NOT NULL DEFAULT 0,
  status TINYINT NOT NULL DEFAULT 1,
  last_contact_at DATETIME(3),
  remark VARCHAR(1000),
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_crm_customer PRIMARY KEY (id),
  CONSTRAINT uk_crm_customer_no UNIQUE (tenant_id, customer_no)
);

CREATE TABLE crm_contact (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  customer_id BIGINT NOT NULL,
  contact_name VARCHAR(128) NOT NULL,
  title VARCHAR(64),
  mobile VARCHAR(32),
  email VARCHAR(128),
  gender TINYINT NOT NULL DEFAULT 0,
  is_primary TINYINT NOT NULL DEFAULT 0,
  remark VARCHAR(500),
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_crm_contact PRIMARY KEY (id)
);

CREATE TABLE crm_opportunity (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  customer_id BIGINT NOT NULL,
  opportunity_no VARCHAR(64) NOT NULL,
  opportunity_name VARCHAR(255) NOT NULL,
  owner_id BIGINT NOT NULL DEFAULT 0,
  dept_id BIGINT NOT NULL DEFAULT 0,
  stage VARCHAR(32) NOT NULL DEFAULT 'LEAD',
  amount DECIMAL(18, 4) NOT NULL DEFAULT 0,
  currency CHAR(3) NOT NULL DEFAULT 'CNY',
  win_rate INT NOT NULL DEFAULT 0,
  expected_close_at DATETIME(3),
  status VARCHAR(16) NOT NULL DEFAULT 'OPEN',
  description TEXT,
  next_follow_at DATETIME(3),
  discount_rate DECIMAL(5, 2),
  contract_no VARCHAR(64),
  contract_amount DECIMAL(18, 4),
  approval_status VARCHAR(16),
  approval_instance_id BIGINT,
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_crm_opportunity PRIMARY KEY (id),
  CONSTRAINT uk_crm_opportunity_no UNIQUE (tenant_id, opportunity_no)
);

CREATE TABLE crm_follow_up (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  customer_id BIGINT NOT NULL,
  contact_id BIGINT NOT NULL DEFAULT 0,
  opportunity_id BIGINT NOT NULL DEFAULT 0,
  follow_user_id BIGINT NOT NULL DEFAULT 0,
  follow_type VARCHAR(32) NOT NULL DEFAULT 'PHONE',
  content TEXT NOT NULL,
  next_follow_at DATETIME(3),
  result VARCHAR(500),
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_crm_follow_up PRIMARY KEY (id)
);

CREATE TABLE crm_customer_transfer (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  customer_id BIGINT NOT NULL,
  transfer_type VARCHAR(16) NOT NULL DEFAULT 'ASSIGN',
  from_owner_id BIGINT NOT NULL DEFAULT 0,
  to_owner_id BIGINT NOT NULL DEFAULT 0,
  from_dept_id BIGINT NOT NULL DEFAULT 0,
  to_dept_id BIGINT NOT NULL DEFAULT 0,
  reason VARCHAR(255),
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_crm_customer_transfer PRIMARY KEY (id)
);

CREATE TABLE crm_opportunity_stage_log (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  opportunity_id BIGINT NOT NULL,
  from_stage VARCHAR(32),
  to_stage VARCHAR(32) NOT NULL,
  from_status VARCHAR(16),
  to_status VARCHAR(16) NOT NULL,
  remark VARCHAR(255),
  operator_id BIGINT NOT NULL DEFAULT 0,
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_crm_opportunity_stage_log PRIMARY KEY (id)
);

CREATE TABLE crm_opportunity_approval (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  opportunity_id BIGINT NOT NULL,
  instance_id BIGINT NOT NULL,
  def_key VARCHAR(64) NOT NULL,
  form_key VARCHAR(64),
  business_key VARCHAR(128) NOT NULL,
  discount_rate DECIMAL(5, 2),
  contract_no VARCHAR(64),
  contract_amount DECIMAL(18, 4),
  status VARCHAR(16) NOT NULL DEFAULT 'RUNNING',
  remark VARCHAR(500),
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_crm_opportunity_approval PRIMARY KEY (id),
  CONSTRAINT uk_crm_opp_approval_instance UNIQUE (tenant_id, instance_id)
);

CREATE TABLE crm_async_job (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  job_type VARCHAR(32) NOT NULL,
  status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
  file_name VARCHAR(255),
  result_file_name VARCHAR(255),
  total_rows INT NOT NULL DEFAULT 0,
  processed_rows INT NOT NULL DEFAULT 0,
  success_rows INT NOT NULL DEFAULT 0,
  failed_rows INT NOT NULL DEFAULT 0,
  params_json TEXT,
  error_message VARCHAR(1000),
  file_data BLOB,
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_crm_async_job PRIMARY KEY (id)
);

CREATE TABLE crm_import_error (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  job_id BIGINT NOT NULL,
  row_no INT NOT NULL,
  field_name VARCHAR(64),
  message VARCHAR(500) NOT NULL,
  raw_row VARCHAR(1000),
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_crm_import_error PRIMARY KEY (id)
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

-- ================= Stage 7: file center / message center / scheduler =================

DROP TABLE IF EXISTS sys_file_upload;
DROP TABLE IF EXISTS sys_file;
DROP TABLE IF EXISTS sys_notification_preference;
DROP TABLE IF EXISTS sys_notification;
DROP TABLE IF EXISTS sys_notification_template;
DROP TABLE IF EXISTS sys_job_log;
DROP TABLE IF EXISTS sys_job;

CREATE TABLE sys_file (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  file_name VARCHAR(255) NOT NULL,
  original_name VARCHAR(255) NOT NULL,
  bucket VARCHAR(128) NOT NULL,
  object_key VARCHAR(512) NOT NULL,
  url VARCHAR(1000),
  file_size BIGINT NOT NULL DEFAULT 0,
  content_type VARCHAR(128),
  extension VARCHAR(32),
  sha256 CHAR(64),
  storage_type VARCHAR(32) NOT NULL DEFAULT 'MINIO',
  is_public TINYINT NOT NULL DEFAULT 0,
  upload_status VARCHAR(16) NOT NULL DEFAULT 'SUCCESS',
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_sys_file PRIMARY KEY (id)
);

CREATE TABLE sys_file_upload (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  upload_id VARCHAR(128) NOT NULL,
  mode VARCHAR(16) NOT NULL,
  file_id BIGINT NOT NULL DEFAULT 0,
  storage_upload_id VARCHAR(512),
  bucket VARCHAR(128) NOT NULL,
  object_key VARCHAR(512) NOT NULL,
  original_name VARCHAR(255) NOT NULL,
  file_size BIGINT NOT NULL DEFAULT 0,
  content_type VARCHAR(128),
  extension VARCHAR(32),
  chunk_size BIGINT NOT NULL DEFAULT 0,
  total_chunks INT NOT NULL DEFAULT 0,
  sha256 CHAR(64),
  status VARCHAR(16) NOT NULL DEFAULT 'INIT',
  expires_at DATETIME(3),
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_sys_file_upload PRIMARY KEY (id),
  CONSTRAINT uk_file_upload UNIQUE (tenant_id, upload_id)
);

CREATE TABLE sys_notification (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  receiver_id BIGINT NOT NULL,
  sender_id BIGINT NOT NULL DEFAULT 0,
  notification_type VARCHAR(32) NOT NULL DEFAULT 'SYSTEM',
  channel VARCHAR(32) NOT NULL DEFAULT 'SITE',
  title VARCHAR(255) NOT NULL,
  content TEXT NOT NULL,
  link_url VARCHAR(512),
  is_read TINYINT NOT NULL DEFAULT 0,
  read_at DATETIME(3),
  biz_type VARCHAR(64),
  biz_id BIGINT NOT NULL DEFAULT 0,
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_sys_notification PRIMARY KEY (id)
);

CREATE TABLE sys_notification_template (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  template_code VARCHAR(100) NOT NULL,
  template_name VARCHAR(128) NOT NULL,
  channel VARCHAR(32) NOT NULL DEFAULT 'SITE',
  title_template VARCHAR(255) NOT NULL,
  content_template TEXT NOT NULL,
  status TINYINT NOT NULL DEFAULT 1,
  remark VARCHAR(500),
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_sys_notification_template PRIMARY KEY (id),
  CONSTRAINT uk_notification_template UNIQUE (tenant_id, template_code)
);

CREATE TABLE sys_notification_preference (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  user_id BIGINT NOT NULL,
  notification_type VARCHAR(32) NOT NULL,
  channel VARCHAR(16) NOT NULL,
  enabled TINYINT NOT NULL DEFAULT 1,
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_sys_notification_preference PRIMARY KEY (id),
  CONSTRAINT uk_notification_pref UNIQUE (tenant_id, user_id, notification_type, channel)
);

CREATE TABLE sys_job (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  job_name VARCHAR(128) NOT NULL,
  job_group VARCHAR(64) NOT NULL DEFAULT 'DEFAULT',
  invoke_target VARCHAR(512) NOT NULL,
  cron_expression VARCHAR(128) NOT NULL,
  misfire_policy VARCHAR(32) NOT NULL DEFAULT 'DEFAULT',
  concurrent_flag TINYINT NOT NULL DEFAULT 1,
  status TINYINT NOT NULL DEFAULT 1,
  next_run_at DATETIME(3),
  last_run_at DATETIME(3),
  retry_count INT NOT NULL DEFAULT 0,
  retry_interval_seconds INT NOT NULL DEFAULT 0,
  remark VARCHAR(500),
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_sys_job PRIMARY KEY (id)
);

CREATE TABLE sys_job_log (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  job_id BIGINT NOT NULL,
  job_name VARCHAR(128) NOT NULL,
  job_group VARCHAR(64) NOT NULL DEFAULT 'DEFAULT',
  attempt INT NOT NULL DEFAULT 1,
  retry_of BIGINT,
  trigger_type VARCHAR(16) NOT NULL DEFAULT 'MANUAL',
  invoke_target VARCHAR(512) NOT NULL,
  success TINYINT NOT NULL DEFAULT 1,
  message VARCHAR(2000),
  start_at DATETIME(3) NOT NULL,
  end_at DATETIME(3),
  duration_ms BIGINT NOT NULL DEFAULT 0,
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_sys_job_log PRIMARY KEY (id)
);

-- Stage 7 permissions granted to SUPER_ADMIN (test role 1).
INSERT INTO sys_permission (id, tenant_id, permission_code, permission_name, module, resource, action, status, deleted) VALUES
(35, 1, 'system:audit:export', '审计日志-导出', 'system', 'audit', 'export', 1, 0),
(36, 1, 'system:loginlog:export', '登录日志-导出', 'system', 'loginlog', 'export', 1, 0),
(37, 1, 'ops:file:list', '文件管理查看', 'ops', 'file', 'list', 1, 0),
(38, 1, 'ops:file:upload', '文件管理-上传', 'ops', 'file', 'upload', 1, 0),
(39, 1, 'ops:file:download', '文件管理-下载', 'ops', 'file', 'download', 1, 0),
(40, 1, 'ops:file:delete', '文件管理-删除', 'ops', 'file', 'delete', 1, 0),
(41, 1, 'ops:file:restore', '文件管理-恢复', 'ops', 'file', 'restore', 1, 0),
(42, 1, 'ops:file:purge', '文件管理-彻底删除', 'ops', 'file', 'purge', 1, 0),
(43, 1, 'ops:notification:list', '消息通知查看', 'ops', 'notification', 'list', 1, 0),
(44, 1, 'ops:notification:send', '消息通知-发送', 'ops', 'notification', 'send', 1, 0),
(45, 1, 'ops:notification:read', '消息通知-标记已读', 'ops', 'notification', 'read', 1, 0),
(46, 1, 'ops:notification:settings', '通知设置查看', 'ops', 'notification', 'settings', 1, 0),
(47, 1, 'ops:template:list', '通知模板查看', 'ops', 'template', 'list', 1, 0),
(48, 1, 'ops:template:create', '通知模板-新增', 'ops', 'template', 'create', 1, 0),
(49, 1, 'ops:template:update', '通知模板-修改', 'ops', 'template', 'update', 1, 0),
(50, 1, 'ops:template:delete', '通知模板-删除', 'ops', 'template', 'delete', 1, 0),
(51, 1, 'ops:job:list', '定时任务查看', 'ops', 'job', 'list', 1, 0),
(52, 1, 'ops:job:create', '定时任务-新增', 'ops', 'job', 'create', 1, 0),
(53, 1, 'ops:job:update', '定时任务-修改', 'ops', 'job', 'update', 1, 0),
(54, 1, 'ops:job:delete', '定时任务-删除', 'ops', 'job', 'delete', 1, 0),
(55, 1, 'ops:job:execute', '定时任务-执行', 'ops', 'job', 'execute', 1, 0),
(56, 1, 'ops:job:log', '定时任务-日志', 'ops', 'job', 'log', 1, 0);

INSERT INTO sys_role_permission (id, tenant_id, role_id, permission_id, deleted) VALUES
(35, 1, 1, 35, 0), (36, 1, 1, 36, 0), (37, 1, 1, 37, 0), (38, 1, 1, 38, 0),
(39, 1, 1, 39, 0), (40, 1, 1, 40, 0), (41, 1, 1, 41, 0), (42, 1, 1, 42, 0),
(43, 1, 1, 43, 0), (44, 1, 1, 44, 0), (45, 1, 1, 45, 0), (46, 1, 1, 46, 0),
(47, 1, 1, 47, 0), (48, 1, 1, 48, 0), (49, 1, 1, 49, 0), (50, 1, 1, 50, 0),
(51, 1, 1, 51, 0), (52, 1, 1, 52, 0), (53, 1, 1, 53, 0), (54, 1, 1, 54, 0),
(55, 1, 1, 55, 0), (56, 1, 1, 56, 0);

-- Stage 7 notification_type dictionary.
INSERT INTO sys_dict_type (id, tenant_id, dict_name, dict_type, status, deleted) VALUES
(7, 1, '通知类型', 'notification_type', 1, 0);
INSERT INTO sys_dict_data (id, tenant_id, dict_type, dict_label, dict_value, css_class, is_default, sort_no, status, deleted) VALUES
(18, 1, 'notification_type', '系统通知', 'SYSTEM', 'primary', 1, 10, 1, 0),
(19, 1, 'notification_type', '待办提醒', 'TODO', 'warning', 0, 20, 1, 0),
(20, 1, 'notification_type', '公告', 'ANNOUNCEMENT', 'success', 0, 30, 1, 0);


-- ================= Stage 8: workflow engine =================

CREATE TABLE wf_form_def (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  form_key VARCHAR(64) NOT NULL,
  form_name VARCHAR(128) NOT NULL,
  form_version INT NOT NULL DEFAULT 1,
  status VARCHAR(16) NOT NULL DEFAULT 'DRAFT',
  active_key VARCHAR(64),
  schema_json TEXT NOT NULL,
  layout_json TEXT,
  remark VARCHAR(500),
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_wf_form_def PRIMARY KEY (id),
  CONSTRAINT uk_wf_form_version UNIQUE (tenant_id, form_key, form_version),
  CONSTRAINT uk_wf_form_active UNIQUE (tenant_id, active_key)
);

CREATE TABLE wf_def (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  def_key VARCHAR(64) NOT NULL,
  def_name VARCHAR(128) NOT NULL,
  def_version INT NOT NULL DEFAULT 1,
  status VARCHAR(16) NOT NULL DEFAULT 'DRAFT',
  active_key VARCHAR(64),
  definition_json TEXT NOT NULL,
  remark VARCHAR(500),
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_wf_def PRIMARY KEY (id),
  CONSTRAINT uk_wf_def_version UNIQUE (tenant_id, def_key, def_version),
  CONSTRAINT uk_wf_def_active UNIQUE (tenant_id, active_key)
);

CREATE TABLE wf_instance (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  def_id BIGINT NOT NULL,
  def_key VARCHAR(64) NOT NULL,
  def_version INT NOT NULL,
  business_key VARCHAR(128) NOT NULL,
  business_type VARCHAR(64),
  title VARCHAR(255) NOT NULL,
  status VARCHAR(16) NOT NULL DEFAULT 'RUNNING',
  current_node_key VARCHAR(64),
  current_node_name VARCHAR(128),
  form_data TEXT,
  variables_json TEXT,
  form_key VARCHAR(64),
  form_version INT,
  form_instance_id BIGINT,
  started_by BIGINT NOT NULL DEFAULT 0,
  started_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  ended_at DATETIME(3),
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_wf_instance PRIMARY KEY (id),
  CONSTRAINT uk_wf_instance_business UNIQUE (tenant_id, def_id, business_key),
  CONSTRAINT uk_wf_instance_key_business UNIQUE (tenant_id, def_key, business_key)
);

CREATE TABLE wf_node_exec (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  instance_id BIGINT NOT NULL,
  node_key VARCHAR(64) NOT NULL,
  node_name VARCHAR(128) NOT NULL,
  node_type VARCHAR(16) NOT NULL,
  visit_no INT NOT NULL DEFAULT 1,
  status VARCHAR(16) NOT NULL DEFAULT 'RUNNING',
  approve_mode VARCHAR(16),
  required_count INT NOT NULL DEFAULT 0,
  approve_count INT NOT NULL DEFAULT 0,
  entered_at DATETIME(3) NOT NULL,
  finished_at DATETIME(3),
  due_at DATETIME(3),
  timeout_action VARCHAR(16),
  reminded_at DATETIME(3),
  timeout_at DATETIME(3),
  branch_target VARCHAR(64),
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_wf_node_exec PRIMARY KEY (id),
  CONSTRAINT uk_wf_node_visit UNIQUE (tenant_id, instance_id, node_key, visit_no)
);

CREATE TABLE wf_task (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  instance_id BIGINT NOT NULL,
  node_exec_id BIGINT NOT NULL DEFAULT 0,
  def_id BIGINT NOT NULL,
  node_key VARCHAR(64) NOT NULL,
  node_name VARCHAR(128) NOT NULL,
  task_name VARCHAR(128) NOT NULL,
  assignee_id BIGINT NOT NULL DEFAULT 0,
  assignee_type VARCHAR(32) NOT NULL DEFAULT 'USER',
  candidate_json TEXT,
  approve_mode VARCHAR(16) NOT NULL DEFAULT 'ANY',
  approve_count INT NOT NULL DEFAULT 0,
  required_count INT NOT NULL DEFAULT 1,
  status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
  due_at DATETIME(3),
  finished_at DATETIME(3),
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_wf_task PRIMARY KEY (id)
);

CREATE TABLE wf_task_record (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  instance_id BIGINT NOT NULL,
  task_id BIGINT NOT NULL,
  node_key VARCHAR(64),
  node_name VARCHAR(128),
  action VARCHAR(32) NOT NULL,
  operator_id BIGINT NOT NULL DEFAULT 0,
  operator_name VARCHAR(64),
  comment VARCHAR(1000),
  target_user_id BIGINT NOT NULL DEFAULT 0,
  attachment_json TEXT,
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_wf_task_record PRIMARY KEY (id)
);

CREATE TABLE form_instance (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  form_key VARCHAR(64) NOT NULL,
  form_name VARCHAR(128) NOT NULL,
  form_version INT NOT NULL,
  business_key VARCHAR(128) NOT NULL,
  data_json TEXT NOT NULL,
  status VARCHAR(16) NOT NULL DEFAULT 'SUBMITTED',
  wf_instance_id BIGINT,
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_form_instance PRIMARY KEY (id)
);

CREATE TABLE form_instance_field (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  instance_id BIGINT NOT NULL,
  field_key VARCHAR(64) NOT NULL,
  value_text VARCHAR(1000),
  value_number DECIMAL(38, 10),
  value_date DATETIME(3),
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_form_instance_field PRIMARY KEY (id),
  CONSTRAINT uk_form_field_instance_key UNIQUE (tenant_id, instance_id, field_key)
);

-- Stage 8 reuses V4 workflow:* permission codes; the H2 fixture adds them for SUPER_ADMIN (role 1).
INSERT INTO sys_permission (id, tenant_id, permission_code, permission_name, module, resource, action, status, deleted) VALUES
(57, 1, 'workflow:definition:list', '流程定义查看', 'workflow', 'definition', 'list', 1, 0),
(58, 1, 'workflow:definition:create', '流程定义-新增', 'workflow', 'definition', 'create', 1, 0),
(59, 1, 'workflow:definition:update', '流程定义-修改', 'workflow', 'definition', 'update', 1, 0),
(60, 1, 'workflow:definition:delete', '流程定义-删除', 'workflow', 'definition', 'delete', 1, 0),
(61, 1, 'workflow:definition:publish', '流程定义-发布', 'workflow', 'definition', 'publish', 1, 0),
(62, 1, 'workflow:instance:list', '流程实例查看', 'workflow', 'instance', 'list', 1, 0),
(63, 1, 'workflow:instance:start', '流程实例-发起', 'workflow', 'instance', 'start', 1, 0),
(64, 1, 'workflow:instance:cancel', '流程实例-撤回', 'workflow', 'instance', 'cancel', 1, 0),
(65, 1, 'workflow:task:list', '待办任务查看', 'workflow', 'task', 'list', 1, 0),
(66, 1, 'workflow:task:approve', '待办任务-通过', 'workflow', 'task', 'approve', 1, 0),
(67, 1, 'workflow:task:reject', '待办任务-驳回', 'workflow', 'task', 'reject', 1, 0),
(68, 1, 'workflow:task:transfer', '待办任务-转交', 'workflow', 'task', 'transfer', 1, 0),
(69, 1, 'workflow:task:addsign', '待办任务-加签', 'workflow', 'task', 'addsign', 1, 0),
(70, 1, 'workflow:task:withdraw', '待办任务-撤回', 'workflow', 'task', 'withdraw', 1, 0);

INSERT INTO sys_role_permission (id, tenant_id, role_id, permission_id, deleted) VALUES
(57, 1, 1, 57, 0), (58, 1, 1, 58, 0), (59, 1, 1, 59, 0), (60, 1, 1, 60, 0),
(61, 1, 1, 61, 0), (62, 1, 1, 62, 0), (63, 1, 1, 63, 0), (64, 1, 1, 64, 0),
(65, 1, 1, 65, 0), (66, 1, 1, 66, 0), (67, 1, 1, 67, 0), (68, 1, 1, 68, 0),
(69, 1, 1, 69, 0), (70, 1, 1, 70, 0);

-- Stage 9: form engine permissions (V4 form:definition:* codes + new instance/task-edit codes).
INSERT INTO sys_permission (id, tenant_id, permission_code, permission_name, module, resource, action, status, deleted) VALUES
(71, 1, 'form:definition:list', '表单定义查看', 'form', 'definition', 'list', 1, 0),
(72, 1, 'form:definition:create', '表单定义-新增', 'form', 'definition', 'create', 1, 0),
(73, 1, 'form:definition:update', '表单定义-修改', 'form', 'definition', 'update', 1, 0),
(74, 1, 'form:definition:delete', '表单定义-删除', 'form', 'definition', 'delete', 1, 0),
(75, 1, 'form:definition:publish', '表单定义-发布', 'form', 'definition', 'publish', 1, 0),
(76, 1, 'form:instance:list', '表单实例查看', 'form', 'instance', 'list', 1, 0),
(77, 1, 'form:instance:detail', '表单实例详情', 'form', 'instance', 'detail', 1, 0),
(78, 1, 'workflow:task:editform', '待办任务-修改表单', 'workflow', 'task', 'editform', 1, 0);

INSERT INTO sys_role_permission (id, tenant_id, role_id, permission_id, deleted) VALUES
(71, 1, 1, 71, 0), (72, 1, 1, 72, 0), (73, 1, 1, 73, 0), (74, 1, 1, 74, 0),
(75, 1, 1, 75, 0), (76, 1, 1, 76, 0), (77, 1, 1, 77, 0), (78, 1, 1, 78, 0);

INSERT INTO sys_dict_type (id, tenant_id, dict_name, dict_type, status, deleted) VALUES
(8, 1, '表单实例状态', 'form_instance_status', 1, 0);
INSERT INTO sys_dict_data (id, tenant_id, dict_type, dict_label, dict_value, css_class, is_default, sort_no, status, deleted) VALUES
(21, 1, 'form_instance_status', '已提交', 'SUBMITTED', 'primary', 1, 10, 1, 0);

-- Stage 10: CRM business module permissions (18 V4 codes + 4 new capability codes).
INSERT INTO sys_permission (id, tenant_id, permission_code, permission_name, module, resource, action, status, deleted) VALUES
(79, 1, 'crm:customer:list', '客户管理查看', 'crm', 'customer', 'list', 1, 0),
(80, 1, 'crm:customer:create', '客户管理-新增', 'crm', 'customer', 'create', 1, 0),
(81, 1, 'crm:customer:update', '客户管理-修改', 'crm', 'customer', 'update', 1, 0),
(82, 1, 'crm:customer:delete', '客户管理-删除', 'crm', 'customer', 'delete', 1, 0),
(83, 1, 'crm:customer:assign', '客户管理-分配', 'crm', 'customer', 'assign', 1, 0),
(84, 1, 'crm:customer:export', '客户管理-导出', 'crm', 'customer', 'export', 1, 0),
(85, 1, 'crm:contact:list', '联系人查看', 'crm', 'contact', 'list', 1, 0),
(86, 1, 'crm:contact:create', '联系人-新增', 'crm', 'contact', 'create', 1, 0),
(87, 1, 'crm:contact:update', '联系人-修改', 'crm', 'contact', 'update', 1, 0),
(88, 1, 'crm:contact:delete', '联系人-删除', 'crm', 'contact', 'delete', 1, 0),
(89, 1, 'crm:opportunity:list', '商机管理查看', 'crm', 'opportunity', 'list', 1, 0),
(90, 1, 'crm:opportunity:create', '商机管理-新增', 'crm', 'opportunity', 'create', 1, 0),
(91, 1, 'crm:opportunity:update', '商机管理-修改', 'crm', 'opportunity', 'update', 1, 0),
(92, 1, 'crm:opportunity:delete', '商机管理-删除', 'crm', 'opportunity', 'delete', 1, 0),
(93, 1, 'crm:followup:list', '跟进记录查看', 'crm', 'followup', 'list', 1, 0),
(94, 1, 'crm:followup:create', '跟进记录-新增', 'crm', 'followup', 'create', 1, 0),
(95, 1, 'crm:followup:update', '跟进记录-修改', 'crm', 'followup', 'update', 1, 0),
(96, 1, 'crm:followup:delete', '跟进记录-删除', 'crm', 'followup', 'delete', 1, 0),
(97, 1, 'crm:customer:import', '客户管理-导入', 'crm', 'customer', 'import', 1, 0),
(98, 1, 'crm:customer:transfer', '客户管理-转移', 'crm', 'customer', 'transfer', 1, 0),
(99, 1, 'crm:opportunity:stage', '商机管理-阶段流转', 'crm', 'opportunity', 'stage', 1, 0),
(100, 1, 'crm:opportunity:approval', '商机管理-发起审批', 'crm', 'opportunity', 'approval', 1, 0);

INSERT INTO sys_role_permission (id, tenant_id, role_id, permission_id, deleted) VALUES
(79, 1, 1, 79, 0), (80, 1, 1, 80, 0), (81, 1, 1, 81, 0), (82, 1, 1, 82, 0),
(83, 1, 1, 83, 0), (84, 1, 1, 84, 0), (85, 1, 1, 85, 0), (86, 1, 1, 86, 0),
(87, 1, 1, 87, 0), (88, 1, 1, 88, 0), (89, 1, 1, 89, 0), (90, 1, 1, 90, 0),
(91, 1, 1, 91, 0), (92, 1, 1, 92, 0), (93, 1, 1, 93, 0), (94, 1, 1, 94, 0),
(95, 1, 1, 95, 0), (96, 1, 1, 96, 0), (97, 1, 1, 97, 0), (98, 1, 1, 98, 0),
(99, 1, 1, 99, 0), (100, 1, 1, 100, 0);

-- Stage 11 report tables (H2 mirror of V11__report_dashboard.sql, comments/index names dropped).
CREATE TABLE report_dataset (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  dataset_name VARCHAR(128) NOT NULL,
  description VARCHAR(500),
  sql_template CLOB NOT NULL,
  params_json CLOB,
  fields_json CLOB,
  timeout_seconds INT NOT NULL DEFAULT 15,
  max_rows INT NOT NULL DEFAULT 1000,
  cache_seconds INT NOT NULL DEFAULT 0,
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_report_dataset PRIMARY KEY (id)
);

CREATE TABLE report_access_rule (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  dataset_id BIGINT NOT NULL,
  role_id BIGINT NOT NULL,
  rule_type VARCHAR(16) NOT NULL DEFAULT 'ALL',
  row_column VARCHAR(128),
  filter_expr VARCHAR(1000),
  hidden_columns VARCHAR(1000),
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_report_access_rule PRIMARY KEY (id),
  CONSTRAINT uk_report_rule_role UNIQUE (tenant_id, dataset_id, role_id)
);

CREATE TABLE report_dashboard (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  dashboard_name VARCHAR(128) NOT NULL,
  description VARCHAR(500),
  grid_cols INT NOT NULL DEFAULT 12,
  status VARCHAR(16) NOT NULL DEFAULT 'DRAFT',
  visible_roles_json CLOB,
  share_enabled TINYINT NOT NULL DEFAULT 0,
  share_token VARCHAR(64),
  refresh_seconds INT NOT NULL DEFAULT 0,
  cache_seconds INT NOT NULL DEFAULT 60,
  published_at DATETIME(3),
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_report_dashboard PRIMARY KEY (id),
  CONSTRAINT uk_report_dashboard_share UNIQUE (share_token)
);

CREATE TABLE report_widget (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  dashboard_id BIGINT NOT NULL,
  title VARCHAR(128) NOT NULL,
  widget_type VARCHAR(16) NOT NULL,
  dataset_id BIGINT NOT NULL,
  params_json CLOB,
  field_map_json CLOB,
  options_json CLOB,
  pos_x INT NOT NULL DEFAULT 0,
  pos_y INT NOT NULL DEFAULT 0,
  width INT NOT NULL DEFAULT 4,
  height INT NOT NULL DEFAULT 4,
  sort_no INT NOT NULL DEFAULT 0,
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_report_widget PRIMARY KEY (id)
);

CREATE TABLE report_subscription (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  subscription_name VARCHAR(128) NOT NULL,
  target_type VARCHAR(16) NOT NULL,
  target_id BIGINT NOT NULL,
  cron_expression VARCHAR(128) NOT NULL,
  recipients_json CLOB NOT NULL,
  channels VARCHAR(64) NOT NULL DEFAULT 'SITE',
  params_json CLOB,
  enabled TINYINT NOT NULL DEFAULT 1,
  job_id BIGINT,
  last_run_at DATETIME(3),
  last_status VARCHAR(16),
  last_message VARCHAR(1000),
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_report_subscription PRIMARY KEY (id)
);

CREATE TABLE report_snapshot (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  subscription_id BIGINT NOT NULL,
  trigger_type VARCHAR(16) NOT NULL DEFAULT 'SCHEDULE',
  status VARCHAR(16) NOT NULL,
  title VARCHAR(255) NOT NULL,
  summary VARCHAR(2000),
  snapshot_json CLOB,
  recipient_count INT NOT NULL DEFAULT 0,
  notified_count INT NOT NULL DEFAULT 0,
  error_message VARCHAR(1000),
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_report_snapshot PRIMARY KEY (id)
);

INSERT INTO sys_permission (id, tenant_id, permission_code, permission_name, module, resource, action, status, deleted) VALUES
(101, 1, 'rpt:dataset:list', '数据集查看', 'report', 'dataset', 'list', 1, 0),
(102, 1, 'rpt:dataset:create', '数据集-新增', 'report', 'dataset', 'create', 1, 0),
(103, 1, 'rpt:dataset:update', '数据集-修改', 'report', 'dataset', 'update', 1, 0),
(104, 1, 'rpt:dataset:delete', '数据集-删除', 'report', 'dataset', 'delete', 1, 0),
(105, 1, 'rpt:dataset:execute', '数据集-执行', 'report', 'dataset', 'execute', 1, 0),
(106, 1, 'rpt:dataset:rule', '数据集-行列权限配置', 'report', 'dataset', 'rule', 1, 0),
(107, 1, 'rpt:dashboard:list', '数据看板查看', 'report', 'dashboard', 'list', 1, 0),
(108, 1, 'rpt:dashboard:create', '数据看板-新增', 'report', 'dashboard', 'create', 1, 0),
(109, 1, 'rpt:dashboard:update', '数据看板-修改', 'report', 'dashboard', 'update', 1, 0),
(110, 1, 'rpt:dashboard:delete', '数据看板-删除', 'report', 'dashboard', 'delete', 1, 0),
(111, 1, 'rpt:dashboard:share', '数据看板-分享', 'report', 'dashboard', 'share', 1, 0),
(112, 1, 'rpt:dashboard:view', '数据看板-浏览', 'report', 'dashboard', 'view', 1, 0),
(113, 1, 'rpt:dashboard:publish', '数据看板-发布', 'report', 'dashboard', 'publish', 1, 0),
(114, 1, 'rpt:subscription:list', '报表订阅查看', 'report', 'subscription', 'list', 1, 0),
(115, 1, 'rpt:subscription:create', '报表订阅-新增', 'report', 'subscription', 'create', 1, 0),
(116, 1, 'rpt:subscription:update', '报表订阅-修改', 'report', 'subscription', 'update', 1, 0),
(117, 1, 'rpt:subscription:delete', '报表订阅-删除', 'report', 'subscription', 'delete', 1, 0),
(118, 1, 'rpt:subscription:run', '报表订阅-立即运行', 'report', 'subscription', 'run', 1, 0),
(119, 1, 'rpt:export:excel', '报表-导出Excel', 'report', 'export', 'excel', 1, 0),
(120, 1, 'rpt:export:pdf', '报表-导出PDF', 'report', 'export', 'pdf', 1, 0);

INSERT INTO sys_role_permission (id, tenant_id, role_id, permission_id, deleted) VALUES
(101, 1, 1, 101, 0), (102, 1, 1, 102, 0), (103, 1, 1, 103, 0), (104, 1, 1, 104, 0),
(105, 1, 1, 105, 0), (106, 1, 1, 106, 0), (107, 1, 1, 107, 0), (108, 1, 1, 108, 0),
(109, 1, 1, 109, 0), (110, 1, 1, 110, 0), (111, 1, 1, 111, 0), (112, 1, 1, 112, 0),
(113, 1, 1, 113, 0), (114, 1, 1, 114, 0), (115, 1, 1, 115, 0), (116, 1, 1, 116, 0),
(117, 1, 1, 117, 0), (118, 1, 1, 118, 0), (119, 1, 1, 119, 0), (120, 1, 1, 120, 0);


CREATE TABLE search_document (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  doc_type VARCHAR(32) NOT NULL,
  doc_id VARCHAR(64) NOT NULL,
  title VARCHAR(255) NOT NULL,
  content CLOB,
  url VARCHAR(512),
  permission_code VARCHAR(128),
  owner_id BIGINT,
  dept_id BIGINT,
  resource_created_by BIGINT,
  space_id BIGINT,
  space_owner_id BIGINT,
  space_visibility VARCHAR(16),
  space_roles_json CLOB,
  doc_visibility VARCHAR(16),
  doc_roles_json CLOB,
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_search_document PRIMARY KEY (id),
  CONSTRAINT uk_search_doc UNIQUE (tenant_id, doc_type, doc_id)
);

CREATE TABLE open_app (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  app_name VARCHAR(128) NOT NULL,
  app_key VARCHAR(64) NOT NULL,
  secret_cipher VARCHAR(1024) NOT NULL,
  secret_prefix VARCHAR(16),
  description VARCHAR(500),
  redirect_uris VARCHAR(1000),
  scopes VARCHAR(500) NOT NULL DEFAULT 'profile',
  rate_limit_per_minute INT NOT NULL DEFAULT 60,
  status VARCHAR(16) NOT NULL DEFAULT 'ENABLED',
  owner_id BIGINT NOT NULL DEFAULT 0,
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_open_app PRIMARY KEY (id),
  CONSTRAINT uk_open_app_key UNIQUE (app_key)
);

CREATE TABLE open_oauth_code (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  app_id BIGINT NOT NULL,
  code_hash VARCHAR(64) NOT NULL,
  user_id BIGINT NOT NULL,
  redirect_uri VARCHAR(512) NOT NULL,
  scopes VARCHAR(500),
  expires_at DATETIME(3) NOT NULL,
  used TINYINT NOT NULL DEFAULT 0,
  used_at DATETIME(3),
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_open_oauth_code PRIMARY KEY (id),
  CONSTRAINT uk_open_code_hash UNIQUE (code_hash)
);

CREATE TABLE open_oauth_token (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  app_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  token_hash VARCHAR(64) NOT NULL,
  scopes VARCHAR(500),
  expires_at DATETIME(3) NOT NULL,
  revoked TINYINT NOT NULL DEFAULT 0,
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_open_oauth_token PRIMARY KEY (id),
  CONSTRAINT uk_open_token_hash UNIQUE (token_hash)
);

CREATE TABLE open_webhook (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  app_id BIGINT NOT NULL,
  webhook_name VARCHAR(128) NOT NULL,
  url VARCHAR(1000) NOT NULL,
  event_types VARCHAR(1000) NOT NULL,
  secret_cipher VARCHAR(1024) NOT NULL,
  status VARCHAR(16) NOT NULL DEFAULT 'ENABLED',
  description VARCHAR(500),
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_open_webhook PRIMARY KEY (id)
);

CREATE TABLE open_webhook_delivery (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  webhook_id BIGINT NOT NULL,
  event_id VARCHAR(64) NOT NULL,
  event_type VARCHAR(64) NOT NULL,
  payload_json CLOB NOT NULL,
  status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
  attempts INT NOT NULL DEFAULT 0,
  max_attempts INT NOT NULL DEFAULT 3,
  next_retry_at DATETIME(3),
  last_http_status INT,
  last_error VARCHAR(1000),
  response_body VARCHAR(1000),
  delivered_at DATETIME(3),
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_open_webhook_delivery PRIMARY KEY (id)
);

CREATE TABLE kb_space (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  space_name VARCHAR(128) NOT NULL,
  description VARCHAR(500),
  visibility VARCHAR(16) NOT NULL DEFAULT 'PUBLIC',
  visible_roles_json CLOB,
  owner_id BIGINT NOT NULL DEFAULT 0,
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_kb_space PRIMARY KEY (id)
);

CREATE TABLE kb_doc (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  space_id BIGINT NOT NULL,
  parent_id BIGINT NOT NULL DEFAULT 0,
  doc_name VARCHAR(255) NOT NULL,
  doc_type VARCHAR(16) NOT NULL DEFAULT 'DOC',
  content CLOB,
  visibility VARCHAR(16) NOT NULL DEFAULT 'INHERIT',
  visible_roles_json CLOB,
  status VARCHAR(16) NOT NULL DEFAULT 'DRAFT',
  current_version INT NOT NULL DEFAULT 0,
  published_version INT NOT NULL DEFAULT 0,
  sort_no INT NOT NULL DEFAULT 0,
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_kb_doc PRIMARY KEY (id)
);

CREATE TABLE kb_doc_version (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL DEFAULT 0,
  doc_id BIGINT NOT NULL,
  version_no INT NOT NULL,
  doc_name VARCHAR(255) NOT NULL,
  content CLOB,
  remark VARCHAR(500),
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT pk_kb_doc_version PRIMARY KEY (id),
  CONSTRAINT uk_kb_version_doc UNIQUE (tenant_id, doc_id, version_no)
);

INSERT INTO sys_permission (id, tenant_id, permission_code, permission_name, module, resource, action, status, deleted) VALUES
(201, 1, 'search:global:use', '全局搜索-使用', 'search', 'global', 'use', 1, 0),
(202, 1, 'search:index:rebuild', '搜索索引-重建', 'search', 'index', 'rebuild', 1, 0),
(203, 1, 'open:app:list', '开放平台-应用查看', 'open', 'app', 'list', 1, 0),
(204, 1, 'open:app:create', '开放平台-应用新建', 'open', 'app', 'create', 1, 0),
(205, 1, 'open:app:update', '开放平台-应用修改', 'open', 'app', 'update', 1, 0),
(206, 1, 'open:app:delete', '开放平台-应用删除', 'open', 'app', 'delete', 1, 0),
(207, 1, 'open:webhook:list', '开放平台-Webhook查看', 'open', 'webhook', 'list', 1, 0),
(208, 1, 'open:webhook:create', '开放平台-Webhook新建', 'open', 'webhook', 'create', 1, 0),
(209, 1, 'open:webhook:update', '开放平台-Webhook修改', 'open', 'webhook', 'update', 1, 0),
(210, 1, 'open:webhook:delete', '开放平台-Webhook删除', 'open', 'webhook', 'delete', 1, 0),
(211, 1, 'kb:space:list', '知识库-空间查看', 'kb', 'space', 'list', 1, 0),
(212, 1, 'kb:space:create', '知识库-空间新建', 'kb', 'space', 'create', 1, 0),
(213, 1, 'kb:space:update', '知识库-空间修改', 'kb', 'space', 'update', 1, 0),
(214, 1, 'kb:doc:list', '知识库-文档列表', 'kb', 'doc', 'list', 1, 0),
(215, 1, 'kb:doc:read', '知识库-文档阅读', 'kb', 'doc', 'read', 1, 0),
(216, 1, 'kb:doc:edit', '知识库-文档编辑', 'kb', 'doc', 'edit', 1, 0),
(217, 1, 'kb:doc:publish', '知识库-文档发布', 'kb', 'doc', 'publish', 1, 0),
(218, 1, 'kb:doc:rollback', '知识库-版本回滚', 'kb', 'doc', 'rollback', 1, 0),
(219, 1, 'kb:doc:delete', '知识库-文档删除', 'kb', 'doc', 'delete', 1, 0),
(220, 1, 'kb:space:delete', '知识库-空间删除', 'kb', 'space', 'delete', 1, 0);

INSERT INTO sys_role_permission (id, tenant_id, role_id, permission_id, deleted) VALUES
(201, 1, 1, 201, 0), (202, 1, 1, 202, 0), (203, 1, 1, 203, 0), (204, 1, 1, 204, 0),
(205, 1, 1, 205, 0), (206, 1, 1, 206, 0), (207, 1, 1, 207, 0), (208, 1, 1, 208, 0),
(209, 1, 1, 209, 0), (210, 1, 1, 210, 0), (211, 1, 1, 211, 0), (212, 1, 1, 212, 0),
(213, 1, 1, 213, 0), (214, 1, 1, 214, 0), (215, 1, 1, 215, 0), (216, 1, 1, 216, 0),
(217, 1, 1, 217, 0), (218, 1, 1, 218, 0), (219, 1, 1, 219, 0), (220, 1, 1, 220, 0);


-- Stage 12-2 billing tables
CREATE TABLE billing_plan (
  id BIGINT NOT NULL ,
  tenant_id BIGINT NOT NULL DEFAULT 0 ,
  plan_code VARCHAR(64) NOT NULL ,
  plan_name VARCHAR(128) NOT NULL ,
  description VARCHAR(500) NULL ,
  billing_cycle VARCHAR(16) NOT NULL ,
  price DECIMAL(18,4) NOT NULL DEFAULT 0.0000 ,
  currency VARCHAR(8) NOT NULL DEFAULT 'CNY' ,
  overage_policy VARCHAR(16) NOT NULL DEFAULT 'REJECT' ,
  status VARCHAR(16) NOT NULL DEFAULT 'ENABLED' ,
  plan_version INT NOT NULL DEFAULT 1 ,
  created_by BIGINT NOT NULL DEFAULT 0 ,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ,
  updated_by BIGINT NOT NULL DEFAULT 0 ,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ,
  deleted TINYINT NOT NULL DEFAULT 0 ,
  version INT NOT NULL DEFAULT 0 ,
  CONSTRAINT pk_billing_plan PRIMARY KEY (id),
  CONSTRAINT uk_billing_plan_code UNIQUE (tenant_id, plan_code)
);

CREATE TABLE billing_plan_quota (
  id BIGINT NOT NULL ,
  tenant_id BIGINT NOT NULL DEFAULT 0 ,
  plan_id BIGINT NOT NULL ,
  metric_code VARCHAR(64) NOT NULL ,
  metric_name VARCHAR(128) NOT NULL ,
  included_quota DECIMAL(18,4) NOT NULL DEFAULT 0.0000 ,
  overage_unit_price DECIMAL(18,4) NOT NULL DEFAULT 0.0000 ,
  sort_no INT NOT NULL DEFAULT 0 ,
  created_by BIGINT NOT NULL DEFAULT 0 ,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ,
  updated_by BIGINT NOT NULL DEFAULT 0 ,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ,
  deleted TINYINT NOT NULL DEFAULT 0 ,
  version INT NOT NULL DEFAULT 0 ,
  CONSTRAINT pk_billing_plan_quota PRIMARY KEY (id)
);

CREATE TABLE billing_subscription (
  id BIGINT NOT NULL ,
  tenant_id BIGINT NOT NULL DEFAULT 0 ,
  subscription_no VARCHAR(64) NOT NULL ,
  plan_id BIGINT NOT NULL ,
  plan_version INT NOT NULL DEFAULT 1 ,
  plan_name VARCHAR(128) NOT NULL ,
  billing_cycle VARCHAR(16) NOT NULL DEFAULT 'MONTH' ,
  status VARCHAR(16) NOT NULL DEFAULT 'PENDING' ,
  start_at DATETIME(3) NOT NULL ,
  end_at DATETIME(3) NOT NULL ,
  auto_renew TINYINT NOT NULL DEFAULT 0 ,
  cancel_at DATETIME(3) NULL ,
  cancelled_at DATETIME(3) NULL ,
  currency VARCHAR(8) NOT NULL DEFAULT 'CNY' ,
  price DECIMAL(18,4) NOT NULL DEFAULT 0.0000 ,
  overage_policy VARCHAR(16) NOT NULL DEFAULT 'REJECT' ,
  active_flag TINYINT NULL ,
  last_paid_at DATETIME(3) NULL ,
  remark VARCHAR(500) NULL ,
  created_by BIGINT NOT NULL DEFAULT 0 ,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ,
  updated_by BIGINT NOT NULL DEFAULT 0 ,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ,
  deleted TINYINT NOT NULL DEFAULT 0 ,
  version INT NOT NULL DEFAULT 0 ,
  CONSTRAINT pk_billing_subscription PRIMARY KEY (id),
  CONSTRAINT uk_billing_sub_no UNIQUE (tenant_id, subscription_no),
  CONSTRAINT uk_billing_sub_active UNIQUE (tenant_id, active_flag)
);

CREATE TABLE billing_subscription_quota (
  id BIGINT NOT NULL ,
  tenant_id BIGINT NOT NULL DEFAULT 0 ,
  subscription_id BIGINT NOT NULL ,
  metric_code VARCHAR(64) NOT NULL ,
  metric_name VARCHAR(128) NOT NULL ,
  included_quota DECIMAL(18,4) NOT NULL DEFAULT 0.0000 ,
  used_quota DECIMAL(18,4) NOT NULL DEFAULT 0.0000 ,
  overage_quantity DECIMAL(18,4) NOT NULL DEFAULT 0.0000 ,
  overage_unit_price DECIMAL(18,4) NOT NULL DEFAULT 0.0000 ,
  overage_policy VARCHAR(16) NOT NULL DEFAULT 'REJECT' ,
  created_by BIGINT NOT NULL DEFAULT 0 ,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ,
  updated_by BIGINT NOT NULL DEFAULT 0 ,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ,
  deleted TINYINT NOT NULL DEFAULT 0 ,
  version INT NOT NULL DEFAULT 0 ,
  CONSTRAINT pk_billing_subscription_quota PRIMARY KEY (id)
);

CREATE TABLE billing_usage (
  id BIGINT NOT NULL ,
  tenant_id BIGINT NOT NULL DEFAULT 0 ,
  subscription_id BIGINT NOT NULL ,
  metric_code VARCHAR(64) NOT NULL ,
  metric_name VARCHAR(128) NOT NULL ,
  quantity DECIMAL(18,4) NOT NULL DEFAULT 0.0000 ,
  period_start DATETIME(3) NOT NULL ,
  period_end DATETIME(3) NOT NULL ,
  source VARCHAR(16) NOT NULL DEFAULT 'API' ,
  source_event_id VARCHAR(128) NULL ,
  dedupe_key VARCHAR(191) NOT NULL ,
  occurred_at DATETIME(3) NOT NULL ,
  remark VARCHAR(500) NULL ,
  created_by BIGINT NOT NULL DEFAULT 0 ,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ,
  updated_by BIGINT NOT NULL DEFAULT 0 ,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ,
  deleted TINYINT NOT NULL DEFAULT 0 ,
  version INT NOT NULL DEFAULT 0 ,
  CONSTRAINT pk_billing_usage PRIMARY KEY (id),
  CONSTRAINT uk_billing_usage_dedupe UNIQUE (tenant_id, dedupe_key)
);

CREATE TABLE billing_bill (
  id BIGINT NOT NULL ,
  tenant_id BIGINT NOT NULL DEFAULT 0 ,
  bill_no VARCHAR(64) NOT NULL ,
  subscription_id BIGINT NOT NULL ,
  plan_id BIGINT NOT NULL ,
  plan_name VARCHAR(128) NOT NULL ,
  period_start DATETIME(3) NOT NULL ,
  period_end DATETIME(3) NOT NULL ,
  currency VARCHAR(8) NOT NULL DEFAULT 'CNY' ,
  subtotal DECIMAL(18,4) NOT NULL DEFAULT 0.0000 ,
  total_amount DECIMAL(18,4) NOT NULL DEFAULT 0.0000 ,
  paid_amount DECIMAL(18,4) NOT NULL DEFAULT 0.0000 ,
  status VARCHAR(16) NOT NULL DEFAULT 'ISSUED' ,
  generated_at DATETIME(3) NOT NULL ,
  due_at DATETIME(3) NOT NULL ,
  paid_at DATETIME(3) NULL ,
  remark VARCHAR(500) NULL ,
  created_by BIGINT NOT NULL DEFAULT 0 ,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ,
  updated_by BIGINT NOT NULL DEFAULT 0 ,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ,
  deleted TINYINT NOT NULL DEFAULT 0 ,
  version INT NOT NULL DEFAULT 0 ,
  CONSTRAINT pk_billing_bill PRIMARY KEY (id),
  CONSTRAINT uk_billing_bill_no UNIQUE (tenant_id, bill_no),
  CONSTRAINT uk_billing_bill_period UNIQUE (tenant_id, subscription_id, period_start, period_end)
);

CREATE TABLE billing_bill_item (
  id BIGINT NOT NULL ,
  tenant_id BIGINT NOT NULL DEFAULT 0 ,
  bill_id BIGINT NOT NULL ,
  item_type VARCHAR(16) NOT NULL ,
  metric_code VARCHAR(64) NOT NULL ,
  metric_name VARCHAR(128) NOT NULL ,
  quantity DECIMAL(18,4) NOT NULL DEFAULT 0.0000 ,
  unit_price DECIMAL(18,4) NOT NULL DEFAULT 0.0000 ,
  amount DECIMAL(18,4) NOT NULL DEFAULT 0.0000 ,
  description VARCHAR(255) NULL ,
  sort_no INT NOT NULL DEFAULT 0 ,
  created_by BIGINT NOT NULL DEFAULT 0 ,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ,
  updated_by BIGINT NOT NULL DEFAULT 0 ,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ,
  deleted TINYINT NOT NULL DEFAULT 0 ,
  version INT NOT NULL DEFAULT 0 ,
  CONSTRAINT pk_billing_bill_item PRIMARY KEY (id)
);

CREATE TABLE billing_invoice (
  id BIGINT NOT NULL ,
  tenant_id BIGINT NOT NULL DEFAULT 0 ,
  invoice_no VARCHAR(64) NOT NULL ,
  bill_id BIGINT NOT NULL ,
  subscription_id BIGINT NOT NULL ,
  title VARCHAR(255) NOT NULL ,
  tax_no VARCHAR(64) NULL ,
  email VARCHAR(128) NULL ,
  amount DECIMAL(18,4) NOT NULL DEFAULT 0.0000 ,
  currency VARCHAR(8) NOT NULL DEFAULT 'CNY' ,
  status VARCHAR(16) NOT NULL DEFAULT 'APPLIED' ,
  remark VARCHAR(500) NULL ,
  applied_at DATETIME(3) NOT NULL ,
  issued_at DATETIME(3) NULL ,
  closed_at DATETIME(3) NULL ,
  file_key VARCHAR(255) NULL ,
  file_size BIGINT NULL ,
  created_by BIGINT NOT NULL DEFAULT 0 ,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ,
  updated_by BIGINT NOT NULL DEFAULT 0 ,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ,
  deleted TINYINT NOT NULL DEFAULT 0 ,
  version INT NOT NULL DEFAULT 0 ,
  CONSTRAINT pk_billing_invoice PRIMARY KEY (id),
  CONSTRAINT uk_billing_invoice_no UNIQUE (tenant_id, invoice_no)
);

CREATE TABLE billing_payment (
  id BIGINT NOT NULL ,
  tenant_id BIGINT NOT NULL DEFAULT 0 ,
  payment_no VARCHAR(64) NOT NULL ,
  bill_id BIGINT NOT NULL ,
  subscription_id BIGINT NOT NULL ,
  amount DECIMAL(18,4) NOT NULL DEFAULT 0.0000 ,
  currency VARCHAR(8) NOT NULL DEFAULT 'CNY' ,
  channel VARCHAR(32) NOT NULL DEFAULT 'MOCK' ,
  status VARCHAR(16) NOT NULL DEFAULT 'PENDING' ,
  provider_txn_id VARCHAR(128) NULL ,
  idempotency_key VARCHAR(128) NOT NULL ,
  paid_at DATETIME(3) NULL ,
  refunded_at DATETIME(3) NULL ,
  remark VARCHAR(500) NULL ,
  created_by BIGINT NOT NULL DEFAULT 0 ,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ,
  updated_by BIGINT NOT NULL DEFAULT 0 ,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ,
  deleted TINYINT NOT NULL DEFAULT 0 ,
  version INT NOT NULL DEFAULT 0 ,
  CONSTRAINT pk_billing_payment PRIMARY KEY (id),
  CONSTRAINT uk_billing_payment_no UNIQUE (tenant_id, payment_no),
  CONSTRAINT uk_billing_payment_idem UNIQUE (tenant_id, idempotency_key),
  CONSTRAINT uk_billing_payment_provider UNIQUE (tenant_id, channel, provider_txn_id)
);

CREATE TABLE billing_payment_callback_log (
  id BIGINT NOT NULL ,
  tenant_id BIGINT NOT NULL DEFAULT 0 ,
  payment_no VARCHAR(64) NULL ,
  callback_id VARCHAR(128) NULL ,
  provider_txn_id VARCHAR(128) NULL ,
  idempotency_key VARCHAR(191) NOT NULL ,
  raw_body TEXT NULL ,
  signature VARCHAR(128) NULL ,
  timestamp_epoch BIGINT NULL ,
  nonce VARCHAR(128) NULL ,
  verify_result VARCHAR(16) NOT NULL DEFAULT 'VALID' ,
  process_status VARCHAR(16) NOT NULL DEFAULT 'RECEIVED' ,
  duplicate_count INT NOT NULL DEFAULT 0 ,
  error_message VARCHAR(500) NULL ,
  amount DECIMAL(18,4) NULL ,
  received_at DATETIME(3) NOT NULL ,
  processed_at DATETIME(3) NULL ,
  created_by BIGINT NOT NULL DEFAULT 0 ,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ,
  updated_by BIGINT NOT NULL DEFAULT 0 ,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ,
  deleted TINYINT NOT NULL DEFAULT 0 ,
  version INT NOT NULL DEFAULT 0 ,
  CONSTRAINT pk_billing_payment_callback_log PRIMARY KEY (id),
  CONSTRAINT uk_billing_callback_idem UNIQUE (idempotency_key)
);

CREATE TABLE billing_event (
  id BIGINT NOT NULL ,
  tenant_id BIGINT NOT NULL DEFAULT 0 ,
  event_type VARCHAR(64) NOT NULL ,
  biz_type VARCHAR(64) NOT NULL ,
  biz_id BIGINT NULL ,
  biz_key VARCHAR(191) NOT NULL ,
  amount DECIMAL(18,4) NULL ,
  currency VARCHAR(8) NULL ,
  detail_json TEXT NULL ,
  operator_id BIGINT NOT NULL DEFAULT 0 ,
  occurred_at DATETIME(3) NOT NULL ,
  created_by BIGINT NOT NULL DEFAULT 0 ,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ,
  updated_by BIGINT NOT NULL DEFAULT 0 ,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ,
  deleted TINYINT NOT NULL DEFAULT 0 ,
  version INT NOT NULL DEFAULT 0 ,
  CONSTRAINT pk_billing_event PRIMARY KEY (id),
  CONSTRAINT uk_billing_event_biz_key UNIQUE (tenant_id, biz_key)
);

INSERT INTO sys_permission (id, tenant_id, permission_code, permission_name, module, resource, action, status, deleted) VALUES
(300, 1, 'billing:plan:list', 'billing:plan:list', 'billing', 'plan', 'list', 1, 0),
(301, 1, 'billing:plan:create', 'billing:plan:create', 'billing', 'plan', 'create', 1, 0),
(302, 1, 'billing:plan:update', 'billing:plan:update', 'billing', 'plan', 'update', 1, 0),
(303, 1, 'billing:plan:delete', 'billing:plan:delete', 'billing', 'plan', 'delete', 1, 0),
(304, 1, 'billing:subscription:list', 'billing:subscription:list', 'billing', 'subscription', 'list', 1, 0),
(305, 1, 'billing:subscription:create', 'billing:subscription:create', 'billing', 'subscription', 'create', 1, 0),
(306, 1, 'billing:subscription:update', 'billing:subscription:update', 'billing', 'subscription', 'update', 1, 0),
(307, 1, 'billing:usage:list', 'billing:usage:list', 'billing', 'usage', 'list', 1, 0),
(308, 1, 'billing:usage:report', 'billing:usage:report', 'billing', 'usage', 'report', 1, 0),
(309, 1, 'billing:bill:list', 'billing:bill:list', 'billing', 'bill', 'list', 1, 0),
(310, 1, 'billing:bill:generate', 'billing:bill:generate', 'billing', 'bill', 'generate', 1, 0),
(311, 1, 'billing:bill:download', 'billing:bill:download', 'billing', 'bill', 'download', 1, 0),
(312, 1, 'billing:invoice:list', 'billing:invoice:list', 'billing', 'invoice', 'list', 1, 0),
(313, 1, 'billing:invoice:apply', 'billing:invoice:apply', 'billing', 'invoice', 'apply', 1, 0),
(314, 1, 'billing:invoice:issue', 'billing:invoice:issue', 'billing', 'invoice', 'issue', 1, 0),
(315, 1, 'billing:invoice:update', 'billing:invoice:update', 'billing', 'invoice', 'update', 1, 0),
(316, 1, 'billing:payment:list', 'billing:payment:list', 'billing', 'payment', 'list', 1, 0),
(317, 1, 'billing:payment:create', 'billing:payment:create', 'billing', 'payment', 'create', 1, 0),
(318, 1, 'billing:payment:refund', 'billing:payment:refund', 'billing', 'payment', 'refund', 1, 0),
(319, 1, 'billing:event:list', 'billing:event:list', 'billing', 'event', 'list', 1, 0),
(320, 1, 'billing:job:manage', 'billing:job:manage', 'billing', 'job', 'manage', 1, 0);

INSERT INTO sys_role_permission (id, tenant_id, role_id, permission_id, deleted) VALUES
(300, 1, 1, 300, 0),
(301, 1, 1, 301, 0),
(302, 1, 1, 302, 0),
(303, 1, 1, 303, 0),
(304, 1, 1, 304, 0),
(305, 1, 1, 305, 0),
(306, 1, 1, 306, 0),
(307, 1, 1, 307, 0),
(308, 1, 1, 308, 0),
(309, 1, 1, 309, 0),
(310, 1, 1, 310, 0),
(311, 1, 1, 311, 0),
(312, 1, 1, 312, 0),
(313, 1, 1, 313, 0),
(314, 1, 1, 314, 0),
(315, 1, 1, 315, 0),
(316, 1, 1, 316, 0),
(317, 1, 1, 317, 0),
(318, 1, 1, 318, 0),
(319, 1, 1, 319, 0),
(320, 1, 1, 320, 0);

-- Stage 14: tenant destruction archive (H2 test mirror of V14).
CREATE TABLE sys_tenant_archive (
  id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL,
  tenant_code VARCHAR(64) NOT NULL,
  tenant_name VARCHAR(128) NOT NULL,
  table_counts_json LONGTEXT,
  archive_json LONGTEXT,
  status VARCHAR(16) NOT NULL DEFAULT 'ARCHIVED',
  reason VARCHAR(500),
  created_by BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL,
  updated_by BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(3) NOT NULL,
  deleted TINYINT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0,
  PRIMARY KEY (id)
);

-- Stage 14: tenant destruction permission (production has system:tenant:delete id 5005).
INSERT INTO sys_permission (id, tenant_id, permission_code, permission_name, module, resource, action, status, deleted) VALUES
(998, 1, 'system:tenant:delete', '租户销毁', 'system', 'tenant', 'delete', 1, 0);
-- Stage 15-2: the real tenant page + permission point CRUD (production already has these codes).
INSERT INTO sys_permission (id, tenant_id, permission_code, permission_name, module, resource, action, status, deleted) VALUES
(999, 1, 'system:tenant:list', '租户列表', 'system', 'tenant', 'list', 1, 0),
(1000, 1, 'system:tenant:create', '租户新增', 'system', 'tenant', 'create', 1, 0),
(1001, 1, 'system:tenant:update', '租户修改', 'system', 'tenant', 'update', 1, 0),
(1002, 1, 'system:permission:create', '权限点新增', 'system', 'permission', 'create', 1, 0),
(1003, 1, 'system:permission:update', '权限点修改', 'system', 'permission', 'update', 1, 0),
(1004, 1, 'system:permission:delete', '权限点删除', 'system', 'permission', 'delete', 1, 0);
INSERT INTO sys_role_permission (id, tenant_id, role_id, permission_id, deleted) VALUES
(998, 1, 1, 998, 0);
INSERT INTO sys_role_permission (id, tenant_id, role_id, permission_id, deleted) VALUES
(999, 1, 1, 999, 0), (1000, 1, 1, 1000, 0), (1001, 1, 1, 1001, 0),
(1002, 1, 1, 1002, 0), (1003, 1, 1, 1003, 0), (1004, 1, 1, 1004, 0);

-- Stage 15-2: tenant_package dictionary (mirrors V16).
INSERT INTO sys_dict_type (id, tenant_id, dict_name, dict_type, status, deleted) VALUES
(999, 1, '租户套餐', 'tenant_package', 1, 0);
INSERT INTO sys_dict_data (id, tenant_id, dict_type, dict_label, dict_value, is_default, sort_no, status, deleted) VALUES
(999, 1, 'tenant_package', '基础版', 'BASIC', 0, 10, 1, 0),
(1000, 1, 'tenant_package', '标准版', 'STANDARD', 1, 20, 1, 0),
(1001, 1, 'tenant_package', '企业版', 'ENTERPRISE', 0, 30, 1, 0);
