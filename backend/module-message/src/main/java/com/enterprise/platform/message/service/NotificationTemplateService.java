package com.enterprise.platform.message.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.exception.UnauthenticatedException;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.message.dto.MessageDtos.TemplateSaveRequest;
import com.enterprise.platform.message.dto.MessageDtos.TemplateView;
import com.enterprise.platform.message.entity.SysNotificationTemplateEntity;
import com.enterprise.platform.message.mapper.SysNotificationTemplateMapper;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/** CRUD and rendering for notification templates ({{variable}} placeholders). */
@Service
public class NotificationTemplateService {

  private static final Set<String> CHANNELS = Set.of("SITE", "EMAIL", "SMS");
  private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{\\s*([A-Za-z0-9_]+)\\s*}}");

  private final SysNotificationTemplateMapper templateMapper;

  public NotificationTemplateService(SysNotificationTemplateMapper templateMapper) {
    this.templateMapper = templateMapper;
  }

  public PageResult<TemplateView> list(
      long page, long size, String keyword, String channel, Integer status) {
    QueryWrapper<SysNotificationTemplateEntity> wrapper =
        new QueryWrapper<SysNotificationTemplateEntity>().eq("tenant_id", tenantId());
    String kw = trimToNull(keyword);
    if (kw != null) {
      wrapper.and(w -> w.like("template_code", kw).or().like("template_name", kw));
    }
    String ch = trimToNull(channel);
    if (ch != null) {
      wrapper.eq("channel", ch.toUpperCase());
    }
    if (status != null) {
      wrapper.eq("status", status);
    }
    wrapper.orderByDesc("created_at").orderByDesc("id");
    Page<SysNotificationTemplateEntity> query =
        new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 100));
    Page<SysNotificationTemplateEntity> result = templateMapper.selectPage(query, wrapper);
    return PageResult.of(
        result.getRecords().stream().map(TemplateView::from).toList(),
        result.getTotal(),
        result.getCurrent(),
        result.getSize());
  }

  public TemplateView get(long id) {
    return TemplateView.from(require(id));
  }

  public TemplateView create(TemplateSaveRequest request) {
    String channel = normalizeChannel(request.channel());
    int status = normalizeStatus(request.status());
    String code = request.templateCode().trim();
    if (templateMapper.countAnyByCode(tenantId(), code, 0L) > 0) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "模板编码已存在，请更换 templateCode");
    }
    SysNotificationTemplateEntity entity = new SysNotificationTemplateEntity();
    entity.setTenantId(tenantId());
    entity.setTemplateCode(code);
    entity.setTemplateName(request.templateName().trim());
    entity.setChannel(channel);
    entity.setTitleTemplate(request.titleTemplate().trim());
    entity.setContentTemplate(request.contentTemplate());
    entity.setStatus(status);
    entity.setRemark(request.remark());
    templateMapper.insert(entity);
    return TemplateView.from(entity);
  }

  public TemplateView update(long id, TemplateSaveRequest request) {
    SysNotificationTemplateEntity entity = require(id);
    String code = request.templateCode().trim();
    if (templateMapper.countAnyByCode(tenantId(), code, id) > 0) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "模板编码已存在，请更换 templateCode");
    }
    entity.setTemplateCode(code);
    entity.setTemplateName(request.templateName().trim());
    entity.setChannel(normalizeChannel(request.channel()));
    entity.setTitleTemplate(request.titleTemplate().trim());
    entity.setContentTemplate(request.contentTemplate());
    entity.setStatus(normalizeStatus(request.status()));
    entity.setRemark(request.remark());
    templateMapper.updateById(entity);
    return TemplateView.from(entity);
  }

  public void delete(long id) {
    require(id);
    templateMapper.deleteById(id);
  }

  /** Resolves an enabled template by code; disables/unknown codes are rejected. */
  public SysNotificationTemplateEntity requireEnabledByCode(String code) {
    SysNotificationTemplateEntity template =
        templateMapper.selectOne(
            new QueryWrapper<SysNotificationTemplateEntity>()
                .eq("tenant_id", tenantId())
                .eq("template_code", code.trim())
                .eq("status", 1));
    if (template == null) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "通知模板不存在或已停用：" + code);
    }
    return template;
  }

  public String render(String template, Map<String, Object> params) {
    if (template == null) {
      return null;
    }
    Matcher matcher = PLACEHOLDER.matcher(template);
    StringBuilder out = new StringBuilder();
    while (matcher.find()) {
      Object value = params == null ? null : params.get(matcher.group(1));
      matcher.appendReplacement(
          out, Matcher.quoteReplacement(value == null ? "" : String.valueOf(value)));
    }
    matcher.appendTail(out);
    return out.toString();
  }

  private SysNotificationTemplateEntity require(long id) {
    SysNotificationTemplateEntity entity = templateMapper.selectById(id);
    if (entity == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "通知模板不存在或无权访问");
    }
    return entity;
  }

  private String normalizeChannel(String raw) {
    String channel = raw == null || raw.isBlank() ? "SITE" : raw.trim().toUpperCase();
    if (!CHANNELS.contains(channel)) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "不支持的通知通道：" + raw);
    }
    return channel;
  }

  private int normalizeStatus(Integer raw) {
    int status = raw == null ? 1 : raw;
    if (status != 0 && status != 1) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "模板状态只能为 0 或 1");
    }
    return status;
  }

  private String trimToNull(String value) {
    if (value == null) {
      return null;
    }
    String trimmed = value.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }

  private long tenantId() {
    Long tenantId = TenantContext.getTenantId();
    if (tenantId == null) {
      throw new UnauthenticatedException();
    }
    return tenantId;
  }
}
