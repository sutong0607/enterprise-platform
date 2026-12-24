package com.enterprise.platform.message.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.exception.UnauthenticatedException;
import com.enterprise.platform.common.tenant.CurrentUser;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.iam.rbac.service.UserDirectoryService;
import com.enterprise.platform.message.dto.MessageDtos.NotificationView;
import com.enterprise.platform.message.dto.MessageDtos.ReadAllResult;
import com.enterprise.platform.message.dto.MessageDtos.SendNotificationRequest;
import com.enterprise.platform.message.dto.MessageDtos.SendNotificationResult;
import com.enterprise.platform.message.entity.SysNotificationEntity;
import com.enterprise.platform.message.entity.SysNotificationTemplateEntity;
import com.enterprise.platform.message.mapper.SysNotificationMapper;
import com.enterprise.platform.message.notification.Notifier;
import com.enterprise.platform.message.notification.Notifier.NotificationMessage;
import com.enterprise.platform.message.ws.MessagePushPublisher;
import com.enterprise.platform.message.ws.PushMessage;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;

/** In-app notifications: inbox, unread counters, read state, sending and channel dispatch. */
@Service
public class NotificationService {

  private static final DateTimeFormatter TIME_FORMAT =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
  private static final Set<String> TYPES = Set.copyOf(NotificationPreferenceService.TYPES);
  private static final Set<String> CHANNELS = Set.copyOf(NotificationPreferenceService.CHANNELS);

  private final SysNotificationMapper notificationMapper;
  private final NotificationTemplateService templateService;
  private final NotificationPreferenceService preferenceService;
  private final UserDirectoryService userDirectoryService;
  private final MessagePushPublisher pushPublisher;
  private final Map<String, Notifier> notifiers = new HashMap<>();

  public NotificationService(
      SysNotificationMapper notificationMapper,
      NotificationTemplateService templateService,
      NotificationPreferenceService preferenceService,
      UserDirectoryService userDirectoryService,
      MessagePushPublisher pushPublisher,
      List<Notifier> notifierList) {
    this.notificationMapper = notificationMapper;
    this.templateService = templateService;
    this.preferenceService = preferenceService;
    this.userDirectoryService = userDirectoryService;
    this.pushPublisher = pushPublisher;
    for (Notifier notifier : notifierList) {
      notifiers.put(notifier.channel(), notifier);
    }
  }

  // ------------------------------------------------------------------ personal inbox

  public PageResult<NotificationView> listMine(
      long page, long size, Integer isRead, String notificationType) {
    QueryWrapper<SysNotificationEntity> wrapper =
        new QueryWrapper<SysNotificationEntity>()
            .eq("tenant_id", tenantId())
            .eq("receiver_id", userId())
            .eq("channel", "SITE");
    if (isRead != null) {
      wrapper.eq("is_read", isRead);
    }
    String type = normalizeType(notificationType, true);
    if (type != null) {
      wrapper.eq("notification_type", type);
    }
    wrapper.orderByDesc("created_at").orderByDesc("id");
    Page<SysNotificationEntity> query =
        new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 100));
    Page<SysNotificationEntity> result = notificationMapper.selectPage(query, wrapper);
    return PageResult.of(
        result.getRecords().stream().map(NotificationView::from).toList(),
        result.getTotal(),
        result.getCurrent(),
        result.getSize());
  }

  public long unreadCount() {
    return unreadCountFor(tenantId(), userId());
  }

  public long unreadCountFor(long tenantId, long userId) {
    TenantContext.Snapshot snapshot =
        TenantContext.Snapshot.from(new CurrentUser(userId, tenantId, "unread-count"));
    try {
      Long count =
          TenantContext.callWith(
              snapshot,
              () ->
                  notificationMapper.selectCount(
                      new QueryWrapper<SysNotificationEntity>()
                          .eq("tenant_id", tenantId)
                          .eq("receiver_id", userId)
                          .eq("channel", "SITE")
                          .eq("is_read", 0)));
      return count == null ? 0L : count;
    } catch (RuntimeException ex) {
      throw ex;
    } catch (Exception ex) {
      throw new IllegalStateException(ex);
    }
  }

  public NotificationView markRead(long id) {
    SysNotificationEntity entity =
        notificationMapper.selectOne(
            new QueryWrapper<SysNotificationEntity>()
                .eq("tenant_id", tenantId())
                .eq("id", id)
                .eq("receiver_id", userId())
                .eq("channel", "SITE"));
    if (entity == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "通知不存在或无权访问");
    }
    if (!Integer.valueOf(1).equals(entity.getIsRead())) {
      entity.setIsRead(1);
      entity.setReadAt(LocalDateTime.now());
      notificationMapper.updateById(entity);
    }
    pushUnread(tenantId(), userId());
    return NotificationView.from(entity);
  }

  public ReadAllResult markAllRead() {
    LocalDateTime now = LocalDateTime.now();
    UpdateWrapper<SysNotificationEntity> wrapper =
        new UpdateWrapper<SysNotificationEntity>()
            .eq("tenant_id", tenantId())
            .eq("receiver_id", userId())
            .eq("channel", "SITE")
            .eq("is_read", 0)
            .set("is_read", 1)
            .set("read_at", now)
            .set("updated_at", now)
            .set("updated_by", userId());
    int updated = notificationMapper.update(null, wrapper);
    pushUnread(tenantId(), userId());
    return new ReadAllResult(updated);
  }

  // ------------------------------------------------------------------ admin

  public PageResult<NotificationView> adminList(
      long page,
      long size,
      Long receiverId,
      Integer isRead,
      String notificationType,
      String channel) {
    QueryWrapper<SysNotificationEntity> wrapper =
        new QueryWrapper<SysNotificationEntity>().eq("tenant_id", tenantId());
    if (receiverId != null) {
      wrapper.eq("receiver_id", receiverId);
    }
    if (isRead != null) {
      wrapper.eq("is_read", isRead);
    }
    String type = normalizeType(notificationType, true);
    if (type != null) {
      wrapper.eq("notification_type", type);
    }
    String ch = trimToNull(channel);
    if (ch != null) {
      wrapper.eq("channel", ch.toUpperCase(Locale.ROOT));
    }
    wrapper.orderByDesc("created_at").orderByDesc("id");
    Page<SysNotificationEntity> query =
        new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 100));
    Page<SysNotificationEntity> result = notificationMapper.selectPage(query, wrapper);
    return PageResult.of(
        result.getRecords().stream().map(NotificationView::from).toList(),
        result.getTotal(),
        result.getCurrent(),
        result.getSize());
  }

  public NotificationView adminMarkRead(long id) {
    SysNotificationEntity entity = notificationMapper.selectById(id);
    if (entity == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "通知不存在或无权访问");
    }
    if (!Integer.valueOf(1).equals(entity.getIsRead())) {
      entity.setIsRead(1);
      entity.setReadAt(LocalDateTime.now());
      notificationMapper.updateById(entity);
    }
    return NotificationView.from(entity);
  }

  // ------------------------------------------------------------------ send

  public SendNotificationResult send(SendNotificationRequest request) {
    long tenantId = tenantId();
    long senderId = userId();
    Long receiverId = request.receiverId();
    if (receiverId == null) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "接收人不能为空");
    }
    if (!userDirectoryService.existsActiveUser(receiverId)) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "接收人不存在或已停用");
    }
    String type = normalizeType(request.notificationType(), true);
    if (type == null) {
      type = "SYSTEM";
    }
    String title = trimToNull(request.title());
    String content = trimToNull(request.content());
    LinkedHashSet<String> channels = new LinkedHashSet<>();
    if (request.channels() != null) {
      for (String raw : request.channels()) {
        String channel = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        if (!CHANNELS.contains(channel)) {
          throw new BusinessException(ErrorCode.PARAM_ERROR, "不支持的通知通道：" + raw);
        }
        channels.add(channel);
      }
    }
    String templateCode = trimToNull(request.templateCode());
    if (templateCode != null) {
      SysNotificationTemplateEntity template = templateService.requireEnabledByCode(templateCode);
      String renderedTitle =
          templateService.render(template.getTitleTemplate(), request.templateParams());
      String renderedContent =
          templateService.render(template.getContentTemplate(), request.templateParams());
      if (title == null) {
        title = trimToNull(renderedTitle);
      }
      if (content == null) {
        content = trimToNull(renderedContent);
      }
      if (channels.isEmpty()) {
        channels.add(template.getChannel());
      }
    }
    if (channels.isEmpty()) {
      channels.add("SITE");
    }
    if (title == null) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "通知标题不能为空");
    }
    if (title.length() > 255) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "通知标题不能超过 255 个字符");
    }
    if (content == null) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "通知内容不能为空");
    }
    if (content.length() > 10000) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "通知内容不能超过 10000 个字符");
    }
    String linkUrl = normalizeLink(request.linkUrl());

    List<Long> notificationIds = new ArrayList<>();
    List<String> delivered = new ArrayList<>();
    List<String> skipped = new ArrayList<>();
    SysNotificationEntity createdSite = null;
    for (String channel : channels) {
      if (!preferenceService.isEnabled(tenantId, receiverId, type, channel)) {
        skipped.add(channel);
        continue;
      }
      if ("SITE".equals(channel)) {
        SysNotificationEntity entity = new SysNotificationEntity();
        entity.setTenantId(tenantId);
        entity.setReceiverId(receiverId);
        entity.setSenderId(senderId);
        entity.setNotificationType(type);
        entity.setChannel("SITE");
        entity.setTitle(title);
        entity.setContent(content);
        entity.setLinkUrl(linkUrl);
        entity.setIsRead(0);
        entity.setBizId(0L);
        notificationMapper.insert(entity);
        notificationIds.add(entity.getId());
        delivered.add("SITE");
        createdSite = entity;
      } else {
        Notifier notifier = notifiers.get(channel);
        if (notifier == null) {
          skipped.add(channel);
          continue;
        }
        notifier.send(new NotificationMessage(tenantId, receiverId, title, content, channel));
        delivered.add(channel);
      }
    }
    if (createdSite != null) {
      long unread = unreadCountFor(tenantId, receiverId);
      PushMessage.NotificationData data =
          new PushMessage.NotificationData(
              createdSite.getId(),
              createdSite.getTitle(),
              createdSite.getContent(),
              createdSite.getNotificationType(),
              createdSite.getLinkUrl(),
              createdSite.getCreatedAt() == null
                  ? null
                  : TIME_FORMAT.format(createdSite.getCreatedAt()));
      pushPublisher.publish(new PushMessage(tenantId, receiverId, "notification", data, unread));
    }
    return new SendNotificationResult(notificationIds, delivered, skipped);
  }

  private void pushUnread(long tenantId, long userId) {
    long unread = unreadCountFor(tenantId, userId);
    pushPublisher.publish(new PushMessage(tenantId, userId, "unread", null, unread));
  }

  private String normalizeType(String raw, boolean nullable) {
    String value = trimToNull(raw);
    if (value == null) {
      if (nullable) {
        return null;
      }
      throw new BusinessException(ErrorCode.PARAM_ERROR, "通知类型不能为空");
    }
    String type = value.toUpperCase(Locale.ROOT);
    if (!TYPES.contains(type)) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "不支持的通知类型：" + raw);
    }
    return type;
  }

  private String normalizeLink(String raw) {
    String link = trimToNull(raw);
    if (link == null) {
      return null;
    }
    if (link.length() > 512) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "跳转链接不能超过 512 个字符");
    }
    if (!link.startsWith("/")
        || link.startsWith("//")
        || link.contains("\\")
        || link.chars().anyMatch(c -> c < 32)) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "跳转链接必须是站内绝对路径");
    }
    return link;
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

  private long userId() {
    CurrentUser user = TenantContext.get();
    if (user == null) {
      throw new UnauthenticatedException();
    }
    return user.userId();
  }
}
