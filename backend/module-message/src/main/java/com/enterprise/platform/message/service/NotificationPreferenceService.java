package com.enterprise.platform.message.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.exception.UnauthenticatedException;
import com.enterprise.platform.common.tenant.CurrentUser;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.message.dto.MessageDtos.PreferenceItem;
import com.enterprise.platform.message.dto.MessageDtos.PreferenceView;
import com.enterprise.platform.message.entity.SysNotificationPreferenceEntity;
import com.enterprise.platform.message.mapper.SysNotificationPreferenceMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Service;

/** Per-user subscription preferences (notification type x channel). Missing rows default to on. */
@Service
public class NotificationPreferenceService {

  public static final List<String> TYPES = List.of("SYSTEM", "TODO", "ANNOUNCEMENT");
  public static final List<String> CHANNELS = List.of("SITE", "EMAIL", "SMS");
  private static final Set<String> TYPE_SET = Set.copyOf(TYPES);
  private static final Set<String> CHANNEL_SET = Set.copyOf(CHANNELS);

  private final SysNotificationPreferenceMapper preferenceMapper;

  public NotificationPreferenceService(SysNotificationPreferenceMapper preferenceMapper) {
    this.preferenceMapper = preferenceMapper;
  }

  public List<PreferenceView> list() {
    long tenantId = tenantId();
    long userId = userId();
    List<SysNotificationPreferenceEntity> rows =
        preferenceMapper.selectList(
            new QueryWrapper<SysNotificationPreferenceEntity>()
                .eq("tenant_id", tenantId)
                .eq("user_id", userId));
    List<PreferenceView> result = new ArrayList<>();
    for (String type : TYPES) {
      for (String channel : CHANNELS) {
        boolean enabled = true;
        for (SysNotificationPreferenceEntity row : rows) {
          if (type.equals(row.getNotificationType()) && channel.equals(row.getChannel())) {
            enabled = Integer.valueOf(1).equals(row.getEnabled());
            break;
          }
        }
        result.add(new PreferenceView(type, channel, enabled));
      }
    }
    return result;
  }

  public List<PreferenceView> update(List<PreferenceItem> items) {
    long tenantId = tenantId();
    long userId = userId();
    if (items == null) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "订阅偏好列表不能为空");
    }
    for (PreferenceItem item : items) {
      String type =
          item.notificationType() == null
              ? ""
              : item.notificationType().trim().toUpperCase(Locale.ROOT);
      String channel = item.channel() == null ? "" : item.channel().trim().toUpperCase(Locale.ROOT);
      if (!TYPE_SET.contains(type)) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "不支持的通知类型：" + item.notificationType());
      }
      if (!CHANNEL_SET.contains(channel)) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "不支持的通知通道：" + item.channel());
      }
      int enabled = Boolean.TRUE.equals(item.enabled()) ? 1 : 0;
      SysNotificationPreferenceEntity existing =
          preferenceMapper.findAny(tenantId, userId, type, channel);
      if (existing != null) {
        preferenceMapper.revive(existing.getId(), enabled, userId);
      } else {
        SysNotificationPreferenceEntity entity = new SysNotificationPreferenceEntity();
        entity.setTenantId(tenantId);
        entity.setUserId(userId);
        entity.setNotificationType(type);
        entity.setChannel(channel);
        entity.setEnabled(enabled);
        preferenceMapper.insert(entity);
      }
    }
    return list();
  }

  /** Effective subscription state; missing preference rows mean subscribed. */
  public boolean isEnabled(long tenantId, long userId, String type, String channel) {
    SysNotificationPreferenceEntity row = preferenceMapper.findAny(tenantId, userId, type, channel);
    if (row == null || !Integer.valueOf(0).equals(row.getDeleted())) {
      return true;
    }
    return Integer.valueOf(1).equals(row.getEnabled());
  }

  private long tenantId() {
    Long tenantId = TenantContext.getTenantId();
    if (tenantId == null) {
      throw new UnauthenticatedException();
    }
    return tenantId;
  }

  private long userId() {
    CurrentUser user = TenantContext.get();
    if (user == null) {
      throw new UnauthenticatedException();
    }
    return user.userId();
  }
}
