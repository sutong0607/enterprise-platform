-- Stage 15-1: retire the five RoutePlaceholder menus left over from V4 (config only).
-- V1..V14 stay frozen; menu rows and permission rows are kept for traceability.
--
--   1003 租户管理        not implemented yet
--   1026 权限点管理      not implemented yet
--   1116 统一搜索        replaced by the header GlobalSearch (permission search:global:use)
--   1117 开放平台        replaced by /open/app (1151) + /open/webhook (1152)
--   1122 知识库          replaced by /kb/doc (1161)
--
-- visible=0 is the data-level marker; removing the role authorization rows is what removes
-- the pages from /auth/me. The F-button authorization rows of these pages are removed as well,
-- otherwise the role-filtered menu query would return them as orphan root nodes.

UPDATE `sys_menu`
SET `visible` = 0
WHERE `id` IN (1003, 1026, 1116, 1117, 1122)
  AND `deleted` = 0;

DELETE FROM `sys_role_menu`
WHERE `menu_id` IN (
  SELECT `id` FROM `sys_menu`
  WHERE `id` IN (1003, 1026, 1116, 1117, 1122)
     OR `parent_id` IN (1003, 1026, 1116, 1117, 1122)
);

-- Deprecate the legacy permission codes in-place (rows are NOT deleted, no role grant is
-- removed): new features use open:app/*, open:webhook/*, kb:doc/*, kb:space/* and
-- search:global:use. The old codes stay granted so historical audits / API checks still resolve.
UPDATE `sys_permission`
SET `description` = 'DEPRECATED (Stage 15-1): 旧占位菜单 1116 的权限码，已由顶栏 GlobalSearch 的 search:global:use 取代；保留用于历史引用与审计。'
WHERE `permission_code` = 'search:global:query'
  AND `deleted` = 0;

UPDATE `sys_permission`
SET `description` = 'DEPRECATED (Stage 15-1): 旧占位菜单 1117 的权限码，已由 open:app:* / open:webhook:* 取代；保留用于历史引用与审计。'
WHERE `permission_code` LIKE 'openplatform:%'
  AND `deleted` = 0;

UPDATE `sys_permission`
SET `description` = 'DEPRECATED (Stage 15-1): 旧占位菜单 1122 的权限码，已由 kb:doc:* / kb:space:* 取代；保留用于历史引用与审计。'
WHERE `permission_code` LIKE 'knowledge:document:%'
  AND `deleted` = 0;
