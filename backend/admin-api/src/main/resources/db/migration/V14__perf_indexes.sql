-- Stage 14 performance hardening: additive secondary indexes only.
-- No data or semantic schema change; V1..V13 remain frozen. Single-table index names stay <= 6.
--   billing_bill: list/count by tenant ordered by id DESC (avoids filesort via uk_billing_bill_no)
--   wf_task:     todo list by assignee/status ordered by created_at DESC, id DESC (avoids sort of row IDs)
--   sys_menu:    tenant-scoped enabled menu tree ordered by sort_no, id (helps the /auth/me menu query;
--                the primary win for that path is the two-level menu/permission cache, this is complementary)

-- At-rest AES-GCM ciphertext (enc:v1: + base64 of iv12+ct+tag16) is longer than the legacy
-- plaintext column (VARCHAR(32)); widen the sensitive field to hold the encrypted representation.
ALTER TABLE `sys_user`
  MODIFY COLUMN `mobile` VARCHAR(255) NULL;

ALTER TABLE `billing_bill`
  ADD INDEX `idx_billing_bill_tenant_deleted_id` (`tenant_id`, `deleted`, `id`);

ALTER TABLE `wf_task`
  ADD INDEX `idx_wf_task_tenant_assignee_status_created` (`tenant_id`, `assignee_id`, `status`, `deleted`, `created_at`, `id`);

ALTER TABLE `sys_menu`
  ADD INDEX `idx_menu_tenant_status_sort` (`tenant_id`, `deleted`, `status`, `sort_no`, `id`);

-- Stage 14 data protection: tenant data destruction archive (written before physical purge).
-- The archive row itself is never tenant-deleted (purge loop excludes this table); archive_json
-- holds a full JSON export of every tenant-scoped row for the tenant that was destroyed.
CREATE TABLE `sys_tenant_archive` (
  `id` BIGINT NOT NULL,
  `tenant_id` BIGINT NOT NULL,
  `tenant_code` VARCHAR(64) NOT NULL,
  `tenant_name` VARCHAR(128) NOT NULL,
  `table_counts_json` LONGTEXT NULL,
  `archive_json` LONGTEXT NULL,
  `status` VARCHAR(16) NOT NULL DEFAULT 'ARCHIVED',
  `reason` VARCHAR(500) NULL,
  `created_by` BIGINT NOT NULL DEFAULT 0,
  `created_at` DATETIME(3) NOT NULL,
  `updated_by` BIGINT NOT NULL DEFAULT 0,
  `updated_at` DATETIME(3) NOT NULL,
  `deleted` TINYINT NOT NULL DEFAULT 0,
  `version` INT NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`),
  KEY `idx_tenant_archive_tenant` (`tenant_id`),
  KEY `idx_tenant_archive_time` (`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
