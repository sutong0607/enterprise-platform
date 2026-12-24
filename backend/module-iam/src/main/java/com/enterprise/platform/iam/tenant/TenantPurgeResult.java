package com.enterprise.platform.iam.tenant;

import java.util.Map;

/**
 * Result of an irreversible tenant destruction (archive written, then every tenant row removed).
 */
public record TenantPurgeResult(
    long tenantId,
    String tenantCode,
    long archiveId,
    Map<String, Integer> tableCounts,
    int totalArchivedRows,
    int deletedRows,
    String purgedAt) {}
