package com.enterprise.platform.billing.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.enterprise.platform.billing.config.BillingProperties;
import com.enterprise.platform.billing.dto.BillingDtos.BillGenerateRequest;
import com.enterprise.platform.billing.dto.BillingDtos.BillItemView;
import com.enterprise.platform.billing.dto.BillingDtos.BillView;
import com.enterprise.platform.billing.dto.BillingDtos.SignedUrlView;
import com.enterprise.platform.billing.entity.BillingBillEntity;
import com.enterprise.platform.billing.entity.BillingBillItemEntity;
import com.enterprise.platform.billing.entity.BillingSubscriptionEntity;
import com.enterprise.platform.billing.entity.BillingSubscriptionQuotaEntity;
import com.enterprise.platform.billing.entity.BillingUsageEntity;
import com.enterprise.platform.billing.mapper.BillingBillItemMapper;
import com.enterprise.platform.billing.mapper.BillingBillMapper;
import com.enterprise.platform.billing.mapper.BillingSubscriptionMapper;
import com.enterprise.platform.billing.support.BillingMoney;
import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.tenant.CurrentUser;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.file.config.FileProperties;
import com.enterprise.platform.file.service.FileUrlSigner;
import com.enterprise.platform.file.storage.FileStorage;
import com.enterprise.platform.message.dto.MessageDtos.SendNotificationRequest;
import com.enterprise.platform.message.service.NotificationService;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Bill generation: fixed plan fee + per-metric overage (used - included) * unit price, summed with
 * BigDecimal HALF_UP at 4 decimals. A bill is unique per (tenant, subscription, period), so the
 * periodic job and manual retries are idempotent.
 */
@Service
public class BillingBillService {

  private static final Logger log = LoggerFactory.getLogger(BillingBillService.class);
  private static final DateTimeFormatter NO_TIME = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

  private final BillingBillMapper billMapper;
  private final BillingBillItemMapper itemMapper;
  private final BillingSubscriptionMapper subscriptionMapper;
  private final BillingSubscriptionService subscriptionService;
  private final BillingUsageService usageService;
  private final BillingEventService eventService;
  private final NotificationService notificationService;
  private final FileStorage fileStorage;
  private final FileUrlSigner signer;
  private final BillingProperties properties;
  private final FileProperties fileProperties;

  public BillingBillService(
      BillingBillMapper billMapper,
      BillingBillItemMapper itemMapper,
      BillingSubscriptionMapper subscriptionMapper,
      BillingSubscriptionService subscriptionService,
      BillingUsageService usageService,
      BillingEventService eventService,
      NotificationService notificationService,
      FileStorage fileStorage,
      FileUrlSigner signer,
      BillingProperties properties,
      FileProperties fileProperties) {
    this.billMapper = billMapper;
    this.itemMapper = itemMapper;
    this.subscriptionMapper = subscriptionMapper;
    this.subscriptionService = subscriptionService;
    this.usageService = usageService;
    this.eventService = eventService;
    this.notificationService = notificationService;
    this.fileStorage = fileStorage;
    this.signer = signer;
    this.properties = properties;
    this.fileProperties = fileProperties;
  }

  private String effectiveBucket() {
    String configured = properties.getBillBucket();
    if (configured != null && !configured.isBlank()) {
      return configured;
    }
    return fileProperties.minio().bucket();
  }

  public PageResult<BillView> list(
      long page, long size, String status, Long subscriptionId, String keyword) {
    QueryWrapper<BillingBillEntity> wrapper =
        new QueryWrapper<BillingBillEntity>().eq("tenant_id", tenantId());
    if (status != null && !status.isBlank()) {
      wrapper.eq("status", status.trim().toUpperCase(Locale.ROOT));
    }
    if (subscriptionId != null) {
      wrapper.eq("subscription_id", subscriptionId);
    }
    if (keyword != null && !keyword.isBlank()) {
      String kw = keyword.trim();
      wrapper.and(w -> w.like("bill_no", kw).or().like("plan_name", kw));
    }
    wrapper.orderByDesc("id");
    Page<BillingBillEntity> query = new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 100));
    Page<BillingBillEntity> result = billMapper.selectPage(query, wrapper);
    return PageResult.of(
        result.getRecords().stream().map(this::view).toList(),
        result.getTotal(),
        result.getCurrent(),
        result.getSize());
  }

  public BillView get(long id) {
    return view(requireBill(id));
  }

  public BillingBillEntity requireBill(long id) {
    BillingBillEntity bill = billMapper.selectById(id);
    if (bill == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "账单不存在或无权访问");
    }
    return bill;
  }

  @Transactional
  public BillView generate(BillGenerateRequest request) {
    if (request == null || request.subscriptionId() == null) {
      int count = generateDue();
      List<BillingBillEntity> latest =
          billMapper.selectList(
              new QueryWrapper<BillingBillEntity>()
                  .eq("tenant_id", tenantId())
                  .orderByDesc("id")
                  .last("LIMIT 1"));
      if (latest.isEmpty()) {
        throw new BusinessException(ErrorCode.BUSINESS_ERROR, "没有可生成账单的已结束账期");
      }
      return view(latest.get(0));
    }
    BillingSubscriptionEntity subscription =
        subscriptionService.requireSubscription(request.subscriptionId());
    LocalDateTime periodStart = request.periodStart();
    if (periodStart == null) {
      periodStart = latestCompletedPeriodStart(subscription);
    }
    if (periodStart == null) {
      throw new BusinessException(
          ErrorCode.BUSINESS_ERROR, "该订阅尚无已结束的账期；请明确传入 periodStart 或等待周期结束");
    }
    LocalDateTime periodEnd = validatePeriod(subscription, periodStart);
    BillingBillEntity existing = findExisting(subscription.getId(), periodStart, periodEnd);
    if (existing != null) {
      return view(existing);
    }
    return view(generateFor(subscription, periodStart, periodEnd));
  }

  /**
   * Periodic job entry: for every subscription with billable history, generate the most recently
   * completed cycle if it has no bill yet. Returns number of bills created.
   */
  @Transactional
  public int generateDue() {
    LocalDateTime now = LocalDateTime.now();
    List<BillingSubscriptionEntity> subscriptions =
        subscriptionMapper.selectList(
            new QueryWrapper<BillingSubscriptionEntity>()
                .eq("tenant_id", tenantId())
                .in("status", "ACTIVE", "EXPIRED", "CANCELLED")
                .le("start_at", now));
    int created = 0;
    for (BillingSubscriptionEntity subscription : subscriptions) {
      LocalDateTime periodStart = latestCompletedPeriodStart(subscription);
      if (periodStart == null) {
        continue;
      }
      LocalDateTime periodEnd =
          periodStart.plusMonths(
              BillingSubscriptionService.cycleMonths(subscription.getBillingCycle()));
      if (findExisting(subscription.getId(), periodStart, periodEnd) != null) {
        continue;
      }
      generateFor(subscription, periodStart, periodEnd);
      created++;
    }
    return created;
  }

  private BillingBillEntity generateFor(
      BillingSubscriptionEntity subscription, LocalDateTime periodStart, LocalDateTime periodEnd) {
    BillingBillEntity existing = findExisting(subscription.getId(), periodStart, periodEnd);
    if (existing != null) {
      return existing;
    }
    LocalDateTime now = LocalDateTime.now();
    List<BillingSubscriptionQuotaEntity> quotas =
        subscriptionService.quotasOf(subscription.getId());
    Map<String, BigDecimal> usedByMetric = new LinkedHashMap<>();
    List<BillingUsageEntity> usages =
        usageService.usageInWindow(subscription.getId(), periodStart, periodEnd);
    for (BillingUsageEntity usage : usages) {
      usedByMetric.merge(
          usage.getMetricCode(),
          usage.getQuantity() == null ? BigDecimal.ZERO : usage.getQuantity(),
          BigDecimal::add);
    }
    List<BillingBillItemEntity> items = new ArrayList<>();
    BigDecimal subtotal = BigDecimal.ZERO.setScale(BillingMoney.SCALE);
    // 1. Base plan fee (fixed, snapshot price at subscription time).
    BillingBillItemEntity base = new BillingBillItemEntity();
    base.setItemType("BASE");
    base.setMetricCode("PLAN_FEE");
    base.setMetricName("套餐基础费");
    base.setQuantity(BillingMoney.amount(BigDecimal.ONE));
    base.setUnitPrice(BillingMoney.amount(subscription.getPrice()));
    base.setAmount(BillingMoney.multiply(base.getQuantity(), base.getUnitPrice()));
    base.setDescription(subscription.getPlanName() + " " + subscription.getBillingCycle() + " 基础费");
    base.setSortNo(0);
    items.add(base);
    subtotal = BillingMoney.add(subtotal, base.getAmount());
    // 2. Overage lines: only for OVERAGE policy; REJECT policy never accepts over-quota usage.
    int index = 1;
    for (BillingSubscriptionQuotaEntity quota : quotas) {
      BigDecimal used = usedByMetric.getOrDefault(quota.getMetricCode(), BigDecimal.ZERO);
      BigDecimal included =
          quota.getIncludedQuota() == null ? BigDecimal.ZERO : quota.getIncludedQuota();
      BigDecimal overage =
          used.compareTo(included) > 0 ? BillingMoney.subtract(used, included) : BigDecimal.ZERO;
      if (overage.signum() <= 0) {
        continue;
      }
      String policy = quota.getOveragePolicy() == null ? "REJECT" : quota.getOveragePolicy();
      if (!"OVERAGE".equals(policy)) {
        continue;
      }
      BillingBillItemEntity item = new BillingBillItemEntity();
      item.setItemType("OVERAGE");
      item.setMetricCode(quota.getMetricCode());
      item.setMetricName(quota.getMetricName());
      item.setQuantity(overage);
      item.setUnitPrice(BillingMoney.amount(quota.getOverageUnitPrice()));
      item.setAmount(BillingMoney.multiply(overage, quota.getOverageUnitPrice()));
      item.setDescription(
          quota.getMetricName()
              + " 超额 "
              + overage.stripTrailingZeros().toPlainString()
              + "（已用 "
              + used.stripTrailingZeros().toPlainString()
              + "，配额 "
              + included.stripTrailingZeros().toPlainString()
              + "）× 单价 "
              + quota.getOverageUnitPrice().stripTrailingZeros().toPlainString());
      item.setSortNo(index++);
      items.add(item);
      subtotal = BillingMoney.add(subtotal, item.getAmount());
    }
    BillingBillEntity bill = new BillingBillEntity();
    bill.setTenantId(tenantId());
    bill.setBillNo(
        "BILL"
            + NO_TIME.format(now)
            + UUID.randomUUID().toString().substring(0, 4).toUpperCase(Locale.ROOT));
    bill.setSubscriptionId(subscription.getId());
    bill.setPlanId(subscription.getPlanId());
    bill.setPlanName(subscription.getPlanName());
    bill.setPeriodStart(periodStart);
    bill.setPeriodEnd(periodEnd);
    bill.setCurrency(subscription.getCurrency());
    bill.setSubtotal(subtotal);
    bill.setTotalAmount(subtotal);
    bill.setPaidAmount(BigDecimal.ZERO.setScale(BillingMoney.SCALE));
    bill.setStatus("ISSUED");
    bill.setGeneratedAt(now);
    bill.setDueAt(now.plusDays(Math.max(1, properties.getBillDueDays())));
    bill.setRemark("账期 " + periodStart + " ~ " + periodEnd);
    bill.setVersion(0);
    billMapper.insert(bill);
    for (BillingBillItemEntity item : items) {
      item.setTenantId(tenantId());
      item.setBillId(bill.getId());
      item.setVersion(0);
      itemMapper.insert(item);
    }
    writeBillArtifact(bill, items);
    Map<String, Object> detail = new LinkedHashMap<>();
    detail.put("billNo", bill.getBillNo());
    detail.put("subscriptionId", subscription.getId());
    detail.put("periodStart", periodStart.toString());
    detail.put("periodEnd", periodEnd.toString());
    detail.put("itemCount", items.size());
    detail.put("totalAmount", subtotal.toPlainString());
    detail.put("currency", bill.getCurrency());
    eventService.record(
        "BILL_GENERATED",
        "BILL",
        bill.getId(),
        "BILL_GENERATED:" + bill.getBillNo(),
        bill.getTotalAmount(),
        bill.getCurrency(),
        detail);
    notifyUser(
        subscription.getCreatedBy(),
        "计费账单已生成",
        "账单 "
            + bill.getBillNo()
            + " 已生成，应收 "
            + bill.getCurrency()
            + " "
            + bill.getTotalAmount().toPlainString()
            + "，到期日 "
            + bill.getDueAt()
            + "。",
        "/billing/bill");
    return bill;
  }

  /** Signed, short-lived FileStorage URL for the bill artifact (variant=bill). */
  public SignedUrlView downloadUrl(long id) {
    BillingBillEntity bill = requireBill(id);
    String key = billKey(bill);
    try {
      if (!fileStorage.objectExists(effectiveBucket(), key)) {
        writeBillArtifact(bill, itemsOf(bill.getId()));
      }
    } catch (RuntimeException ex) {
      log.warn("Bill artifact storage unavailable: {}", ex.getMessage());
    }
    long ttl = Math.max(1, properties.getBillUrlSeconds());
    FileUrlSigner.SignedUrl signed =
        signer.sign(tenantId(), bill.getId(), "bill", null, null, Duration.ofSeconds(ttl));
    String query = signed.url().substring(signed.url().indexOf('?') + 1);
    return new SignedUrlView(
        "/api/billing/public/bill-download?" + query, signed.expiresEpochSeconds(), ttl, "bill");
  }

  public byte[] readBillArtifact(long tenantId, long billId) {
    BillingBillEntity bill = requireBillForTenant(tenantId, billId);
    String key = billKey(bill);
    try {
      if (!fileStorage.objectExists(effectiveBucket(), key)) {
        writeBillArtifact(bill, itemsOf(billId));
      }
      try (InputStream in = fileStorage.getObject(effectiveBucket(), key)) {
        return in.readAllBytes();
      }
    } catch (java.io.IOException ex) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "账单文件读取失败");
    }
  }

  private BillingBillEntity requireBillForTenant(long tenantId, long billId) {
    CurrentUser previous = TenantContext.get();
    TenantContext.set(new CurrentUser(0L, tenantId, "signed-download"));
    try {
      return requireBill(billId);
    } finally {
      TenantContext.set(previous);
    }
  }

  private void writeBillArtifact(BillingBillEntity bill, List<BillingBillItemEntity> items) {
    try {
      StringBuilder sb = new StringBuilder();
      sb.append("BILL ").append(bill.getBillNo()).append('\n');
      sb.append("Plan: ").append(bill.getPlanName()).append('\n');
      sb.append("Period: ")
          .append(bill.getPeriodStart())
          .append(" ~ ")
          .append(bill.getPeriodEnd())
          .append('\n');
      sb.append("SubscriptionId: ").append(bill.getSubscriptionId()).append('\n');
      sb.append("Currency: ").append(bill.getCurrency()).append('\n');
      sb.append("Status: ").append(bill.getStatus()).append('\n');
      sb.append("GeneratedAt: ").append(bill.getGeneratedAt()).append('\n');
      sb.append("DueAt: ").append(bill.getDueAt()).append("\n\n");
      for (BillingBillItemEntity item : items) {
        sb.append(
            String.format(
                Locale.ROOT,
                "%-12s %-24s qty=%s price=%s amount=%s%n",
                item.getItemType(),
                item.getMetricCode(),
                item.getQuantity().toPlainString(),
                item.getUnitPrice().toPlainString(),
                item.getAmount().toPlainString()));
      }
      sb.append('\n').append("SUBTOTAL=").append(bill.getSubtotal().toPlainString());
      sb.append(" TOTAL=").append(bill.getTotalAmount().toPlainString());
      sb.append(" PAID=").append(bill.getPaidAmount().toPlainString()).append('\n');
      fileStorage.putObject(
          effectiveBucket(),
          billKey(bill),
          sb.toString().getBytes(StandardCharsets.UTF_8),
          "text/plain; charset=utf-8");
    } catch (RuntimeException ex) {
      log.warn("Could not store bill artifact {}: {}", bill.getBillNo(), ex.getMessage());
    }
  }

  private String billKey(BillingBillEntity bill) {
    return "bill/" + bill.getTenantId() + "/" + bill.getId() + ".txt";
  }

  public List<BillingBillItemEntity> itemsOf(long billId) {
    return itemMapper.selectList(
        new QueryWrapper<BillingBillItemEntity>()
            .eq("tenant_id", tenantId())
            .eq("bill_id", billId)
            .orderByAsc("sort_no")
            .orderByAsc("id"));
  }

  public BillView view(BillingBillEntity entity) {
    List<BillItemView> items = new ArrayList<>();
    if (entity.getId() != null && entity.getTenantId() != null) {
      CurrentUser previous = TenantContext.get();
      String previousTenant = previous == null ? null : String.valueOf(previous.tenantId());
      if (previousTenant == null || !previousTenant.equals(String.valueOf(entity.getTenantId()))) {
        TenantContext.set(new CurrentUser(0L, entity.getTenantId(), "bill-view"));
      }
      try {
        items =
            itemsOf(entity.getId()).stream()
                .map(
                    i ->
                        new BillItemView(
                            i.getId(),
                            i.getItemType(),
                            i.getMetricCode(),
                            i.getMetricName(),
                            i.getQuantity(),
                            i.getUnitPrice(),
                            i.getAmount(),
                            i.getDescription(),
                            i.getSortNo()))
                .toList();
      } finally {
        if (previousTenant == null
            || !previousTenant.equals(String.valueOf(entity.getTenantId()))) {
          TenantContext.set(previous);
        }
      }
    }
    BigDecimal outstanding =
        BillingMoney.subtract(
            entity.getTotalAmount() == null ? BigDecimal.ZERO : entity.getTotalAmount(),
            entity.getPaidAmount() == null ? BigDecimal.ZERO : entity.getPaidAmount());
    return new BillView(
        entity.getId(),
        entity.getBillNo(),
        entity.getSubscriptionId(),
        entity.getPlanId(),
        entity.getPlanName(),
        entity.getPeriodStart(),
        entity.getPeriodEnd(),
        entity.getCurrency(),
        entity.getSubtotal(),
        entity.getTotalAmount(),
        entity.getPaidAmount(),
        outstanding,
        entity.getStatus(),
        entity.getGeneratedAt(),
        entity.getDueAt(),
        entity.getPaidAt(),
        items,
        entity.getCreatedAt());
  }

  private BillingBillEntity findExisting(
      long subscriptionId, LocalDateTime start, LocalDateTime end) {
    return billMapper.selectOne(
        new QueryWrapper<BillingBillEntity>()
            .eq("tenant_id", tenantId())
            .eq("subscription_id", subscriptionId)
            .eq("period_start", start)
            .eq("period_end", end)
            .last("LIMIT 1"));
  }

  private LocalDateTime latestCompletedPeriodStart(BillingSubscriptionEntity subscription) {
    LocalDateTime now = LocalDateTime.now();
    int cycle = BillingSubscriptionService.cycleMonths(subscription.getBillingCycle());
    long months = ChronoUnit.MONTHS.between(subscription.getStartAt(), now);
    long currentIndex = Math.max(0, months / cycle);
    if (currentIndex < 1) {
      return null;
    }
    LocalDateTime candidate = subscription.getStartAt().plusMonths((currentIndex - 1) * cycle);
    return candidate.isBefore(subscription.getStartAt()) ? null : candidate;
  }

  private LocalDateTime validatePeriod(
      BillingSubscriptionEntity subscription, LocalDateTime periodStart) {
    int cycle = BillingSubscriptionService.cycleMonths(subscription.getBillingCycle());
    periodStart = periodStart.truncatedTo(ChronoUnit.MILLIS);
    if (periodStart.isBefore(subscription.getStartAt())) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "账期开始时间早于订阅生效时间");
    }
    long months = ChronoUnit.MONTHS.between(subscription.getStartAt(), periodStart);
    if (months % cycle != 0 || !subscription.getStartAt().plusMonths(months).equals(periodStart)) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "账期开始时间未对齐订阅计费周期");
    }
    LocalDateTime periodEnd = periodStart.plusMonths(cycle);
    if (periodStart.isAfter(LocalDateTime.now())) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "不能为尚未开始的账期生成账单");
    }
    return periodEnd;
  }

  private void notifyUser(long receiverId, String title, String content, String linkUrl) {
    if (receiverId <= 0) {
      return;
    }
    try {
      notificationService.send(
          new SendNotificationRequest(
              receiverId, "SYSTEM", title, content, List.of("SITE"), null, null, linkUrl));
    } catch (RuntimeException ex) {
      log.warn("Billing notification failed (non-fatal): {}", ex.getMessage());
    }
  }

  private long tenantId() {
    Long tenantId = TenantContext.getTenantId();
    if (tenantId == null) {
      throw new BusinessException(ErrorCode.UNAUTHORIZED, "缺少租户上下文");
    }
    return tenantId;
  }
}
