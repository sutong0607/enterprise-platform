package com.enterprise.platform.open.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.iam.rbac.service.UserDirectoryService;
import com.enterprise.platform.open.dto.OpenDtos.AppCreatedView;
import com.enterprise.platform.open.dto.OpenDtos.AppSaveRequest;
import com.enterprise.platform.open.dto.OpenDtos.AppView;
import com.enterprise.platform.open.entity.OpenAppEntity;
import com.enterprise.platform.open.mapper.OpenAppMapper;
import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * AppKey/AppSecret lifecycle: create (secret shown once), update, disable/enable, rotate, delete.
 */
@Service
public class OpenAppService {

  private static final Pattern SCOPE = Pattern.compile("^[a-zA-Z][a-zA-Z0-9_.:-]{0,63}$");
  private static final int MAX_REDIRECT_URIS = 20;
  private static final int MAX_SCOPES = 20;

  private final OpenAppMapper appMapper;
  private final OpenCryptoService crypto;
  private final UserDirectoryService userDirectory;

  public OpenAppService(
      OpenAppMapper appMapper, OpenCryptoService crypto, UserDirectoryService userDirectory) {
    this.appMapper = appMapper;
    this.crypto = crypto;
    this.userDirectory = userDirectory;
  }

  public PageResult<AppView> list(long page, long size, String keyword, String status) {
    long safePage = Math.max(1, page);
    long safeSize = Math.max(1, Math.min(size, 100));
    QueryWrapper<OpenAppEntity> wrapper = new QueryWrapper<>();
    wrapper.eq("tenant_id", tenantId());
    String kw = trim(keyword);
    if (kw != null) {
      wrapper.and(w -> w.like("app_name", kw).or().like("app_key", kw));
    }
    String st = trim(status);
    if (st != null) wrapper.eq("status", st.toUpperCase(Locale.ROOT));
    wrapper.orderByDesc("created_at").orderByDesc("id");
    Page<OpenAppEntity> result = appMapper.selectPage(new Page<>(safePage, safeSize), wrapper);
    return PageResult.of(
        result.getRecords().stream().map(this::toView).toList(),
        result.getTotal(),
        result.getCurrent(),
        result.getSize());
  }

  public AppView get(long id) {
    return toView(require(id));
  }

  @Transactional
  public AppCreatedView create(AppSaveRequest request) {
    long tenant = tenantId();
    OpenAppEntity entity = new OpenAppEntity();
    entity.setTenantId(tenant);
    entity.setAppName(requiredName(request.appName()));
    entity.setAppKey(generateUniqueAppKey());
    String secret = crypto.randomSecret("sk_", 24);
    entity.setSecretCipher(crypto.encrypt(secret));
    entity.setSecretPrefix(secret.substring(0, Math.min(8, secret.length())));
    entity.setDescription(trim(request.description()));
    entity.setRedirectUris(joinUris(validateRedirectUris(request.redirectUris())));
    entity.setScopes(joinScopes(validateScopes(request.scopes())));
    entity.setRateLimitPerMinute(rateLimit(request.rateLimitPerMinute()));
    entity.setStatus("ENABLED");
    long owner = request.ownerId() == null ? currentUserId() : request.ownerId();
    if (owner <= 0 || !userDirectory.existsActiveUser(owner)) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "负责人不存在或未启用");
    }
    entity.setOwnerId(owner);
    appMapper.insert(entity);
    return new AppCreatedView(toView(entity), secret);
  }

  @Transactional
  public AppView update(long id, AppSaveRequest request) {
    OpenAppEntity entity = require(id);
    entity.setAppName(requiredName(request.appName()));
    entity.setDescription(trim(request.description()));
    entity.setRedirectUris(joinUris(validateRedirectUris(request.redirectUris())));
    entity.setScopes(joinScopes(validateScopes(request.scopes())));
    entity.setRateLimitPerMinute(rateLimit(request.rateLimitPerMinute()));
    if (request.ownerId() != null) {
      if (request.ownerId() <= 0 || !userDirectory.existsActiveUser(request.ownerId())) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "负责人不存在或未启用");
      }
      entity.setOwnerId(request.ownerId());
    }
    appMapper.updateById(entity);
    return toView(require(id));
  }

  @Transactional
  public AppView changeStatus(long id, String status) {
    OpenAppEntity entity = require(id);
    entity.setStatus(status);
    appMapper.updateById(entity);
    return toView(require(id));
  }

  @Transactional
  public AppCreatedView rotateSecret(long id) {
    OpenAppEntity entity = require(id);
    String secret = crypto.randomSecret("sk_", 24);
    entity.setSecretCipher(crypto.encrypt(secret));
    entity.setSecretPrefix(secret.substring(0, Math.min(8, secret.length())));
    appMapper.updateById(entity);
    return new AppCreatedView(toView(require(id)), secret);
  }

  @Transactional
  public void delete(long id) {
    OpenAppEntity entity = require(id);
    appMapper.deleteById(entity.getId());
  }

  public OpenAppEntity require(long id) {
    OpenAppEntity entity = appMapper.selectById(id);
    if (entity == null || entity.getTenantId() == null || entity.getTenantId() != tenantId()) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "应用不存在");
    }
    return entity;
  }

  public AppView toView(OpenAppEntity e) {
    return new AppView(
        e.getId(),
        e.getAppName(),
        e.getAppKey(),
        e.getSecretPrefix(),
        e.getDescription(),
        split(e.getRedirectUris()),
        split(e.getScopes()),
        e.getRateLimitPerMinute() == null ? 60 : e.getRateLimitPerMinute(),
        e.getStatus(),
        e.getOwnerId(),
        e.getCreatedAt(),
        e.getUpdatedAt());
  }

  public static List<String> split(String csv) {
    List<String> out = new ArrayList<>();
    if (csv == null || csv.isBlank()) return out;
    for (String part : csv.split(",")) {
      String value = part.trim();
      if (!value.isEmpty()) out.add(value);
    }
    return out;
  }

  public static String joinCsv(List<String> values) {
    return values == null ? null : String.join(",", new LinkedHashSet<>(values));
  }

  private String generateUniqueAppKey() {
    for (int i = 0; i < 5; i++) {
      String key = crypto.randomSecret("ak_", 18);
      Long count = appMapper.selectCount(new QueryWrapper<OpenAppEntity>().eq("app_key", key));
      if (count == null || count == 0) return key;
    }
    throw new BusinessException(ErrorCode.BUSINESS_ERROR, "AppKey 生成失败，请重试");
  }

  private String requiredName(String value) {
    String name = trim(value);
    if (name == null) throw new BusinessException(ErrorCode.PARAM_ERROR, "应用名称不能为空");
    if (name.length() > 128) throw new BusinessException(ErrorCode.PARAM_ERROR, "应用名称不能超过 128 个字符");
    return name;
  }

  private List<String> validateRedirectUris(List<String> values) {
    List<String> out = new ArrayList<>();
    if (values == null) return out;
    for (String raw : values) {
      String value = trim(raw);
      if (value == null) continue;
      if (value.length() > 512) throw new BusinessException(ErrorCode.PARAM_ERROR, "回调地址过长");
      try {
        URI uri = URI.create(value);
        String scheme = uri.getScheme();
        if (scheme == null
            || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))
            || uri.getHost() == null
            || uri.getFragment() != null) {
          throw new IllegalArgumentException();
        }
      } catch (RuntimeException ex) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "回调地址必须是合法的 http/https URI：" + value);
      }
      out.add(value);
    }
    if (out.size() > MAX_REDIRECT_URIS) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "回调地址最多 20 个");
    }
    return out;
  }

  private List<String> validateScopes(List<String> values) {
    List<String> out = new ArrayList<>();
    if (values == null || values.isEmpty()) {
      out.add("profile");
      return out;
    }
    for (String raw : values) {
      String value = trim(raw);
      if (value == null) continue;
      if (!SCOPE.matcher(value).matches()) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "scope 格式不合法：" + value);
      }
      out.add(value);
    }
    if (out.isEmpty()) out.add("profile");
    if (out.size() > MAX_SCOPES) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "scope 最多 20 个");
    }
    return out;
  }

  private String joinUris(List<String> uris) {
    return uris.isEmpty() ? null : String.join(",", uris);
  }

  private String joinScopes(List<String> scopes) {
    return String.join(",", new LinkedHashSet<>(scopes));
  }

  private int rateLimit(Integer requested) {
    int value = requested == null ? 60 : requested;
    if (value < 1 || value > 100000) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "限流次数必须在 1-100000 之间");
    }
    return value;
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

  private long currentUserId() {
    Long user = TenantContext.getUserId();
    return user == null ? 0L : user;
  }
}
