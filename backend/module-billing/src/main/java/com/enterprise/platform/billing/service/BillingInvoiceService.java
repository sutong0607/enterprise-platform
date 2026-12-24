package com.enterprise.platform.billing.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.enterprise.platform.billing.config.BillingProperties;
import com.enterprise.platform.billing.dto.BillingDtos.InvoiceApplyRequest;
import com.enterprise.platform.billing.dto.BillingDtos.InvoiceDecisionRequest;
import com.enterprise.platform.billing.dto.BillingDtos.InvoiceView;
import com.enterprise.platform.billing.dto.BillingDtos.SignedUrlView;
import com.enterprise.platform.billing.entity.BillingBillEntity;
import com.enterprise.platform.billing.entity.BillingInvoiceEntity;
import com.enterprise.platform.billing.mapper.BillingInvoiceMapper;
import com.enterprise.platform.billing.support.BillingMoney;
import com.enterprise.platform.billing.support.BillingPdfSupport;
import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.tenant.CurrentUser;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.file.config.FileProperties;
import com.enterprise.platform.file.service.FileUrlSigner;
import com.enterprise.platform.file.storage.FileStorage;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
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
 * Invoice flow: APPLIED -> ISSUED (simple generated PDF stored in FileStorage), or APPLIED ->
 * REJECTED/CANCELLED. ISSUED/REJECTED/CANCELLED are terminal; illegal transitions are rejected.
 */
@Service
public class BillingInvoiceService {

  private static final Logger log = LoggerFactory.getLogger(BillingInvoiceService.class);
  private static final DateTimeFormatter NO_TIME = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

  private final BillingInvoiceMapper invoiceMapper;
  private final BillingBillService billService;
  private final BillingEventService eventService;
  private final FileStorage fileStorage;
  private final FileUrlSigner signer;
  private final BillingProperties properties;
  private final FileProperties fileProperties;

  public BillingInvoiceService(
      BillingInvoiceMapper invoiceMapper,
      BillingBillService billService,
      BillingEventService eventService,
      FileStorage fileStorage,
      FileUrlSigner signer,
      BillingProperties properties,
      FileProperties fileProperties) {
    this.invoiceMapper = invoiceMapper;
    this.billService = billService;
    this.eventService = eventService;
    this.fileStorage = fileStorage;
    this.signer = signer;
    this.properties = properties;
    this.fileProperties = fileProperties;
  }

  public PageResult<InvoiceView> list(
      long page, long size, String status, Long billId, String keyword) {
    QueryWrapper<BillingInvoiceEntity> wrapper =
        new QueryWrapper<BillingInvoiceEntity>().eq("tenant_id", tenantId());
    if (status != null && !status.isBlank()) {
      wrapper.eq("status", status.trim().toUpperCase(Locale.ROOT));
    }
    if (billId != null) {
      wrapper.eq("bill_id", billId);
    }
    if (keyword != null && !keyword.isBlank()) {
      String kw = keyword.trim();
      wrapper.and(w -> w.like("invoice_no", kw).or().like("title", kw));
    }
    wrapper.orderByDesc("id");
    Page<BillingInvoiceEntity> query =
        new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 100));
    Page<BillingInvoiceEntity> result = invoiceMapper.selectPage(query, wrapper);
    return PageResult.of(
        result.getRecords().stream().map(this::view).toList(),
        result.getTotal(),
        result.getCurrent(),
        result.getSize());
  }

  public InvoiceView get(long id) {
    return view(requireInvoice(id));
  }

  public BillingInvoiceEntity requireInvoice(long id) {
    BillingInvoiceEntity invoice = invoiceMapper.selectById(id);
    if (invoice == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "发票不存在或无权访问");
    }
    return invoice;
  }

  @Transactional
  public InvoiceView apply(InvoiceApplyRequest request) {
    BillingBillEntity bill = billService.requireBill(request.billId());
    if ("VOID".equals(bill.getStatus())) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "已作废账单不能申请发票");
    }
    if (bill.getTotalAmount() == null || bill.getTotalAmount().signum() <= 0) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "账单金额为 0，无需申请发票");
    }
    Long active =
        invoiceMapper.selectCount(
            new QueryWrapper<BillingInvoiceEntity>()
                .eq("tenant_id", tenantId())
                .eq("bill_id", bill.getId())
                .in("status", "APPLIED", "ISSUED"));
    if (active != null && active > 0) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "该账单已有处理中或已开具的发票");
    }
    LocalDateTime now = LocalDateTime.now();
    BillingInvoiceEntity entity = new BillingInvoiceEntity();
    entity.setTenantId(tenantId());
    entity.setInvoiceNo(
        "INV"
            + NO_TIME.format(now)
            + UUID.randomUUID().toString().substring(0, 4).toUpperCase(Locale.ROOT));
    entity.setBillId(bill.getId());
    entity.setSubscriptionId(bill.getSubscriptionId());
    entity.setTitle(request.title().trim());
    entity.setTaxNo(request.taxNo());
    entity.setEmail(request.email());
    entity.setAmount(BillingMoney.amount(bill.getTotalAmount()));
    entity.setCurrency(bill.getCurrency());
    entity.setStatus("APPLIED");
    entity.setRemark(request.remark());
    entity.setAppliedAt(now);
    entity.setVersion(0);
    invoiceMapper.insert(entity);
    eventService.record(
        "INVOICE_APPLIED",
        "INVOICE",
        entity.getId(),
        "INVOICE_APPLIED:" + entity.getInvoiceNo(),
        entity.getAmount(),
        entity.getCurrency(),
        detail(
            "invoiceNo",
            entity.getInvoiceNo(),
            "billId",
            bill.getId(),
            "status",
            entity.getStatus()));
    return view(entity);
  }

  /** APPLIED -> ISSUED: generate a simple PDF artifact into FileStorage. */
  @Transactional
  public InvoiceView issue(long id) {
    BillingInvoiceEntity invoice = requireInvoice(id);
    if (!"APPLIED".equals(invoice.getStatus())) {
      throw new BusinessException(
          ErrorCode.BUSINESS_ERROR, "仅已申请状态的发票可开具，当前状态：" + invoice.getStatus());
    }
    LocalDateTime now = LocalDateTime.now();
    BillingBillEntity bill = billService.requireBill(invoice.getBillId());
    byte[] pdf = pdfOf(invoice, bill, now);
    String key = fileKey(invoice);
    try {
      fileStorage.putObject(effectiveBucket(), key, pdf, "application/pdf");
      invoice.setFileKey(key);
      invoice.setFileSize((long) pdf.length);
    } catch (RuntimeException ex) {
      log.warn("Invoice artifact storage failed; will retry on download: {}", ex.getMessage());
      invoice.setFileKey(null);
      invoice.setFileSize(null);
    }
    invoice.setStatus("ISSUED");
    invoice.setIssuedAt(now);
    int rows = invoiceMapper.updateById(invoice);
    if (rows == 0) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "发票状态已被并发修改，请刷新后重试");
    }
    eventService.record(
        "INVOICE_ISSUED",
        "INVOICE",
        invoice.getId(),
        "INVOICE_ISSUED:" + invoice.getInvoiceNo(),
        invoice.getAmount(),
        invoice.getCurrency(),
        detail(
            "invoiceNo",
            invoice.getInvoiceNo(),
            "billId",
            invoice.getBillId(),
            "status",
            invoice.getStatus()));
    return view(invoice);
  }

  /** APPLIED -> REJECTED. */
  @Transactional
  public InvoiceView reject(long id, InvoiceDecisionRequest request) {
    return close(id, "REJECTED", request);
  }

  /** APPLIED -> CANCELLED. */
  @Transactional
  public InvoiceView cancel(long id, InvoiceDecisionRequest request) {
    return close(id, "CANCELLED", request);
  }

  private InvoiceView close(long id, String target, InvoiceDecisionRequest request) {
    BillingInvoiceEntity invoice = requireInvoice(id);
    if (!"APPLIED".equals(invoice.getStatus())) {
      throw new BusinessException(
          ErrorCode.BUSINESS_ERROR,
          "仅已申请状态的发票可"
              + ("REJECTED".equals(target) ? "驳回" : "撤销")
              + "，当前状态："
              + invoice.getStatus());
    }
    invoice.setStatus(target);
    invoice.setClosedAt(LocalDateTime.now());
    if (request != null && request.remark() != null) {
      invoice.setRemark(request.remark());
    }
    int rows = invoiceMapper.updateById(invoice);
    if (rows == 0) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "发票状态已被并发修改，请刷新后重试");
    }
    eventService.record(
        "INVOICE_" + target,
        "INVOICE",
        invoice.getId(),
        "INVOICE_" + target + ":" + invoice.getInvoiceNo(),
        invoice.getAmount(),
        invoice.getCurrency(),
        detail(
            "invoiceNo", invoice.getInvoiceNo(), "billId", invoice.getBillId(), "status", target));
    return view(invoice);
  }

  /** Short-lived signed FileStorage URL for an ISSUED invoice (variant=invoice). */
  public SignedUrlView downloadUrl(long id) {
    BillingInvoiceEntity invoice = requireInvoice(id);
    if (!"ISSUED".equals(invoice.getStatus())) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "仅已开具的发票可下载");
    }
    String key = fileKey(invoice);
    try {
      if (!fileStorage.objectExists(effectiveBucket(), key)) {
        BillingBillEntity bill = billService.requireBill(invoice.getBillId());
        byte[] pdf =
            pdfOf(
                invoice,
                bill,
                invoice.getIssuedAt() == null ? LocalDateTime.now() : invoice.getIssuedAt());
        fileStorage.putObject(effectiveBucket(), key, pdf, "application/pdf");
        invoice.setFileKey(key);
        invoice.setFileSize((long) pdf.length);
        invoiceMapper.updateById(invoice);
      }
    } catch (RuntimeException ex) {
      log.warn("Invoice artifact not available: {}", ex.getMessage());
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "发票文件暂不可用，请稍后重试");
    }
    long ttl = Math.max(1, properties.getInvoiceUrlSeconds());
    FileUrlSigner.SignedUrl signed =
        signer.sign(tenantId(), invoice.getId(), "invoice", null, null, Duration.ofSeconds(ttl));
    String query = signed.url().substring(signed.url().indexOf('?') + 1);
    return new SignedUrlView(
        "/api/billing/public/invoice-download?" + query,
        signed.expiresEpochSeconds(),
        ttl,
        "invoice");
  }

  /** Opens the invoice artifact after the public controller verified the HMAC signature. */
  public byte[] readArtifact(long tenantId, long invoiceId) {
    CurrentUser previous = TenantContext.get();
    TenantContext.set(new CurrentUser(0L, tenantId, "signed-download"));
    try {
      BillingInvoiceEntity invoice = requireInvoice(invoiceId);
      if (!"ISSUED".equals(invoice.getStatus())) {
        throw new BusinessException(ErrorCode.NOT_FOUND, "发票不存在或未开具");
      }
      String key = fileKey(invoice);
      if (!fileStorage.objectExists(effectiveBucket(), key)) {
        BillingBillEntity bill = billService.requireBill(invoice.getBillId());
        byte[] pdf =
            pdfOf(
                invoice,
                bill,
                invoice.getIssuedAt() == null ? LocalDateTime.now() : invoice.getIssuedAt());
        fileStorage.putObject(effectiveBucket(), key, pdf, "application/pdf");
        invoice.setFileKey(key);
        invoice.setFileSize((long) pdf.length);
        invoiceMapper.updateById(invoice);
      }
      try (InputStream in = fileStorage.getObject(effectiveBucket(), key)) {
        return in.readAllBytes();
      } catch (IOException ex) {
        throw new BusinessException(ErrorCode.BUSINESS_ERROR, "发票文件读取失败");
      }
    } finally {
      TenantContext.set(previous);
    }
  }

  public InvoiceView view(BillingInvoiceEntity e) {
    return new InvoiceView(
        e.getId(),
        e.getInvoiceNo(),
        e.getBillId(),
        e.getSubscriptionId(),
        e.getTitle(),
        e.getTaxNo(),
        e.getEmail(),
        e.getAmount(),
        e.getCurrency(),
        e.getStatus(),
        e.getRemark(),
        e.getAppliedAt(),
        e.getIssuedAt(),
        e.getClosedAt(),
        e.getFileSize(),
        e.getCreatedAt());
  }

  private byte[] pdfOf(
      BillingInvoiceEntity invoice, BillingBillEntity bill, LocalDateTime issuedAt) {
    List<String> lines = new ArrayList<>();
    lines.add("ELECTRONIC INVOICE (MOCK)");
    lines.add("Invoice No: " + invoice.getInvoiceNo());
    lines.add("Bill No: " + bill.getBillNo());
    lines.add("Invoice Title: " + invoice.getTitle());
    lines.add("Tax No: " + (invoice.getTaxNo() == null ? "-" : invoice.getTaxNo()));
    lines.add("Amount: " + invoice.getCurrency() + " " + invoice.getAmount().toPlainString());
    lines.add("Bill Period: " + bill.getPeriodStart() + " ~ " + bill.getPeriodEnd());
    lines.add("Issued At: " + issuedAt);
    lines.add("Issuer: Enterprise Platform Billing (MOCK)");
    return BillingPdfSupport.pdf(lines);
  }

  private String fileKey(BillingInvoiceEntity invoice) {
    return "billing/invoice/" + invoice.getTenantId() + "/" + invoice.getId() + ".pdf";
  }

  private String effectiveBucket() {
    String configured = properties.getInvoiceBucket();
    if (configured != null && !configured.isBlank()) {
      return configured;
    }
    return fileProperties.minio().bucket();
  }

  private Map<String, Object> detail(Object... pairs) {
    Map<String, Object> map = new LinkedHashMap<>();
    for (int i = 0; i + 1 < pairs.length; i += 2) {
      map.put(String.valueOf(pairs[i]), pairs[i + 1]);
    }
    return map;
  }

  private long tenantId() {
    Long tenantId = TenantContext.getTenantId();
    if (tenantId == null) {
      throw new BusinessException(ErrorCode.UNAUTHORIZED, "缺少租户上下文");
    }
    return tenantId;
  }
}
