package com.enterprise.platform.crm.controller;

import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.crm.dto.CrmDtos.CustomerOption;
import com.enterprise.platform.crm.dto.CrmDtos.DeptOption;
import com.enterprise.platform.crm.dto.CrmDtos.UserDeptOptions;
import com.enterprise.platform.crm.dto.CrmDtos.UserOption;
import com.enterprise.platform.crm.service.CrmCustomerService;
import com.enterprise.platform.iam.rbac.service.UserDirectoryService;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/crm/options")
@Tag(
    name = "CRM Options",
    description = "Lightweight pickers for CRM pages (visible customers, users, depts)")
public class CrmOptionsController {

  private static final String ANY_CRM_LIST =
      "hasAnyAuthority('crm:customer:list','crm:contact:list','crm:opportunity:list','crm:followup:list')";

  private final CrmCustomerService customerService;
  private final UserDirectoryService userDirectory;

  public CrmOptionsController(
      CrmCustomerService customerService, UserDirectoryService userDirectory) {
    this.customerService = customerService;
    this.userDirectory = userDirectory;
  }

  @GetMapping("/customers")
  @PreAuthorize(ANY_CRM_LIST)
  public Result<List<CustomerOption>> customers(@RequestParam(required = false) String keyword) {
    return Result.success(customerService.options(keyword));
  }

  @GetMapping("/users")
  @PreAuthorize(ANY_CRM_LIST)
  public Result<List<UserOption>> users() {
    return Result.success(
        userDirectory.listActiveUsers().stream()
            .map(u -> new UserOption(u.id(), u.name(), u.deptId()))
            .toList());
  }

  @GetMapping("/depts")
  @PreAuthorize(ANY_CRM_LIST)
  public Result<List<DeptOption>> depts() {
    return Result.success(
        userDirectory.listActiveDepts().stream()
            .map(d -> new DeptOption(d.id(), d.name(), d.parentId()))
            .toList());
  }

  @GetMapping("/user-dept")
  @PreAuthorize(ANY_CRM_LIST)
  public Result<UserDeptOptions> userDept() {
    return Result.success(
        new UserDeptOptions(
            userDirectory.listActiveUsers().stream()
                .map(u -> new UserOption(u.id(), u.name(), u.deptId()))
                .toList(),
            userDirectory.listActiveDepts().stream()
                .map(d -> new DeptOption(d.id(), d.name(), d.parentId()))
                .toList()));
  }
}
