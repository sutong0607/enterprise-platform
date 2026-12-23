package com.enterprise.platform.iam.rbac.controller;

import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.iam.rbac.dto.MenuDtos.MenuNode;
import com.enterprise.platform.iam.rbac.dto.MenuDtos.SaveRequest;
import com.enterprise.platform.iam.rbac.dto.MenuDtos.UpdateRequest;
import com.enterprise.platform.iam.rbac.service.MenuAdminService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/system/menus")
@Tag(name = "Menus", description = "Directory/menu/button tree CRUD for dynamic frontend routing")
public class MenuAdminController {

  private final MenuAdminService menuAdminService;

  public MenuAdminController(MenuAdminService menuAdminService) {
    this.menuAdminService = menuAdminService;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('system:menu:list')")
  @Operation(summary = "All tenant menus as a tree (M directory, C menu, F button)")
  public Result<List<MenuNode>> tree() {
    return Result.success(menuAdminService.tree());
  }

  @PostMapping
  @PreAuthorize("hasAuthority('system:menu:create')")
  public Result<MenuNode> create(@Valid @RequestBody SaveRequest request) {
    return Result.success(menuAdminService.create(request));
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasAuthority('system:menu:update')")
  public Result<MenuNode> update(@PathVariable long id, @Valid @RequestBody UpdateRequest request) {
    return Result.success(menuAdminService.update(id, request));
  }

  @DeleteMapping("/{id}")
  @PreAuthorize("hasAuthority('system:menu:delete')")
  public Result<Void> delete(@PathVariable long id) {
    menuAdminService.delete(id);
    return Result.success();
  }
}
