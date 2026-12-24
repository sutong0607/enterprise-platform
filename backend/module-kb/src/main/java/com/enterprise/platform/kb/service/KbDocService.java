package com.enterprise.platform.kb.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.kb.dto.KbDtos.DocSaveRequest;
import com.enterprise.platform.kb.dto.KbDtos.DocUpdateRequest;
import com.enterprise.platform.kb.dto.KbDtos.DocView;
import com.enterprise.platform.kb.dto.KbDtos.PublishRequest;
import com.enterprise.platform.kb.dto.KbDtos.RollbackRequest;
import com.enterprise.platform.kb.dto.KbDtos.VersionView;
import com.enterprise.platform.kb.entity.KbDocEntity;
import com.enterprise.platform.kb.entity.KbDocVersionEntity;
import com.enterprise.platform.kb.entity.KbSpaceEntity;
import com.enterprise.platform.kb.mapper.KbDocMapper;
import com.enterprise.platform.kb.mapper.KbDocVersionMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Knowledge-base document tree. Markdown documents move DRAFT → PUBLISHED; every publish (and
 * rollback, which appends a new version) stores an immutable version snapshot. Only PUBLISHED,
 * visible documents enter the unified search index.
 */
@Service
public class KbDocService {

  private static final Set<String> VISIBILITIES = Set.of("INHERIT", "RESTRICTED", "PRIVATE");
  private static final Set<String> DOC_TYPES = Set.of("DIR", "DOC");

  private final KbDocMapper docMapper;
  private final KbDocVersionMapper versionMapper;
  private final KbSpaceService spaceService;
  private final KbAccess access;
  private final KbSearchSync searchSync;

  public KbDocService(
      KbDocMapper docMapper,
      KbDocVersionMapper versionMapper,
      KbSpaceService spaceService,
      KbAccess access,
      KbSearchSync searchSync) {
    this.docMapper = docMapper;
    this.versionMapper = versionMapper;
    this.spaceService = spaceService;
    this.access = access;
    this.searchSync = searchSync;
  }

  public List<DocView> list(long spaceId, String keyword, String status) {
    KbSpaceEntity space = spaceService.requireVisible(spaceId);
    String kw =
        keyword == null || keyword.isBlank() ? null : keyword.trim().toLowerCase(Locale.ROOT);
    String statusFilter =
        status == null || status.isBlank() ? null : status.trim().toUpperCase(Locale.ROOT);
    if (statusFilter != null && !Set.of("DRAFT", "PUBLISHED").contains(statusFilter)) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "status 只能是 DRAFT/PUBLISHED");
    }
    long userId = userId();
    Set<Long> roleIds = access.roleIds(userId);
    boolean editDrafts = canEditDrafts();
    List<DocView> out = new ArrayList<>();
    for (KbDocEntity doc :
        docMapper.selectList(
            new QueryWrapper<KbDocEntity>()
                .eq("tenant_id", tenantId())
                .eq("space_id", spaceId)
                .orderByAsc("parent_id")
                .orderByAsc("sort_no")
                .orderByAsc("id"))) {
      if (!access.docVisible(space, doc, userId, roleIds, editDrafts)) continue;
      if (statusFilter != null && !statusFilter.equals(doc.getStatus())) continue;
      if (kw != null) {
        String name = doc.getDocName() == null ? "" : doc.getDocName().toLowerCase(Locale.ROOT);
        String content = doc.getContent() == null ? "" : doc.getContent().toLowerCase(Locale.ROOT);
        if (!name.contains(kw) && !content.contains(kw)) continue;
      }
      out.add(toView(doc));
    }
    return out;
  }

  public DocView get(long id) {
    return toView(requireVisibleDoc(id));
  }

  @Transactional
  public DocView create(DocSaveRequest request) {
    KbSpaceEntity space = spaceService.requireVisible(request.spaceId());
    String type = normalizeType(request.docType(), "DOC");
    long parentId = resolveParent(space, request.parentId() == null ? 0L : request.parentId(), 0L);
    String visibility = normalizeVisibility(request.visibility(), "INHERIT");
    KbDocEntity doc = new KbDocEntity();
    doc.setTenantId(tenantId());
    doc.setSpaceId(space.getId());
    doc.setParentId(parentId);
    doc.setDocName(requiredName(request.docName()));
    doc.setDocType(type);
    doc.setContent(
        "DIR".equals(type) ? null : (request.content() == null ? "" : request.content()));
    doc.setVisibility(visibility);
    doc.setVisibleRolesJson(rolesJson(visibility, request.visibleRoles()));
    doc.setStatus("DRAFT");
    doc.setCurrentVersion(0);
    doc.setPublishedVersion(0);
    doc.setSortNo(request.sortNo() == null ? 0 : request.sortNo());
    docMapper.insert(doc);
    return toView(doc);
  }

  @Transactional
  public DocView update(long id, DocUpdateRequest request) {
    KbDocEntity doc = requireVisibleDoc(id);
    KbSpaceEntity space = spaceService.requireVisible(doc.getSpaceId());
    long parentId = resolveParent(space, request.parentId() == null ? 0L : request.parentId(), id);
    ensureNoCycle(id, parentId);
    String visibility = normalizeVisibility(request.visibility(), doc.getVisibility());
    String previousStatus = doc.getStatus();
    doc.setParentId(parentId);
    doc.setDocName(requiredName(request.docName()));
    if (!"DIR".equals(doc.getDocType())) {
      doc.setContent(request.content() == null ? "" : request.content());
    }
    doc.setVisibility(visibility);
    doc.setVisibleRolesJson(rolesJson(visibility, request.visibleRoles()));
    if (request.sortNo() != null) doc.setSortNo(request.sortNo());
    // Any content/metadata change to a published document takes it offline until it is
    // re-published.
    doc.setStatus("DRAFT");
    int rows = docMapper.updateById(doc);
    if (rows != 1) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "文档已被修改，请刷新后重试");
    }
    if ("PUBLISHED".equals(previousStatus)) {
      searchSync.remove(tenantId(), id);
    }
    return toView(doc);
  }

  @Transactional
  public DocView publish(long id, PublishRequest request) {
    KbDocEntity doc = requireVisibleDoc(id);
    KbSpaceEntity space = spaceService.requireVisible(doc.getSpaceId());
    if (!"DOC".equals(doc.getDocType())) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "目录不能发布，请发布具体文档");
    }
    if (doc.getContent() == null || doc.getContent().isBlank()) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "文档内容不能为空，无法发布");
    }
    int versionNo = (doc.getCurrentVersion() == null ? 0 : doc.getCurrentVersion()) + 1;
    insertVersion(doc, versionNo, request == null ? null : request.remark());
    doc.setCurrentVersion(versionNo);
    doc.setPublishedVersion(versionNo);
    doc.setStatus("PUBLISHED");
    int rows = docMapper.updateById(doc);
    if (rows != 1) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "文档已被修改，请刷新后重试");
    }
    searchSync.index(space, doc);
    Map<String, Object> extra = new LinkedHashMap<>();
    extra.put("version", versionNo);
    searchSync.webhook(space, doc, "published", extra);
    return toView(doc);
  }

  @Transactional
  public DocView rollback(long id, int versionNo, RollbackRequest request) {
    KbDocEntity doc = requireVisibleDoc(id);
    KbSpaceEntity space = spaceService.requireVisible(doc.getSpaceId());
    KbDocVersionEntity target =
        versionMapper.selectOne(
            new QueryWrapper<KbDocVersionEntity>()
                .eq("tenant_id", tenantId())
                .eq("doc_id", id)
                .eq("version_no", versionNo));
    if (target == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "历史版本不存在：" + versionNo);
    }
    int newVersion = (doc.getCurrentVersion() == null ? 0 : doc.getCurrentVersion()) + 1;
    KbDocVersionEntity next = new KbDocVersionEntity();
    next.setTenantId(tenantId());
    next.setDocId(doc.getId());
    next.setVersionNo(newVersion);
    next.setDocName(target.getDocName());
    next.setContent(target.getContent());
    String remark =
        request != null && request.remark() != null && !request.remark().isBlank()
            ? request.remark().trim()
            : "rollback to v" + versionNo;
    next.setRemark(remark.length() > 500 ? remark.substring(0, 500) : remark);
    versionMapper.insert(next);

    doc.setDocName(target.getDocName());
    doc.setContent(target.getContent());
    doc.setCurrentVersion(newVersion);
    doc.setPublishedVersion(newVersion);
    doc.setStatus("PUBLISHED");
    int rows = docMapper.updateById(doc);
    if (rows != 1) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "文档已被修改，请刷新后重试");
    }
    // An old version could predate a document-type rule change; directories never have versions.
    searchSync.index(space, doc);
    Map<String, Object> extra = new LinkedHashMap<>();
    extra.put("version", newVersion);
    extra.put("fromVersion", versionNo);
    searchSync.webhook(space, doc, "rollback", extra);
    return toView(doc);
  }

  public List<VersionView> versions(long id) {
    requireVisibleDoc(id);
    return versionMapper
        .selectList(
            new QueryWrapper<KbDocVersionEntity>()
                .eq("tenant_id", tenantId())
                .eq("doc_id", id)
                .orderByDesc("version_no"))
        .stream()
        .map(
            e ->
                new VersionView(
                    e.getId(),
                    e.getDocId(),
                    e.getVersionNo(),
                    e.getDocName(),
                    e.getContent(),
                    e.getRemark(),
                    e.getCreatedBy(),
                    e.getCreatedAt()))
        .toList();
  }

  @Transactional
  public void delete(long id) {
    KbDocEntity doc = requireVisibleDoc(id);
    long children =
        docMapper.selectCount(
            new QueryWrapper<KbDocEntity>()
                .eq("tenant_id", tenantId())
                .eq("space_id", doc.getSpaceId())
                .eq("parent_id", id));
    if (children > 0) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "目录下仍有子节点，不能删除");
    }
    docMapper.deleteById(doc.getId());
    searchSync.remove(tenantId(), id);
    KbSpaceEntity space = spaceService.requireById(doc.getSpaceId());
    searchSync.webhook(space, doc, "deleted", null);
  }

  /**
   * Visibility check for direct reads: space rule AND document rule; DRAFT additionally requires
   * the creator or an editor/publisher (kb:doc:edit / kb:doc:publish).
   */
  public KbDocEntity requireVisibleDoc(long id) {
    KbDocEntity doc = docMapper.selectById(id);
    if (doc == null || doc.getTenantId() == null || !doc.getTenantId().equals(tenantId())) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "文档不存在或无权访问");
    }
    KbSpaceEntity space = spaceService.requireById(doc.getSpaceId());
    long userId = userId();
    Set<Long> roles = access.roleIds(userId);
    if (!access.docVisible(space, doc, userId, roles, canEditDrafts())) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "文档不存在或无权访问");
    }
    return doc;
  }

  private void insertVersion(KbDocEntity doc, int versionNo, String remark) {
    KbDocVersionEntity version = new KbDocVersionEntity();
    version.setTenantId(tenantId());
    version.setDocId(doc.getId());
    version.setVersionNo(versionNo);
    version.setDocName(doc.getDocName());
    version.setContent(doc.getContent());
    version.setRemark(
        remark == null || remark.isBlank()
            ? null
            : (remark.length() > 500 ? remark.substring(0, 500) : remark));
    versionMapper.insert(version);
  }

  private long resolveParent(KbSpaceEntity space, long parentId, long selfId) {
    if (parentId == 0) return 0L;
    if (parentId == selfId) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "父节点不能是自身");
    }
    KbDocEntity parent = docMapper.selectById(parentId);
    if (parent == null
        || parent.getTenantId() == null
        || !parent.getTenantId().equals(space.getTenantId())
        || !parent.getSpaceId().equals(space.getId())) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "父目录不存在或不在同一空间");
    }
    if (!"DIR".equals(parent.getDocType())) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "父节点必须是目录");
    }
    if (!access.docVisible(space, parent, userId(), access.roleIds(userId()), canEditDrafts())) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "父目录不存在或无权访问");
    }
    return parent.getId();
  }

  private void ensureNoCycle(long docId, long parentId) {
    long current = parentId;
    int guard = 0;
    while (current != 0 && guard++ < 128) {
      if (current == docId) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "不能将目录移动到自己的子节点下");
      }
      KbDocEntity parent = docMapper.selectById(current);
      if (parent == null || parent.getParentId() == null) break;
      current = parent.getParentId();
    }
  }

  private String normalizeType(String raw, String fallback) {
    if (raw == null || raw.isBlank()) return fallback;
    String value = raw.trim().toUpperCase(Locale.ROOT);
    if (!DOC_TYPES.contains(value)) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "docType 只能是 DIR 或 DOC");
    }
    return value;
  }

  private String normalizeVisibility(String raw, String fallback) {
    if (raw == null || raw.isBlank()) return fallback;
    String value = raw.trim().toUpperCase(Locale.ROOT);
    if (!VISIBILITIES.contains(value)) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "文档可见性只能是 INHERIT/RESTRICTED/PRIVATE");
    }
    return value;
  }

  private String rolesJson(String visibility, List<Long> roles) {
    if (!"RESTRICTED".equals(visibility)) return null;
    return KbAccess.rolesJson(spaceService.validateRoles(roles, true));
  }

  private String requiredName(String value) {
    String name = value == null ? null : value.trim();
    if (name == null || name.isEmpty())
      throw new BusinessException(ErrorCode.PARAM_ERROR, "文档名称不能为空");
    if (name.length() > 255) throw new BusinessException(ErrorCode.PARAM_ERROR, "文档名称不能超过 255 个字符");
    return name;
  }

  public static DocView toView(KbDocEntity doc) {
    return new DocView(
        doc.getId(),
        doc.getSpaceId(),
        doc.getParentId(),
        doc.getDocName(),
        doc.getDocType(),
        doc.getContent(),
        doc.getVisibility(),
        KbAccess.parseRoles(doc.getVisibleRolesJson()),
        doc.getStatus(),
        doc.getCurrentVersion() == null ? 0 : doc.getCurrentVersion(),
        doc.getPublishedVersion() == null ? 0 : doc.getPublishedVersion(),
        doc.getSortNo() == null ? 0 : doc.getSortNo(),
        doc.getCreatedBy(),
        doc.getCreatedAt(),
        doc.getUpdatedAt());
  }

  private boolean canEditDrafts() {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication == null || authentication.getAuthorities() == null) return false;
    for (GrantedAuthority authority : authentication.getAuthorities()) {
      String value = authority == null ? null : authority.getAuthority();
      if ("kb:doc:edit".equals(value) || "kb:doc:publish".equals(value)) return true;
    }
    return false;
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
