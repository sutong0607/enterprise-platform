package com.enterprise.platform.report.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.enterprise.platform.common.exception.UnauthenticatedException;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.iam.rbac.service.UserDirectoryService;
import com.enterprise.platform.report.dto.ReportDtos.DashboardOption;
import com.enterprise.platform.report.dto.ReportDtos.DataSourceInfo;
import com.enterprise.platform.report.dto.ReportDtos.DatasetOption;
import com.enterprise.platform.report.dto.ReportDtos.ReportOptions;
import com.enterprise.platform.report.dto.ReportDtos.RoleOption;
import com.enterprise.platform.report.dto.ReportDtos.UserOption;
import com.enterprise.platform.report.entity.ReportDashboardEntity;
import com.enterprise.platform.report.entity.ReportDatasetEntity;
import com.enterprise.platform.report.mapper.ReportDashboardMapper;
import com.enterprise.platform.report.mapper.ReportDatasetMapper;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Selector options for the report designer: roles, users, datasets, dashboards + datasource info.
 */
@Service
public class ReportOptionsService {

  private final UserDirectoryService userDirectoryService;
  private final ReportDatasetMapper datasetMapper;
  private final ReportDashboardMapper dashboardMapper;
  private final ReportDataSourceProvider dataSourceProvider;

  public ReportOptionsService(
      UserDirectoryService userDirectoryService,
      ReportDatasetMapper datasetMapper,
      ReportDashboardMapper dashboardMapper,
      ReportDataSourceProvider dataSourceProvider) {
    this.userDirectoryService = userDirectoryService;
    this.datasetMapper = datasetMapper;
    this.dashboardMapper = dashboardMapper;
    this.dataSourceProvider = dataSourceProvider;
  }

  public ReportOptions options() {
    Long tenantId = TenantContext.getTenantId();
    if (tenantId == null) {
      throw new UnauthenticatedException();
    }
    List<RoleOption> roles =
        userDirectoryService.listActiveRoles().stream()
            .map(r -> new RoleOption(r.id(), r.code(), r.name()))
            .toList();
    List<UserOption> users =
        userDirectoryService.listActiveUsers().stream()
            .map(u -> new UserOption(u.id(), u.name(), u.deptId()))
            .toList();
    List<DatasetOption> datasets =
        datasetMapper
            .selectList(
                new QueryWrapper<ReportDatasetEntity>()
                    .eq("tenant_id", tenantId)
                    .orderByDesc("updated_at"))
            .stream()
            .map(d -> new DatasetOption(d.getId(), d.getDatasetName()))
            .toList();
    List<DashboardOption> dashboards =
        dashboardMapper
            .selectList(
                new QueryWrapper<ReportDashboardEntity>()
                    .eq("tenant_id", tenantId)
                    .orderByDesc("updated_at"))
            .stream()
            .map(d -> new DashboardOption(d.getId(), d.getDashboardName(), d.getStatus()))
            .toList();
    var info = dataSourceProvider.info();
    return new ReportOptions(
        roles,
        users,
        datasets,
        dashboards,
        new DataSourceInfo(info.active(), info.configured(), info.url(), info.username()));
  }
}
