package com.enterprise.platform.message.dto;

import com.enterprise.platform.message.entity.SysJobEntity;
import com.enterprise.platform.message.entity.SysJobLogEntity;
import com.enterprise.platform.message.entity.SysNotificationEntity;
import com.enterprise.platform.message.entity.SysNotificationTemplateEntity;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** Request/response payloads of the message center and job scheduler. */
public final class MessageDtos {

  private MessageDtos() {}

  public record NotificationView(
      Long id,
      Long receiverId,
      Long senderId,
      String notificationType,
      String channel,
      String title,
      String content,
      Integer isRead,
      LocalDateTime readAt,
      String bizType,
      Long bizId,
      String linkUrl,
      LocalDateTime createdAt) {

    public static NotificationView from(SysNotificationEntity e) {
      return new NotificationView(
          e.getId(),
          e.getReceiverId(),
          e.getSenderId(),
          e.getNotificationType(),
          e.getChannel(),
          e.getTitle(),
          e.getContent(),
          e.getIsRead(),
          e.getReadAt(),
          e.getBizType(),
          e.getBizId(),
          e.getLinkUrl(),
          e.getCreatedAt());
    }
  }

  public record UnreadCountView(long count) {}

  public record ReadAllResult(int updated) {}

  public record SendNotificationRequest(
      @NotNull(message = "接收人不能为空") Long receiverId,
      String notificationType,
      String title,
      String content,
      List<String> channels,
      String templateCode,
      Map<String, Object> templateParams,
      String linkUrl) {}

  public record SendNotificationResult(
      List<Long> notificationIds, List<String> deliveredChannels, List<String> skippedChannels) {}

  public record PreferenceItem(
      @NotBlank String notificationType, @NotBlank String channel, @NotNull Boolean enabled) {}

  public record PreferenceView(String notificationType, String channel, boolean enabled) {}

  public record TemplateView(
      Long id,
      String templateCode,
      String templateName,
      String channel,
      String titleTemplate,
      String contentTemplate,
      Integer status,
      String remark,
      LocalDateTime createdAt,
      LocalDateTime updatedAt) {

    public static TemplateView from(SysNotificationTemplateEntity e) {
      return new TemplateView(
          e.getId(),
          e.getTemplateCode(),
          e.getTemplateName(),
          e.getChannel(),
          e.getTitleTemplate(),
          e.getContentTemplate(),
          e.getStatus(),
          e.getRemark(),
          e.getCreatedAt(),
          e.getUpdatedAt());
    }
  }

  public record TemplateSaveRequest(
      @NotBlank(message = "模板编码不能为空") @Size(max = 100, message = "模板编码不能超过 100 个字符") @Pattern(regexp = "^[A-Za-z0-9_-]{2,100}$", message = "模板编码只能包含字母、数字、下划线和中划线") String templateCode,
      @NotBlank(message = "模板名称不能为空") @Size(max = 128, message = "模板名称不能超过 128 个字符") String templateName,
      String channel,
      @NotBlank(message = "标题模板不能为空") @Size(max = 255, message = "标题模板不能超过 255 个字符") String titleTemplate,
      @NotBlank(message = "内容模板不能为空") @Size(max = 10000, message = "内容模板不能超过 10000 个字符") String contentTemplate,
      Integer status,
      @Size(max = 500, message = "备注不能超过 500 个字符") String remark) {}

  public record JobView(
      Long id,
      String jobName,
      String jobGroup,
      String invokeTarget,
      String cronExpression,
      String misfirePolicy,
      Integer concurrentFlag,
      Integer status,
      LocalDateTime nextRunAt,
      LocalDateTime lastRunAt,
      Integer retryCount,
      Integer retryIntervalSeconds,
      String remark,
      LocalDateTime createdAt,
      LocalDateTime updatedAt) {

    public static JobView from(SysJobEntity e) {
      return new JobView(
          e.getId(),
          e.getJobName(),
          e.getJobGroup(),
          e.getInvokeTarget(),
          e.getCronExpression(),
          e.getMisfirePolicy(),
          e.getConcurrentFlag(),
          e.getStatus(),
          e.getNextRunAt(),
          e.getLastRunAt(),
          e.getRetryCount(),
          e.getRetryIntervalSeconds(),
          e.getRemark(),
          e.getCreatedAt(),
          e.getUpdatedAt());
    }
  }

  public record JobSaveRequest(
      @NotBlank(message = "任务名称不能为空") @Size(max = 128, message = "任务名称不能超过 128 个字符") String jobName,
      @Size(max = 64, message = "任务分组不能超过 64 个字符") String jobGroup,
      @NotBlank(message = "调用目标不能为空") @Size(max = 512, message = "调用目标不能超过 512 个字符") String invokeTarget,
      @NotBlank(message = "Cron 表达式不能为空") @Size(max = 128, message = "Cron 表达式不能超过 128 个字符") String cronExpression,
      String misfirePolicy,
      Integer concurrentFlag,
      Integer status,
      @Min(value = 0, message = "重试次数不能小于 0") @Max(value = 5, message = "重试次数不能超过 5") Integer retryCount,
      @Min(value = 0, message = "重试间隔不能小于 0") @Max(value = 3600, message = "重试间隔不能超过 3600 秒") Integer retryIntervalSeconds,
      @Size(max = 500, message = "备注不能超过 500 个字符") String remark) {}

  public record JobLogView(
      Long id,
      Long jobId,
      String jobName,
      String jobGroup,
      Integer attempt,
      Long retryOf,
      String triggerType,
      String invokeTarget,
      Integer success,
      String message,
      LocalDateTime startAt,
      LocalDateTime endAt,
      Long durationMs,
      LocalDateTime createdAt) {

    public static JobLogView from(SysJobLogEntity e) {
      return new JobLogView(
          e.getId(),
          e.getJobId(),
          e.getJobName(),
          e.getJobGroup(),
          e.getAttempt(),
          e.getRetryOf(),
          e.getTriggerType(),
          e.getInvokeTarget(),
          e.getSuccess(),
          e.getMessage(),
          e.getStartAt(),
          e.getEndAt(),
          e.getDurationMs(),
          e.getCreatedAt());
    }
  }
}
