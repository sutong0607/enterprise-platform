package com.enterprise.platform.kb.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.iam.rbac.service.UserDirectoryService;
import com.enterprise.platform.kb.dto.KbDtos.SpaceSaveRequest;
import com.enterprise.platform.kb.dto.KbDtos.SpaceView;
import com.enterprise.platform.kb.entity.KbDocEntity;
import com.enterprise.platform.kb.entity.KbSpaceEntity;
import com.enterprise.platform.kb.mapper.KbDocMapper;
import com.enterprise.platform.kb.mapper.KbSpaceMapper;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Knowledge spaces with PUBLIC / ROLES / PRIVATE visibility. */
@Service
public class KbSpaceService {

  private static final Set<String> VISIBILITIES = Set.of("PUBLIC", "ROLES", "PRIVATE");

  private final KbSpaceMapper spaceMapper;
  private final KbDocMapper docMapper;
  private final KbAccess access;
  private final KbSearchSync searchSync;
  private final UserDirectoryService userDirectory;

  public KbSpaceService(
      KbSpaceMapper spaceMapper,
      KbDocMapper docMapper,
      KbAccess access,
      KbSearchSync searchSync,
      UserDirectoryService userDirectory) {
    this.spaceMapper = spaceMapper;
    this.docMapper = docMapper;
    this.access = access;
    this.searchSync = searchSync;
    this.userDirectory = userDirectory;
  }

  public List<SpaceView> list() {
    long userId = userId();
    Set<Long> roleIds = access.roleIds(userId);
    return spaceMapper
        .selectList(new QueryWrapper<KbSpaceEntity>().orderByDesc("created_at"))
        .stream()
        .filter(space -> access.spaceVisible(space, userId, roleIds))
        .map(KbSpaceService::toView)
        .toList();
  }

  public SpaceView get(long id) {
    return toView(requireVisible(id));
  }

  @Transactional
  public SpaceView create(SpaceSaveRequest request) {
    long tenant = tenantId();
    long userId = userId();
    KbSpaceEntity entity = new KbSpaceEntity();
    entity.setTenantId(tenant);
    entity.setSpaceName(requiredName(request.spaceName()));
    entity.setDescription(trim(request.description()));
    String visibility = normalizeVisibility(request.visibility(), "PUBLIC");
    entity.setVisibility(visibility);
    entity.setVisibleRolesJson(rolesJson(visibility, request.visibleRoles()));
    entity.setOwnerId(userId);
    spaceMapper.insert(entity);
    return toView(entity);
  }

  @Transactional
  public SpaceView update(long id, SpaceSaveRequest request) {
    KbSpaceEntity entity = requireVisible(id);
    entity.setSpaceName(requiredName(request.spaceName()));
    entity.setDescription(trim(request.description()));
    String visibility = normalizeVisibility(request.visibility(), entity.getVisibility());
    entity.setVisibility(visibility);
    entity.setVisibleRolesJson(rolesJson(visibility, request.visibleRoles()));
    spaceMapper.updateById(entity);
    reindexSpace(entity);
    // The updater may deliberately remove their own role from a ROLES space; return the updated
    // projection directly instead of re-checking visibility after the change.
    return toView(entity);
  }

  @Transactional
  public void delete(long id) {
    KbSpaceEntity entity = requireVisible(id);
    long docs =
        docMapper.selectCount(
            new QueryWrapper<KbDocEntity>().eq("tenant_id", tenantId()).eq("space_id", id));
    if (docs > 0) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "空间下仍有文档，不能删除");
    }
    spaceMapper.deleteById(entity.getId());
  }

  /** Returns the space when it exists in the caller's tenant and passes the visibility rule. */
  public KbSpaceEntity requireVisible(long id) {
    KbSpaceEntity space = spaceMapper.selectById(id);
    if (space == null
        || space.getTenantId() == null
        || !space.getTenantId().equals(tenantId())
        || !access.spaceVisible(space, userId(), access.roleIds(userId()))) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "知识库空间不存在或无权访问");
    }
    return space;
  }

  public KbSpaceEntity requireById(long id) {
    KbSpaceEntity space = spaceMapper.selectById(id);
    if (space == null || space.getTenantId() == null || !space.getTenantId().equals(tenantId())) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "知识库空间不存在");
    }
    return space;
  }

  /** Re-publish index metadata for every PUBLISHED doc after space visibility/roles change. */
  private void reindexSpace(KbSpaceEntity space) {
    List<KbDocEntity> docs =
        docMapper.selectList(
            new QueryWrapper<KbDocEntity>()
                .eq("tenant_id", space.getTenantId())
                .eq("space_id", space.getId()));
    for (KbDocEntity doc : docs) {
      if ("PUBLISHED".equals(doc.getStatus())) {
        searchSync.index(space, doc);
      } else {
        searchSync.remove(space.getTenantId(), doc.getId());
      }
    }
  }

  private String normalizeVisibility(String raw, String fallback) {
    if (raw == null || raw.isBlank()) return fallback;
    String value = raw.trim().toUpperCase(Locale.ROOT);
    if (!VISIBILITIES.contains(value)) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "空间可见性只能是 PUBLIC/ROLES/PRIVATE");
    }
    return value;
  }

  private String rolesJson(String visibility, List<Long> roles) {
    if ("PUBLIC".equals(visibility) || "PRIVATE".equals(visibility)) return null;
    List<Long> validated = validateRoles(roles, true);
    return KbAccess.rolesJson(validated);
  }

  /** Validates role ids against the active roles of the current tenant. */
  public List<Long> validateRoles(List<Long> roles, boolean required) {
    if (roles == null || roles.isEmpty()) {
      if (required) throw new BusinessException(ErrorCode.PARAM_ERROR, "该可见性至少需要一个可见角色");
      return List.of();
    }
    Set<Long> active = new HashSet<>();
    for (UserDirectoryService.RoleBrief role : userDirectory.listActiveRoles()) {
      if (role.id() != null) active.add(role.id());
    }
    for (Long role : roles) {
      if (role == null || !active.contains(role)) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "角色不存在或未启用：" + role);
      }
    }
    return roles;
  }

  public static SpaceView toView(KbSpaceEntity space) {
    return new SpaceView(
        space.getId(),
        space.getSpaceName(),
        space.getDescription(),
        space.getVisibility(),
        KbAccess.parseRoles(space.getVisibleRolesJson()),
        space.getOwnerId(),
        space.getCreatedAt(),
        space.getUpdatedAt());
  }

  private String requiredName(String value) {
    String name = trim(value);
    if (name == null) throw new BusinessException(ErrorCode.PARAM_ERROR, "空间名称不能为空");
    if (name.length() > 128) throw new BusinessException(ErrorCode.PARAM_ERROR, "空间名称不能超过 128 个字符");
    return name;
  }

  private String trim(String value) {
    if (value == null) return null;
    String trimmed = value.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }

  private long tenantId() {
    Long tenant = TenantContext.getTenantId();
    if (tenant == null) throw new BusinessException(ErrorCode.UNAUTHORIZED, "缺少租户上下文");
    return tenant;
  }

  private long userId() {
    Long user = TenantContext.getUserId();
    if (user == null) throw new BusinessException(ErrorCode.UNAUTHORIZED, "缺少用户上下文");
    return user;
  }
}
