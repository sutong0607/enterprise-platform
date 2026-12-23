package com.enterprise.platform.iam.rbac.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.iam.rbac.dto.MenuDtos.MenuNode;
import com.enterprise.platform.iam.rbac.dto.MenuDtos.SaveRequest;
import com.enterprise.platform.iam.rbac.dto.MenuDtos.UpdateRequest;
import com.enterprise.platform.iam.rbac.entity.SysMenuEntity;
import com.enterprise.platform.iam.rbac.mapper.RbacRelationMapper;
import com.enterprise.platform.iam.rbac.mapper.SysMenuMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** sys_menu tree CRUD (directory M / menu C / button F) for future frontend routing. */
@Service
public class MenuAdminService {

  private final SysMenuMapper menuMapper;
  private final RbacRelationMapper relationMapper;

  public MenuAdminService(SysMenuMapper menuMapper, RbacRelationMapper relationMapper) {
    this.menuMapper = menuMapper;
    this.relationMapper = relationMapper;
  }

  public List<MenuNode> tree() {
    long tenantId = RbacSupport.tenantId();
    List<SysMenuEntity> rows =
        menuMapper.selectList(
            new QueryWrapper<SysMenuEntity>()
                .eq("tenant_id", tenantId)
                .orderByAsc("sort_no", "id"));
    Map<Long, MenuBuilder> byId = new LinkedHashMap<>();
    for (SysMenuEntity row : rows) {
      if (row.getId() != null) {
        byId.putIfAbsent(row.getId(), new MenuBuilder(row));
      }
    }
    List<MenuBuilder> roots = new ArrayList<>();
    for (MenuBuilder builder : byId.values()) {
      Long parentId = builder.entity.getParentId();
      MenuBuilder parent = parentId == null ? null : byId.get(parentId);
      if (parent == null || parent == builder) {
        roots.add(builder);
      } else {
        parent.children.add(builder);
      }
    }
    return roots.stream().map(MenuBuilder::toNode).toList();
  }

  @Transactional
  public MenuNode create(SaveRequest request) {
    long tenantId = RbacSupport.tenantId();
    long parentId = request.parentId() == null || request.parentId() <= 0 ? 0L : request.parentId();
    if (parentId > 0) {
      requireMenu(tenantId, parentId);
    }
    SysMenuEntity entity = new SysMenuEntity();
    entity.setParentId(parentId);
    entity.setMenuName(request.menuName().trim());
    entity.setMenuType(normalizeMenuType(request.menuType()));
    entity.setRoutePath(request.routePath());
    entity.setComponentPath(request.componentPath());
    entity.setRedirect(request.redirect());
    entity.setIcon(request.icon());
    entity.setPermissionCode(permissionOf(request));
    entity.setSortNo(request.sortNo() == null ? 0 : request.sortNo());
    entity.setVisible(request.visible() == null ? 1 : request.visible());
    entity.setStatus(request.status() == null ? 1 : request.status());
    menuMapper.insert(entity);
    return toNode(entity);
  }

  @Transactional
  public MenuNode update(long id, UpdateRequest request) {
    long tenantId = RbacSupport.tenantId();
    SysMenuEntity current = requireMenu(tenantId, id);
    long parentId =
        request.parentId() == null
            ? (current.getParentId() == null ? 0L : current.getParentId())
            : request.parentId();
    if (parentId < 0) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "parentId 不能为负数");
    }
    if (parentId > 0) {
      requireMenu(tenantId, parentId);
      ensureNoCycle(tenantId, id, parentId);
    }
    current.setParentId(parentId);
    if (request.menuName() != null) {
      String menuName = request.menuName().trim();
      if (menuName.isEmpty()) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "menuName 不能为空");
      }
      current.setMenuName(menuName);
    }
    if (request.menuType() != null) {
      current.setMenuType(normalizeMenuType(request.menuType()));
    }
    if (request.routePath() != null) {
      current.setRoutePath(request.routePath());
    }
    if (request.componentPath() != null) {
      current.setComponentPath(request.componentPath());
    }
    if (request.redirect() != null) {
      current.setRedirect(request.redirect());
    }
    if (request.icon() != null) {
      current.setIcon(request.icon());
    }
    if (request.permissionCode() != null || request.perms() != null) {
      String value = request.permissionCode() != null ? request.permissionCode() : request.perms();
      String trimmed = value == null ? null : value.trim();
      current.setPermissionCode(trimmed == null || trimmed.isEmpty() ? null : trimmed);
    }
    if (request.sortNo() != null) {
      current.setSortNo(request.sortNo());
    }
    if (request.visible() != null) {
      current.setVisible(request.visible());
    }
    if (request.status() != null) {
      current.setStatus(request.status());
    }
    menuMapper.updateById(current);
    return toNode(current);
  }

  @Transactional
  public void delete(long id) {
    long tenantId = RbacSupport.tenantId();
    SysMenuEntity current = requireMenu(tenantId, id);
    Long children =
        menuMapper.selectCount(
            new QueryWrapper<SysMenuEntity>().eq("tenant_id", tenantId).eq("parent_id", id));
    if (children != null && children > 0) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "存在子菜单，不能删除");
    }
    relationMapper.deleteRoleMenusByMenu(tenantId, id);
    menuMapper.deleteById(current.getId());
  }

  private SysMenuEntity requireMenu(long tenantId, long id) {
    SysMenuEntity menu =
        menuMapper.selectOne(
            new QueryWrapper<SysMenuEntity>().eq("tenant_id", tenantId).eq("id", id));
    if (menu == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "菜单不存在或无权访问");
    }
    return menu;
  }

  /** Moving under one of its own descendants would create a cycle. */
  private void ensureNoCycle(long tenantId, long id, long newParentId) {
    long cursor = newParentId;
    int depth = 0;
    while (cursor > 0 && depth++ < 256) {
      if (cursor == id) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "不能将菜单移动到自身或其下级");
      }
      SysMenuEntity ancestor = requireMenu(tenantId, cursor);
      cursor = ancestor.getParentId() == null ? 0L : ancestor.getParentId();
    }
    if (depth >= 256) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "菜单层级过深或存在循环");
    }
  }

  private String normalizeMenuType(String raw) {
    String type = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
    if (!Objects.equals(type, "M") && !Objects.equals(type, "C") && !Objects.equals(type, "F")) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "menuType 只能为 M/C/F");
    }
    return type;
  }

  private String permissionOf(SaveRequest request) {
    String value = request.permissionCode() != null ? request.permissionCode() : request.perms();
    if (value == null) {
      return null;
    }
    String trimmed = value.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }

  private MenuNode toNode(SysMenuEntity entity) {
    return new MenuNode(
        entity.getId(),
        entity.getParentId(),
        entity.getMenuName(),
        entity.getMenuType(),
        entity.getRoutePath(),
        entity.getComponentPath(),
        entity.getRedirect(),
        entity.getIcon(),
        entity.getPermissionCode(),
        entity.getPermissionCode(),
        entity.getSortNo(),
        entity.getVisible(),
        entity.getStatus(),
        List.of());
  }

  private static final class MenuBuilder {

    private final SysMenuEntity entity;
    private final List<MenuBuilder> children = new ArrayList<>();

    private MenuBuilder(SysMenuEntity entity) {
      this.entity = entity;
    }

    private MenuNode toNode() {
      return new MenuNode(
          entity.getId(),
          entity.getParentId(),
          entity.getMenuName(),
          entity.getMenuType(),
          entity.getRoutePath(),
          entity.getComponentPath(),
          entity.getRedirect(),
          entity.getIcon(),
          entity.getPermissionCode(),
          entity.getPermissionCode(),
          entity.getSortNo(),
          entity.getVisible(),
          entity.getStatus(),
          children.stream().map(MenuBuilder::toNode).toList());
    }
  }
}
