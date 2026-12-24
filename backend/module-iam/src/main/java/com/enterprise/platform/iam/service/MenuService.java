package com.enterprise.platform.iam.service;

import com.enterprise.platform.iam.dto.AuthDtos.MenuNode;
import com.enterprise.platform.iam.mapper.IamAuthMapper;
import com.enterprise.platform.iam.mapper.MenuRow;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/** Builds the role-authorized sys_menu tree returned by /auth/me. */
@Service
public class MenuService {

  /**
   * Stage 14: short-TTL L1 cache keyed by tenant + user + a hash of the current permission codes. A
   * permission change changes the key immediately; role_menu/status edits become visible within the
   * 20s TTL (menu structures change rarely; /auth/me is a hot path on every page load).
   */
  private final Cache<String, List<MenuNode>> menuCache =
      Caffeine.newBuilder().maximumSize(10_000).expireAfterWrite(Duration.ofSeconds(20)).build();

  private final IamAuthMapper authMapper;
  private final PermissionService permissionService;

  public MenuService(IamAuthMapper authMapper, PermissionService permissionService) {
    this.authMapper = authMapper;
    this.permissionService = permissionService;
  }

  public List<MenuNode> menus(long tenantId, long userId) {
    List<String> permissions = permissionService.permissions(tenantId, userId);
    String cacheKey = tenantId + ":" + userId + ":" + permissions.hashCode();
    List<MenuNode> cached = menuCache.getIfPresent(cacheKey);
    if (cached != null) {
      return cached;
    }
    List<MenuRow> rows =
        authMapper.selectMenus(tenantId, userId).stream()
            .filter(
                row ->
                    row.getPermissionCode() == null
                        || row.getPermissionCode().isBlank()
                        || permissions.contains(row.getPermissionCode()))
            .toList();
    if (rows == null || rows.isEmpty()) {
      List<MenuNode> empty = List.of();
      menuCache.put(cacheKey, empty);
      return empty;
    }
    Map<Long, NodeBuilder> byId = new LinkedHashMap<>();
    for (MenuRow row : rows) {
      if (row.getId() != null) {
        byId.putIfAbsent(row.getId(), new NodeBuilder(row));
      }
    }
    List<NodeBuilder> roots = new ArrayList<>();
    for (NodeBuilder node : byId.values()) {
      Long parentId = node.row.getParentId();
      NodeBuilder parent = parentId == null ? null : byId.get(parentId);
      if (parent == null || parent == node) {
        roots.add(node);
      } else {
        parent.children.add(node);
      }
    }
    List<MenuNode> result = roots.stream().map(NodeBuilder::toNode).toList();
    menuCache.put(cacheKey, result);
    return result;
  }

  private static final class NodeBuilder {

    private final MenuRow row;
    private final List<NodeBuilder> children = new ArrayList<>();

    private NodeBuilder(MenuRow row) {
      this.row = row;
    }

    private MenuNode toNode() {
      return new MenuNode(
          row.getId(),
          row.getParentId(),
          row.getMenuName(),
          row.getMenuType(),
          row.getRoutePath(),
          row.getComponentPath(),
          row.getIcon(),
          row.getPermissionCode(),
          row.getPermissionCode(),
          row.getSortNo(),
          row.getVisible(),
          children.stream().map(NodeBuilder::toNode).toList());
    }
  }
}
