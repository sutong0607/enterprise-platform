package com.enterprise.platform.kb.controller;

import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.iam.rbac.service.UserDirectoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/kb/options")
@Tag(
    name = "Knowledge Options",
    description = "Role options for space/document visibility selectors")
public class KbOptionsController {

  private final UserDirectoryService userDirectory;

  public KbOptionsController(UserDirectoryService userDirectory) {
    this.userDirectory = userDirectory;
  }

  @GetMapping
  @PreAuthorize("hasAnyAuthority('kb:space:list','kb:doc:list','kb:doc:edit')")
  @Operation(summary = "Active roles of the current tenant")
  public Result<Map<String, Object>> options() {
    List<Map<String, String>> roles =
        userDirectory.listActiveRoles().stream()
            .map(
                role ->
                    Map.of(
                        "id", String.valueOf(role.id()),
                        "code", role.code() == null ? "" : role.code(),
                        "name", role.name() == null ? "" : role.name()))
            .toList();
    return Result.success(Map.of("roles", roles));
  }
}
