package com.enterprise.platform.admin.demo;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.enterprise.platform.billing.config.BillingProperties;
import com.enterprise.platform.billing.dto.BillingDtos;
import com.enterprise.platform.billing.service.BillingBillService;
import com.enterprise.platform.billing.service.BillingCallbackService;
import com.enterprise.platform.billing.service.BillingInvoiceService;
import com.enterprise.platform.billing.service.BillingPaymentService;
import com.enterprise.platform.billing.service.BillingPlanService;
import com.enterprise.platform.billing.service.BillingSubscriptionService;
import com.enterprise.platform.billing.service.BillingUsageService;
import com.enterprise.platform.billing.support.BillingCrypto;
import com.enterprise.platform.common.tenant.CurrentUser;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.form.dto.FormDtos;
import com.enterprise.platform.form.service.FormDefinitionService;
import com.enterprise.platform.iam.tenant.TenantAdminDtos;
import com.enterprise.platform.iam.tenant.TenantAdminService;
import com.enterprise.platform.iam.tenant.TenantLifecycleService;
import com.enterprise.platform.kb.dto.KbDtos;
import com.enterprise.platform.kb.service.KbDocService;
import com.enterprise.platform.kb.service.KbSpaceService;
import com.enterprise.platform.message.dto.MessageDtos;
import com.enterprise.platform.message.service.NotificationService;
import com.enterprise.platform.open.dto.OpenDtos;
import com.enterprise.platform.open.service.OpenAppService;
import com.enterprise.platform.open.service.OpenWebhookService;
import com.enterprise.platform.report.dto.ReportDtos;
import com.enterprise.platform.report.service.ReportDashboardService;
import com.enterprise.platform.report.service.ReportDatasetService;
import com.enterprise.platform.workflow.dto.WorkflowDtos;
import com.enterprise.platform.workflow.service.WorkflowDefinitionService;
import com.enterprise.platform.workflow.service.WorkflowEngineService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Stage 15-3 hand-crafted demo dataset for {@code enterprise_platform_demo}.
 *
 * <p>Reference data (tenants, departments, users, roles, menus, permissions, dictionaries, CRM
 * rows) is written directly with explicit tenant ids; transactional business artefacts (workflow
 * instances / tasks / timeline, form instances and their field index, report datasets and
 * dashboards, billing plans, subscriptions, usage, bills, payments, invoices, notifications,
 * knowledge-base docs and open-platform apps) always go through the real module services so state
 * machines, ledgers and caches stay consistent. Nothing here is part of Flyway.
 *
 * <p>Running it twice is a no-op: a tenant that already carries the complete fingerprint is
 * skipped. {@code rebuild=true} purges the two demo tenants through the Stage 14 {@link
 * TenantLifecycleService} archive flow and wipes the platform tenant's showcase business tables
 * before seeding again.
 */
@Component
public class DemoDataSeeder {

  private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

  /** Shared demo password for every seeded user (required by the Stage 15-3 brief). */
  public static final String DEMO_PASSWORD = "Demo@123456";

  private static final long PLATFORM_TENANT_ID = 1L;
  private static final long PLATFORM_ADMIN_ID = 1L;
  private static final int XINGHE_OFFSET = 1_000_000;
  private static final int YUNFAN_OFFSET = 2_000_000;

  private static final String[] INDUSTRIES = {
    "物流运输", "智能制造", "信息技术", "电子信息", "物流运输", "新能源",
    "医疗器械", "食品饮料", "纺织服装", "建筑材料", "信息技术", "教育服务",
    "物流运输", "医疗器械", "智能制造", "信息技术", "智能制造", "环保服务",
    "建筑装饰", "信息技术", "商贸流通", "包装印刷", "文化传媒", "汽车零部件",
    "现代农业", "智能制造", "文旅服务", "金融服务", "新材料", "信息技术"
  };

  private static final String[] XINGHE_CUSTOMERS = {
    "上海远航物流有限公司",
    "苏州恒泰精密制造有限公司",
    "杭州蓝湾信息科技有限公司",
    "南京启明电子有限公司",
    "宁波盛达供应链有限公司",
    "无锡新禾新能源有限公司",
    "常州华康医疗器械有限公司",
    "上海味源食品有限公司",
    "绍兴锦绣纺织有限公司",
    "合肥筑远建材有限公司",
    "杭州云途出行科技有限公司",
    "上海智联教育科技有限公司",
    "上海海川航运有限公司",
    "苏州明德医药有限公司",
    "宁波卓越模具有限公司",
    "杭州鼎信安防科技有限公司",
    "无锡宏远机械有限公司",
    "南京绿洲环保工程有限公司",
    "上海天工装饰工程有限公司",
    "杭州星辰数据有限公司",
    "宁波汇通国际贸易有限公司",
    "苏州麒麟包装有限公司",
    "上海博雅文化传媒有限公司",
    "常州恒信汽车零部件有限公司",
    "绍兴瑞丰农业科技有限公司",
    "合肥宏图电气有限公司",
    "杭州锦程旅行社有限公司",
    "上海安泰保险经纪有限公司",
    "苏州鑫源新材料有限公司",
    "无锡万里通信技术有限公司"
  };

  private static final String[] YUNFAN_CUSTOMERS = {
    "广州粤海物流有限公司",
    "佛山精工机械制造有限公司",
    "深圳前海数智科技有限公司",
    "东莞立信电子有限公司",
    "珠海港湾供应链有限公司",
    "中山绿能新能源有限公司",
    "惠州仁和医疗器械有限公司",
    "广州品悦食品有限公司",
    "佛山华纺针织有限公司",
    "江门恒基建材有限公司",
    "深圳慧行交通科技有限公司",
    "广州育才教育咨询有限公司",
    "珠海远洋航运有限公司",
    "东莞康泰药业有限公司",
    "佛山锐虎模具有限公司",
    "深圳守望安全技术有限公司",
    "中山永锋机械有限公司",
    "广州清源环保科技有限公司",
    "深圳嘉美装饰设计有限公司",
    "广州云图信息技术有限公司",
    "珠海通达贸易有限公司",
    "佛山彩艺包装有限公司",
    "深圳风尚文化传播有限公司",
    "东莞骏驰汽车配件有限公司",
    "江门丰泰农业发展有限公司",
    "中山华通电气有限公司",
    "广州山水旅行社有限公司",
    "深圳鼎安保险经纪有限公司",
    "珠海华新材料有限公司",
    "佛山迅捷通信设备有限公司"
  };

  /** Customer-owner plan: 30 customers. 22 in the sales subtree, 3 market, 2 finance, 1 each. */
  private static final String[] OWNER_BY_INDEX = {
    "wangwu",
    "wangwu",
    "wangwu",
    "wangwu",
    "wangwu",
    "wangwu",
    "wangwu",
    "wangwu",
    "zhaoliu",
    "zhaoliu",
    "zhaoliu",
    "zhaoliu",
    "zhaoliu",
    "linhao",
    "linhao",
    "linhao",
    "linhao",
    "linhao",
    "zhangsan",
    "zhangsan",
    "zhangsan",
    "zhangsan",
    "sunqi",
    "sunqi",
    "sunqi",
    "chenyi",
    "chenyi",
    "admin",
    "liuyang",
    "lisi"
  };

  private static final String[] CONTACT_NAMES = {
    "王建国", "李婷", "张伟", "陈静", "刘洋", "赵磊", "孙丽", "周强", "吴敏", "郑浩",
    "冯雪", "褚明", "卫东", "蒋欣", "沈丹", "韩磊", "杨帆", "朱琳", "秦川", "许晴"
  };

  private static final String[] CONTACT_TITLES = {"采购经理", "运营总监", "财务主管", "技术负责人", "项目经理", "行政主管"};

  private static final String[] FOLLOW_UP_TEMPLATES = {
    "电话回访%s，确认现有合作项目进展顺利，对方计划在下月启动新一轮采购评估。",
    "拜访%s，与采购负责人沟通年度框架协议细节，对方重点关注交付周期与售后响应。",
    "通过微信向%s发送最新产品方案与报价单，对方反馈需内部评审后给出明确意见。",
    "邮件跟进%s的合同条款修改意见，双方就付款节点和验收标准达成初步一致。",
    "上门演示系统上线流程，%s技术团队对数据迁移方案表示认可，约定下周进行测试。"
  };

  private static final String[] FOLLOW_RESULTS = {"客户反馈积极", "待对方确认", "需安排下次沟通", "已达成初步共识", "持续推进中"};

  private static final String[] OPPORTUNITY_STAGES = {
    "LEAD", "QUALIFIED", "PROPOSAL", "NEGOTIATION", "WON", "LOST"
  };

  private static final String[][] OPPORTUNITY_AMOUNTS = {
    {"12000", "18500", "26000"},
    {"62000", "88000", "135000"},
    {"260000", "380000", "520000"},
    {"680000", "950000", "1250000"},
    {"1350000", "1680000", "1980000"},
    {"45000", "180000", "720000"}
  };

  private static final String[] OPPORTUNITY_SOLUTIONS = {
    "智能仓储升级项目", "数字化工厂建设项目", "客户管理系统采购项目", "年度云服务续约项目", "数据中台建设项目", "物流调度平台项目"
  };

  private static final String[] OPPORTUNITY_DESCRIPTIONS = {
    "客户计划升级现有仓储管理体系，已完成初步需求调研，预计本季度确定方案。",
    "围绕生产计划与质量追溯开展数字化改造，客户希望分阶段上线并配套培训。",
    "客户拟统一销售线索与客户档案管理，正在比较多家供应商的实施方案与报价。",
    "年度服务合同即将到期，客户对续约价格较为敏感，需要通过价值汇报推进决策。",
    "客户希望打通销售、库存与财务数据，建设统一数据中台并输出经营分析报表。",
    "客户物流调度依赖人工排单，希望引入智能调度平台以提升准时交付率。"
  };

  private record DeptSpec(String key, String name, String parentKey, String leaderKey) {}

  private static final List<DeptSpec> DEPTS =
      List.of(
          new DeptSpec("zongjingli", "总经办", null, "admin"),
          new DeptSpec("yanfa", "研发部", "zongjingli", "lisi"),
          new DeptSpec("yanfa_1", "研发一组", "yanfa", "zhouba"),
          new DeptSpec("yanfa_2", "研发二组", "yanfa", "wujiu"),
          new DeptSpec("yanfa_3", "平台架构组", "yanfa", "maidong"),
          new DeptSpec("xiaoshou", "销售部", "zongjingli", "zhangsan"),
          new DeptSpec("xiaoshou_hd", "华东销售组", "xiaoshou", "wangwu"),
          new DeptSpec("xiaoshou_hb", "华北销售组", "xiaoshou", "zhaoliu"),
          new DeptSpec("xiaoshou_dk", "大客户组", "xiaoshou", "linhao"),
          new DeptSpec("shichang", "市场部", "zongjingli", "sunqi"),
          new DeptSpec("shichang_pp", "品牌推广组", "shichang", "hujing"),
          new DeptSpec("shichang_qd", "渠道运营组", "shichang", "xuming"),
          new DeptSpec("caiwu", "财务部", "zongjingli", "chenyi"),
          new DeptSpec("caiwu_kj", "会计组", "caiwu", "zhengshi"),
          new DeptSpec("caiwu_zj", "资金组", "caiwu", "guoyu"),
          new DeptSpec("renli", "人力资源部", "zongjingli", "liuyang"),
          new DeptSpec("renli_zp", "招聘组", "renli", "yangfan"),
          new DeptSpec("renli_xc", "薪酬绩效组", "renli", "huangqi"));

  private record UserSpec(String username, String nickname, String deptKey, String roleCode) {}

  private static final List<UserSpec> USERS =
      List.of(
          new UserSpec("zhangsan", "张三", "xiaoshou", "DEPT_MANAGER"),
          new UserSpec("lisi", "李四", "yanfa", "DEPT_MANAGER"),
          new UserSpec("sunqi", "孙七", "shichang", "DEPT_MANAGER"),
          new UserSpec("liuyang", "刘洋", "renli", "DEPT_MANAGER"),
          new UserSpec("wangwu", "王五", "xiaoshou_hd", "SALES_REP"),
          new UserSpec("zhaoliu", "赵六", "xiaoshou_hb", "SALES_REP"),
          new UserSpec("linhao", "林浩", "xiaoshou_dk", "SALES_REP"),
          new UserSpec("chenyi", "陈一", "caiwu", "FINANCE"),
          new UserSpec("zhengshi", "郑十", "caiwu_kj", "FINANCE"),
          new UserSpec("guoyu", "郭宇", "caiwu_zj", "FINANCE"),
          new UserSpec("zhouba", "周八", "yanfa_1", "EMPLOYEE"),
          new UserSpec("wujiu", "吴九", "yanfa_2", "EMPLOYEE"),
          new UserSpec("maidong", "麦冬", "yanfa_3", "EMPLOYEE"),
          new UserSpec("xuming", "徐明", "shichang_qd", "EMPLOYEE"),
          new UserSpec("hujing", "胡静", "shichang_pp", "EMPLOYEE"),
          new UserSpec("yangfan", "杨帆", "renli_zp", "EMPLOYEE"),
          new UserSpec("huangqi", "黄琪", "renli_xc", "EMPLOYEE"),
          new UserSpec("qinlan", "秦岚", "zongjingli", "EMPLOYEE"));

  private static final String[][] EXTRA_ROLES = {
    {"DEPT_MANAGER", "部门经理", "3", "2"},
    {"SALES_REP", "销售专员", "4", "3"},
    {"FINANCE", "财务", "2", "4"},
    {"EMPLOYEE", "普通员工", "4", "5"}
  };

  private record TenantSpec(
      String code,
      String name,
      String packageCode,
      String adminUsername,
      String adminNickname,
      String prefix,
      int menuOffset,
      String domain,
      String phoneArea,
      String addressPrefix,
      String contactName) {}

  private List<TenantSpec> tenantSpecs() {
    return List.of(
        new TenantSpec(
            "xinghe",
            "星河科技",
            "STANDARD",
            "xinghe_admin",
            "星河科技管理员",
            "XH",
            XINGHE_OFFSET,
            "xinghe-tech.cn",
            "021",
            "上海市浦东新区张江路",
            "周星河"),
        new TenantSpec(
            "yunfan",
            "云帆制造",
            "ENTERPRISE",
            "yunfan_admin",
            "云帆制造管理员",
            "YF",
            YUNFAN_OFFSET,
            "yunfan-mfg.cn",
            "020",
            "广州市天河区华夏路",
            "林云帆"));
  }

  private record SeedContext(
      long tenantId,
      String tenantCode,
      String tenantName,
      String prefix,
      boolean full,
      long adminId,
      String adminUsername,
      String domain,
      String phoneArea,
      String addressPrefix,
      Map<String, Long> userIds,
      Map<String, Long> userDeptIds,
      Map<String, Long> deptIds) {}

  private final JdbcTemplate jdbc;
  private final JsonMapper jsonMapper;
  private final PasswordEncoder passwordEncoder;
  private final TenantAdminService tenantAdminService;
  private final TenantLifecycleService tenantLifecycleService;
  private final WorkflowDefinitionService workflowDefinitionService;
  private final WorkflowEngineService workflowEngineService;
  private final FormDefinitionService formDefinitionService;
  private final ReportDatasetService reportDatasetService;
  private final ReportDashboardService reportDashboardService;
  private final BillingPlanService billingPlanService;
  private final BillingSubscriptionService billingSubscriptionService;
  private final BillingUsageService billingUsageService;
  private final BillingBillService billingBillService;
  private final BillingPaymentService billingPaymentService;
  private final BillingInvoiceService billingInvoiceService;
  private final BillingCallbackService billingCallbackService;
  private final BillingProperties billingProperties;
  private final NotificationService notificationService;
  private final KbSpaceService kbSpaceService;
  private final KbDocService kbDocService;
  private final OpenAppService openAppService;
  private final OpenWebhookService openWebhookService;

  public DemoDataSeeder(
      JdbcTemplate jdbc,
      JsonMapper jsonMapper,
      PasswordEncoder passwordEncoder,
      TenantAdminService tenantAdminService,
      TenantLifecycleService tenantLifecycleService,
      WorkflowDefinitionService workflowDefinitionService,
      WorkflowEngineService workflowEngineService,
      FormDefinitionService formDefinitionService,
      ReportDatasetService reportDatasetService,
      ReportDashboardService reportDashboardService,
      BillingPlanService billingPlanService,
      BillingSubscriptionService billingSubscriptionService,
      BillingUsageService billingUsageService,
      BillingBillService billingBillService,
      BillingPaymentService billingPaymentService,
      BillingInvoiceService billingInvoiceService,
      BillingCallbackService billingCallbackService,
      BillingProperties billingProperties,
      NotificationService notificationService,
      KbSpaceService kbSpaceService,
      KbDocService kbDocService,
      OpenAppService openAppService,
      OpenWebhookService openWebhookService) {
    this.jdbc = jdbc;
    this.jsonMapper = jsonMapper;
    this.passwordEncoder = passwordEncoder;
    this.tenantAdminService = tenantAdminService;
    this.tenantLifecycleService = tenantLifecycleService;
    this.workflowDefinitionService = workflowDefinitionService;
    this.workflowEngineService = workflowEngineService;
    this.formDefinitionService = formDefinitionService;
    this.reportDatasetService = reportDatasetService;
    this.reportDashboardService = reportDashboardService;
    this.billingPlanService = billingPlanService;
    this.billingSubscriptionService = billingSubscriptionService;
    this.billingUsageService = billingUsageService;
    this.billingBillService = billingBillService;
    this.billingPaymentService = billingPaymentService;
    this.billingInvoiceService = billingInvoiceService;
    this.billingCallbackService = billingCallbackService;
    this.billingProperties = billingProperties;
    this.notificationService = notificationService;
    this.kbSpaceService = kbSpaceService;
    this.kbDocService = kbDocService;
    this.openAppService = openAppService;
    this.openWebhookService = openWebhookService;
  }

  // ------------------------------------------------------------------ entry point

  public void seedAll(boolean rebuild) {
    try {
      seedPlatformShowcase(rebuild);
      for (TenantSpec spec : tenantSpecs()) {
        seedDemoTenant(spec, rebuild);
      }
    } finally {
      TenantContext.clear();
    }
  }

  private void seedPlatformShowcase(boolean rebuild) {
    if (!rebuild && platformShowcaseComplete()) {
      log.info("DEMO_SEED_SKIP scope=platform tenantId=1 alreadyComplete=true");
      return;
    }
    log.info("DEMO_SEED_PREPARE scope=platform tenantId=1 rebuild={}", rebuild);
    cleanupPlatformShowcase();
    SeedContext ctx =
        new SeedContext(
            1L,
            "default",
            "默认租户",
            "PT",
            false,
            PLATFORM_ADMIN_ID,
            "admin",
            "enterprise-platform.cn",
            "010",
            "北京市朝阳区望京街",
            Map.of("admin", PLATFORM_ADMIN_ID),
            Map.of("admin", 1L),
            Map.of());
    seedBusiness(ctx);
    log.info("DEMO_SEED_SCOPE scope=platform tenantId=1 seeded=true");
  }

  private void seedDemoTenant(TenantSpec spec, boolean rebuild) {
    List<Map<String, Object>> rows =
        jdbc.queryForList(
            "SELECT id FROM sys_tenant WHERE tenant_code = ? AND deleted = 0", spec.code());
    long existingId = rows.isEmpty() ? 0L : ((Number) rows.get(0).get("id")).longValue();
    if (existingId > 0) {
      if (!rebuild && demoTenantComplete(existingId)) {
        log.info(
            "DEMO_SEED_SKIP scope=tenant tenantCode={} tenantId={} alreadyComplete=true",
            spec.code(),
            existingId);
        return;
      }
      log.info(
          "DEMO_SEED_PURGE tenantCode={} tenantId={} rebuild={}", spec.code(), existingId, rebuild);
      tenantLifecycleService.purge(existingId, "演示数据重建");
    }

    // Creating a tenant goes through the real Stage 15-2 service: it bootstraps the first tenant
    // admin + TENANT_ADMIN role + dashboard permission/menu in one transaction.
    actAs(PLATFORM_TENANT_ID, PLATFORM_ADMIN_ID, "admin");
    TenantAdminDtos.TenantView view =
        tenantAdminService.create(
            new TenantAdminDtos.CreateRequest(
                spec.code(),
                spec.name(),
                spec.contactName(),
                spec.phoneArea() + "-58886000",
                "admin@" + spec.domain(),
                1,
                "2099-12-31 23:59:59",
                300,
                spec.packageCode(),
                "用于产品演示的示例租户数据",
                spec.adminUsername(),
                DEMO_PASSWORD,
                spec.adminNickname()));
    long tenantId = view.id();
    long adminId =
        jdbc.queryForObject(
            "SELECT id FROM sys_user WHERE tenant_id = ? AND username = ? AND deleted = 0",
            Long.class,
            tenantId,
            spec.adminUsername());
    SeedContext ctx = provisionDemoTenant(spec, tenantId, adminId);
    seedBusiness(ctx);
    log.info(
        "DEMO_SEED_SCOPE scope=tenant tenantCode={} tenantId={} adminUsername={} seeded=true",
        spec.code(),
        tenantId,
        spec.adminUsername());
  }

  private boolean platformShowcaseComplete() {
    return tenantCount("crm_customer", PLATFORM_TENANT_ID) >= 30
        && tenantCount("wf_instance", PLATFORM_TENANT_ID) >= 8
        && tenantCount("report_dataset", PLATFORM_TENANT_ID) >= 2
        && tenantCount("report_dashboard", PLATFORM_TENANT_ID) >= 1
        && tenantCount("billing_bill", PLATFORM_TENANT_ID) >= 2
        && tenantCount("billing_subscription", PLATFORM_TENANT_ID) >= 3
        && tenantCount("kb_doc", PLATFORM_TENANT_ID) >= 3
        && tenantCount("open_app", PLATFORM_TENANT_ID) >= 1
        && tenantCount("sys_notification", PLATFORM_TENANT_ID) >= 5;
  }

  private boolean demoTenantComplete(long tenantId) {
    return tenantCount("crm_customer", tenantId) >= 30
        && tenantCount("sys_user", tenantId) >= 19
        && tenantCount("sys_dept", tenantId) >= 17
        && tenantCount("sys_role", tenantId) >= 5
        && tenantCount("sys_permission", tenantId) >= 170
        && tenantCount("sys_menu", tenantId) >= 160
        && tenantCount("wf_instance", tenantId) >= 16
        && tenantCount("wf_def", tenantId) >= 3
        && tenantCount("wf_form_def", tenantId) >= 4
        && tenantCount("report_dataset", tenantId) >= 2
        && tenantCount("report_dashboard", tenantId) >= 1
        && tenantCount("billing_plan", tenantId) >= 3
        && tenantCount("billing_subscription", tenantId) >= 3
        && tenantCount("billing_bill", tenantId) >= 2
        && tenantCount("kb_doc", tenantId) >= 3
        && tenantCount("open_app", tenantId) >= 1
        && tenantCount("open_webhook", tenantId) >= 1
        && tenantCount("sys_notification", tenantId) >= 5;
  }

  /** Business tables that are empty in the migrated platform tenant and are safe to wipe. */
  private static final List<String> PLATFORM_SHOWCASE_TABLES =
      List.of(
          "billing_bill_item",
          "billing_bill",
          "billing_event",
          "billing_invoice",
          "billing_payment",
          "billing_payment_callback_log",
          "billing_plan",
          "billing_plan_quota",
          "billing_subscription",
          "billing_subscription_quota",
          "billing_usage",
          "crm_contact",
          "crm_customer",
          "crm_customer_transfer",
          "crm_follow_up",
          "crm_opportunity",
          "crm_opportunity_approval",
          "crm_opportunity_stage_log",
          "crm_import_error",
          "crm_async_job",
          "form_instance_field",
          "form_instance",
          "kb_doc",
          "kb_doc_version",
          "kb_space",
          "open_app",
          "open_webhook",
          "open_webhook_delivery",
          "open_oauth_code",
          "open_oauth_token",
          "report_access_rule",
          "report_dashboard",
          "report_dataset",
          "report_snapshot",
          "report_subscription",
          "report_widget",
          "search_document",
          "sys_file",
          "sys_file_upload",
          "wf_def",
          "wf_form_def",
          "wf_instance",
          "wf_node_exec",
          "wf_task",
          "wf_task_record",
          "sys_notification",
          "sys_notification_preference",
          "sys_audit_log",
          "sys_login_log",
          "sys_config");

  private void cleanupPlatformShowcase() {
    for (String table : PLATFORM_SHOWCASE_TABLES) {
      jdbc.update("DELETE FROM `" + table + "` WHERE tenant_id = ?", PLATFORM_TENANT_ID);
    }
  }

  // ------------------------------------------------------------------ tenant provisioning

  private SeedContext provisionDemoTenant(TenantSpec spec, long tenantId, long adminId) {
    LocalDateTime now = LocalDateTime.now().withNano(0);
    String passwordHash = passwordEncoder.encode(DEMO_PASSWORD);

    // Replace the bootstrap-only 工作台 catalog with a tenant-local copy of the platform catalog.
    // Every copied row gets a deterministic id (old id + tenant offset) so the hierarchy can be
    // copied without an id map, and no id can collide with IdWorker-generated snowflake ids.
    jdbc.update("DELETE FROM sys_role_menu WHERE tenant_id = ?", tenantId);
    jdbc.update("DELETE FROM sys_role_permission WHERE tenant_id = ?", tenantId);
    jdbc.update("DELETE FROM sys_menu WHERE tenant_id = ?", tenantId);
    jdbc.update("DELETE FROM sys_permission WHERE tenant_id = ?", tenantId);

    List<Map<String, Object>> sourcePermissions =
        jdbc.queryForList(
            "SELECT id, permission_code, permission_name, module, resource, action, description, "
                + "status FROM sys_permission WHERE tenant_id = 1 AND deleted = 0 ORDER BY id");
    Map<String, Long> permIdByCode = new LinkedHashMap<>();
    for (Map<String, Object> p : sourcePermissions) {
      long oldId = ((Number) p.get("id")).longValue();
      long newId = oldId + spec.menuOffset();
      String code = (String) p.get("permission_code");
      jdbc.update(
          "INSERT INTO sys_permission (id, tenant_id, permission_code, permission_name, module, "
              + "resource, action, description, status, created_by, created_at, updated_by, "
              + "updated_at, deleted, version) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, 0)",
          newId,
          tenantId,
          code,
          p.get("permission_name"),
          p.get("module"),
          p.get("resource"),
          p.get("action"),
          p.get("description"),
          p.get("status"),
          adminId,
          now,
          adminId,
          now);
      permIdByCode.put(code, newId);
    }

    List<Map<String, Object>> sourceMenus =
        jdbc.queryForList(
            "SELECT id, parent_id, menu_name, menu_type, route_path, component_path, redirect, "
                + "icon, permission_code, sort_no, visible, status FROM sys_menu "
                + "WHERE tenant_id = 1 AND deleted = 0 ORDER BY id");
    Map<Long, Long> parentByNewId = new HashMap<>();
    Map<String, List<Long>> menuIdsByPermission = new HashMap<>();
    for (Map<String, Object> m : sourceMenus) {
      long oldId = ((Number) m.get("id")).longValue();
      long newId = oldId + spec.menuOffset();
      long parentOld = ((Number) m.get("parent_id")).longValue();
      long parentNew = parentOld > 0 ? parentOld + spec.menuOffset() : 0L;
      String code = (String) m.get("permission_code");
      jdbc.update(
          "INSERT INTO sys_menu (id, tenant_id, parent_id, menu_name, menu_type, route_path, "
              + "component_path, redirect, icon, permission_code, sort_no, visible, status, "
              + "created_by, created_at, updated_by, updated_at, deleted, version) "
              + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, 0)",
          newId,
          tenantId,
          parentNew,
          m.get("menu_name"),
          m.get("menu_type"),
          m.get("route_path"),
          m.get("component_path"),
          m.get("redirect"),
          m.get("icon"),
          code,
          m.get("sort_no"),
          m.get("visible"),
          m.get("status"),
          adminId,
          now,
          adminId,
          now);
      parentByNewId.put(newId, parentNew);
      if (code != null && !code.isBlank()) {
        menuIdsByPermission.computeIfAbsent(code, k -> new ArrayList<>()).add(newId);
      }
    }

    Map<String, Long> roleIds = new LinkedHashMap<>();
    roleIds.put(
        "TENANT_ADMIN",
        jdbc.queryForObject(
            "SELECT id FROM sys_role WHERE tenant_id = ? AND role_code = 'TENANT_ADMIN' AND "
                + "deleted = 0",
            Long.class,
            tenantId));
    for (String[] role : EXTRA_ROLES) {
      long roleId = IdWorker.getId();
      jdbc.update(
          "INSERT INTO sys_role (id, tenant_id, role_code, role_name, data_scope, sort_no, status, "
              + "remark, created_by, created_at, updated_by, updated_at, deleted, version) "
              + "VALUES (?, ?, ?, ?, ?, ?, 1, ?, ?, ?, ?, ?, 0, 0)",
          roleId,
          tenantId,
          role[0],
          role[1],
          role[2],
          Integer.parseInt(role[3]),
          "演示角色：权限范围按岗位编排",
          adminId,
          now,
          adminId,
          now);
      roleIds.put(role[0], roleId);
    }
    jdbc.update(
        "UPDATE sys_role SET remark = ? WHERE tenant_id = ? AND role_code = 'TENANT_ADMIN'",
        "租户管理员：拥有本租户全部管理权限（平台租户管理除外）",
        tenantId);

    List<Long> superMenuOldIds =
        jdbc.queryForList(
            "SELECT menu_id FROM sys_role_menu WHERE tenant_id = 1 AND role_id = 1 AND "
                + "deleted = 0",
            Long.class);
    Set<String> allCodes = new LinkedHashSet<>(permIdByCode.keySet());
    for (Map.Entry<String, Long> role : roleIds.entrySet()) {
      String roleCode = role.getKey();
      long roleId = role.getValue();
      Set<String> allowed = allowedPermissionCodes(roleCode, allCodes);
      for (String code : allowed) {
        Long permissionId = permIdByCode.get(code);
        if (permissionId == null) {
          continue;
        }
        jdbc.update(
            "INSERT INTO sys_role_permission (id, tenant_id, role_id, permission_id, created_by, "
                + "created_at, updated_by, updated_at, deleted, version) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0, 0)",
            IdWorker.getId(),
            tenantId,
            roleId,
            permissionId,
            adminId,
            now,
            adminId,
            now);
      }

      Set<Long> menuIds = new LinkedHashSet<>();
      if ("TENANT_ADMIN".equals(roleCode)) {
        for (Long oldId : superMenuOldIds) {
          long newId = oldId + spec.menuOffset();
          if (parentByNewId.containsKey(newId)) {
            menuIds.add(newId);
          }
        }
      } else {
        for (String code : allowed) {
          List<Long> ids = menuIdsByPermission.get(code);
          if (ids != null) {
            menuIds.addAll(ids);
          }
        }
        for (Long id : new ArrayList<>(menuIds)) {
          Long parent = parentByNewId.get(id);
          while (parent != null && parent > 0 && menuIds.add(parent)) {
            parent = parentByNewId.get(parent);
          }
        }
      }
      for (Long menuId : menuIds) {
        jdbc.update(
            "INSERT INTO sys_role_menu (id, tenant_id, role_id, menu_id, created_by, created_at, "
                + "updated_by, updated_at, deleted, version) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0, 0)",
            IdWorker.getId(),
            tenantId,
            roleId,
            menuId,
            adminId,
            now,
            adminId,
            now);
      }
    }

    // ---- departments & users -------------------------------------------------------------
    Map<String, Long> userIds = new LinkedHashMap<>();
    userIds.put("admin", adminId);
    for (UserSpec user : USERS) {
      userIds.put(user.username(), IdWorker.getId());
    }
    Map<String, Long> deptIds = new LinkedHashMap<>();
    Map<String, String> deptPaths = new HashMap<>();
    int deptIndex = 0;
    for (DeptSpec dept : DEPTS) {
      long deptId = IdWorker.getId();
      long parentId = dept.parentKey() == null ? 0L : deptIds.get(dept.parentKey());
      String path =
          dept.parentKey() == null
              ? "/" + deptId + "/"
              : deptPaths.get(dept.parentKey()) + deptId + "/";
      long leaderId = userIds.getOrDefault(dept.leaderKey(), 0L);
      jdbc.update(
          "INSERT INTO sys_dept (id, tenant_id, parent_id, dept_name, sort_no, leader_id, phone, "
              + "email, status, path, created_by, created_at, updated_by, updated_at, deleted, "
              + "version) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 1, ?, ?, ?, ?, ?, 0, 0)",
          deptId,
          tenantId,
          parentId,
          dept.name(),
          (deptIndex + 1) * 10,
          leaderId,
          null,
          null,
          path,
          adminId,
          now,
          adminId,
          now);
      deptIds.put(dept.key(), deptId);
      deptPaths.put(dept.key(), path);
      deptIndex++;
    }

    long rootDeptId = deptIds.get("zongjingli");
    jdbc.update(
        "UPDATE sys_user SET dept_id = ?, nickname = ?, real_name = ?, mobile = ?, email = ?, "
            + "remark = ?, updated_by = ?, updated_at = ? WHERE tenant_id = ? AND id = ?",
        rootDeptId,
        spec.adminNickname(),
        spec.adminNickname(),
        "13900000001",
        "admin@" + spec.domain(),
        "演示租户管理员",
        adminId,
        now,
        tenantId,
        adminId);

    int userIndex = 0;
    for (UserSpec user : USERS) {
      long userId = userIds.get(user.username());
      String mobile = String.format("139%08d", 10000001 + userIndex);
      String email = user.username() + "@" + spec.domain();
      LocalDateTime createdAt = now.minusDays(45 - (userIndex % 20));
      jdbc.update(
          "INSERT INTO sys_user (id, tenant_id, username, password, nickname, real_name, dept_id, "
              + "mobile, email, gender, status, remark, created_by, created_at, updated_by, "
              + "updated_at, deleted, version) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1, ?, ?, ?, ?, ?, 0, 0)",
          userId,
          tenantId,
          user.username(),
          passwordHash,
          user.nickname(),
          user.nickname(),
          deptIds.get(user.deptKey()),
          mobile,
          email,
          userIndex % 2 == 0 ? 1 : 2,
          "演示账号",
          adminId,
          createdAt,
          adminId,
          createdAt);
      jdbc.update(
          "INSERT INTO sys_user_role (id, tenant_id, user_id, role_id, created_by, created_at, "
              + "updated_by, updated_at, deleted, version) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0, 0)",
          IdWorker.getId(),
          tenantId,
          userId,
          roleIds.get(user.roleCode()),
          adminId,
          now,
          adminId,
          now);
      userIndex++;
    }

    Map<String, Long> userDeptIds = new LinkedHashMap<>();
    userDeptIds.put("admin", rootDeptId);
    for (UserSpec user : USERS) {
      userDeptIds.put(user.username(), deptIds.get(user.deptKey()));
    }

    copyReferenceData(tenantId, adminId, now);

    return new SeedContext(
        tenantId,
        spec.code(),
        spec.name(),
        spec.prefix(),
        true,
        adminId,
        spec.adminUsername(),
        spec.domain(),
        spec.phoneArea(),
        spec.addressPrefix(),
        userIds,
        userDeptIds,
        deptIds);
  }

  private void copyReferenceData(long tenantId, long adminId, LocalDateTime now) {
    List<Map<String, Object>> dictTypes =
        jdbc.queryForList(
            "SELECT dict_name, dict_type, status, remark FROM sys_dict_type WHERE tenant_id = 1 "
                + "AND deleted = 0");
    for (Map<String, Object> d : dictTypes) {
      jdbc.update(
          "INSERT INTO sys_dict_type (id, tenant_id, dict_name, dict_type, status, remark, "
              + "created_by, created_at, updated_by, updated_at, deleted, version) "
              + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, 0)",
          IdWorker.getId(),
          tenantId,
          d.get("dict_name"),
          d.get("dict_type"),
          d.get("status"),
          d.get("remark"),
          adminId,
          now,
          adminId,
          now);
    }
    List<Map<String, Object>> dictData =
        jdbc.queryForList(
            "SELECT dict_type, dict_label, dict_value, css_class, list_class, is_default, "
                + "sort_no, status, remark FROM sys_dict_data WHERE tenant_id = 1 AND deleted = 0");
    for (Map<String, Object> d : dictData) {
      jdbc.update(
          "INSERT INTO sys_dict_data (id, tenant_id, dict_type, dict_label, dict_value, css_class, "
              + "list_class, is_default, sort_no, status, remark, created_by, created_at, "
              + "updated_by, updated_at, deleted, version) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, 0)",
          IdWorker.getId(),
          tenantId,
          d.get("dict_type"),
          d.get("dict_label"),
          d.get("dict_value"),
          d.get("css_class"),
          d.get("list_class"),
          d.get("is_default"),
          d.get("sort_no"),
          d.get("status"),
          d.get("remark"),
          adminId,
          now,
          adminId,
          now);
    }
    List<Map<String, Object>> templates =
        jdbc.queryForList(
            "SELECT template_code, template_name, channel, title_template, content_template, "
                + "status, remark FROM sys_notification_template WHERE tenant_id = 1 AND deleted = 0");
    for (Map<String, Object> t : templates) {
      jdbc.update(
          "INSERT INTO sys_notification_template (id, tenant_id, template_code, template_name, "
              + "channel, title_template, content_template, status, remark, created_by, "
              + "created_at, updated_by, updated_at, deleted, version) "
              + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, 0)",
          IdWorker.getId(),
          tenantId,
          t.get("template_code"),
          t.get("template_name"),
          t.get("channel"),
          t.get("title_template"),
          t.get("content_template"),
          t.get("status"),
          t.get("remark"),
          adminId,
          now,
          adminId,
          now);
    }
    List<Map<String, Object>> jobs =
        jdbc.queryForList(
            "SELECT job_name, job_group, invoke_target, cron_expression, misfire_policy, "
                + "retry_count, retry_interval_seconds, concurrent_flag, status, remark "
                + "FROM sys_job WHERE tenant_id = 1 AND deleted = 0");
    for (Map<String, Object> job : jobs) {
      jdbc.update(
          "INSERT INTO sys_job (id, tenant_id, job_name, job_group, invoke_target, "
              + "cron_expression, misfire_policy, retry_count, retry_interval_seconds, "
              + "concurrent_flag, status, next_run_at, last_run_at, remark, created_by, "
              + "created_at, updated_by, updated_at, deleted, version) "
              + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NULL, NULL, ?, ?, ?, ?, ?, 0, 0)",
          IdWorker.getId(),
          tenantId,
          job.get("job_name"),
          job.get("job_group"),
          job.get("invoke_target"),
          job.get("cron_expression"),
          job.get("misfire_policy"),
          job.get("retry_count"),
          job.get("retry_interval_seconds"),
          job.get("concurrent_flag"),
          job.get("status"),
          job.get("remark"),
          adminId,
          now,
          adminId,
          now);
    }
  }

  private static final String DASHBOARD_VIEW = "dashboard:overview:view";

  private static final Set<String> TENANT_ADMIN_EXCLUDED =
      Set.of(
          "system:tenant:list",
          "system:tenant:create",
          "system:tenant:update",
          "system:tenant:delete",
          "system:permission:create",
          "system:permission:update",
          "system:permission:delete");

  private static final Set<String> MANAGER_EXTRA =
      Set.of(
          "rpt:dataset:list",
          "rpt:dataset:execute",
          "rpt:dataset:rule",
          "rpt:dashboard:list",
          "rpt:dashboard:view",
          "rpt:dashboard:update",
          "rpt:dashboard:publish",
          "rpt:dashboard:share",
          "rpt:export:excel",
          "rpt:export:pdf",
          "rpt:subscription:list",
          "ops:notification:list",
          "ops:notification:read",
          "ops:notification:settings",
          "ops:file:list",
          "ops:file:download",
          "ops:template:list",
          "kb:space:list",
          "kb:doc:list",
          "kb:doc:read",
          "system:user:list",
          "system:dept:list",
          "system:role:list");

  private static final Set<String> SALES_CRM_EXCLUDED =
      Set.of("crm:customer:delete", "crm:customer:transfer", "crm:customer:import");

  private static final Set<String> SALES_EXTRA =
      Set.of(
          "workflow:definition:list",
          "workflow:instance:list",
          "workflow:instance:start",
          "workflow:task:list",
          "workflow:task:approve",
          "workflow:task:reject",
          "workflow:task:transfer",
          "workflow:task:withdraw",
          "workflow:task:editform",
          "form:definition:list",
          "form:instance:list",
          "form:instance:detail",
          "ops:notification:list",
          "ops:notification:read",
          "ops:notification:settings",
          "kb:space:list",
          "kb:doc:list",
          "kb:doc:read",
          "rpt:dashboard:list",
          "rpt:dashboard:view");

  private static final Set<String> FINANCE_EXTRA =
      Set.of(
          "workflow:definition:list",
          "workflow:instance:list",
          "workflow:task:list",
          "workflow:task:approve",
          "workflow:task:reject",
          "workflow:task:transfer",
          "workflow:task:editform",
          "form:definition:list",
          "form:instance:list",
          "form:instance:detail",
          "crm:customer:list",
          "crm:contact:list",
          "crm:opportunity:list",
          "crm:followup:list",
          "rpt:dataset:list",
          "rpt:dataset:execute",
          "rpt:dashboard:list",
          "rpt:dashboard:view",
          "rpt:export:excel",
          "rpt:export:pdf",
          "rpt:subscription:list",
          "ops:notification:list",
          "ops:notification:read",
          "ops:notification:settings",
          "ops:file:list",
          "ops:file:download",
          "kb:space:list",
          "kb:doc:list",
          "kb:doc:read",
          "system:user:list",
          "system:dept:list",
          "system:role:list");

  private static final Set<String> EMPLOYEE_EXTRA =
      Set.of(
          "workflow:definition:list",
          "workflow:instance:list",
          "workflow:instance:start",
          "workflow:task:list",
          "workflow:task:approve",
          "workflow:task:reject",
          "workflow:task:withdraw",
          "workflow:task:editform",
          "form:definition:list",
          "form:instance:list",
          "form:instance:detail",
          "ops:notification:list",
          "ops:notification:read",
          "ops:notification:settings",
          "kb:space:list",
          "kb:doc:list",
          "kb:doc:read",
          "rpt:dashboard:list",
          "rpt:dashboard:view");

  private Set<String> allowedPermissionCodes(String roleCode, Set<String> allCodes) {
    Set<String> out = new LinkedHashSet<>();
    for (String code : allCodes) {
      boolean allowed =
          switch (roleCode) {
            case "TENANT_ADMIN" -> !TENANT_ADMIN_EXCLUDED.contains(code);
            case "DEPT_MANAGER" ->
                DASHBOARD_VIEW.equals(code)
                    || code.startsWith("crm:")
                    || code.startsWith("workflow:")
                    || code.startsWith("form:")
                    || MANAGER_EXTRA.contains(code);
            case "SALES_REP" ->
                DASHBOARD_VIEW.equals(code)
                    || (code.startsWith("crm:") && !SALES_CRM_EXCLUDED.contains(code))
                    || SALES_EXTRA.contains(code);
            case "FINANCE" ->
                DASHBOARD_VIEW.equals(code)
                    || code.startsWith("billing:")
                    || FINANCE_EXTRA.contains(code);
            case "EMPLOYEE" -> DASHBOARD_VIEW.equals(code) || EMPLOYEE_EXTRA.contains(code);
            default -> false;
          };
      if (allowed) {
        out.add(code);
      }
    }
    return out;
  }

  private void seedConfigs(long tenantId, long adminId, String tenantName) {
    String[][] configs = {
      {"platform.site.name", tenantName + "数字化运营平台", "平台名称", "演示环境的平台显示名称"},
      {"platform.site.notice", "本环境为产品演示专用，数据均为人工编排的演示数据，请勿录入真实客户信息。", "演示环境公告", "登录页与工作台展示的演示公告"},
      {"platform.theme.default", "light", "默认主题", "演示环境默认主题"},
      {"platform.upload.maxSize", "20", "上传大小上限", "演示环境上传大小上限（MB）"}
    };
    LocalDateTime now = LocalDateTime.now().withNano(0);
    for (String[] c : configs) {
      jdbc.update(
          "INSERT INTO sys_config (id, tenant_id, config_key, config_value, config_name, "
              + "is_system, remark, created_by, created_at, updated_by, updated_at, deleted, version) "
              + "VALUES (?, ?, ?, ?, ?, 0, ?, ?, ?, ?, ?, 0, 0)",
          IdWorker.getId(),
          tenantId,
          c[0],
          c[1],
          c[2],
          c[3],
          adminId,
          now,
          adminId,
          now);
    }
  }

  private void actAs(long tenantId, long userId, String username) {
    TenantContext.set(new CurrentUser(userId, tenantId, username));
  }

  private long count(String sql, Object... args) {
    Long value = jdbc.queryForObject(sql, Long.class, args);
    return value == null ? 0L : value;
  }

  private long tenantCount(String table, long tenantId) {
    return count(
        "SELECT COUNT(*) FROM `" + table + "` WHERE tenant_id = ? AND deleted = 0", tenantId);
  }

  // ------------------------------------------------------------------ business seeding

  private void seedBusiness(SeedContext ctx) {
    seedConfigs(ctx.tenantId(), ctx.adminId(), ctx.tenantName());
    seedCrm(ctx);
    seedFormsAndWorkflows(ctx);
    seedReports(ctx);
    seedBilling(ctx);
    seedKnowledge(ctx);
    seedOpenPlatform(ctx);
    seedNotifications(ctx);
    seedAuditAndLogin(ctx);
    verifyBusiness(ctx);
    log.info(
        "DEMO_SEED_DATA tenantCode={} customers={} contacts={} opportunities={} followUps={} "
            + "wfInstances={} formDefs={} datasets={} dashboards={} plans={} subscriptions={} "
            + "bills={} invoices={} notifications={} kbDocs={} apps={} webhooks={}",
        ctx.tenantCode(),
        tenantCount("crm_customer", ctx.tenantId()),
        tenantCount("crm_contact", ctx.tenantId()),
        tenantCount("crm_opportunity", ctx.tenantId()),
        tenantCount("crm_follow_up", ctx.tenantId()),
        tenantCount("wf_instance", ctx.tenantId()),
        tenantCount("wf_form_def", ctx.tenantId()),
        tenantCount("report_dataset", ctx.tenantId()),
        tenantCount("report_dashboard", ctx.tenantId()),
        tenantCount("billing_plan", ctx.tenantId()),
        tenantCount("billing_subscription", ctx.tenantId()),
        tenantCount("billing_bill", ctx.tenantId()),
        tenantCount("billing_invoice", ctx.tenantId()),
        tenantCount("sys_notification", ctx.tenantId()),
        tenantCount("kb_doc", ctx.tenantId()),
        tenantCount("open_app", ctx.tenantId()),
        tenantCount("open_webhook", ctx.tenantId()));
  }

  private long userId(SeedContext ctx, String key) {
    Long id = ctx.userIds().get(key);
    if (id == null) {
      throw new IllegalStateException("DEMO_SEED_INVALID missing demo user: " + key);
    }
    return id;
  }

  private String shortName(String fullName) {
    String base =
        fullName.endsWith("有限公司")
            ? fullName.substring(0, fullName.length() - "有限公司".length())
            : fullName;
    return base.length() > 2 ? base.substring(2) : base;
  }

  private static final String[] FOLLOW_TYPES = {"PHONE", "WECHAT", "EMAIL", "VISIT", "OTHER"};

  private void seedCrm(SeedContext ctx) {
    LocalDateTime now = LocalDateTime.now().withNano(0);
    String[] names;
    if (!ctx.full()) {
      names = XINGHE_CUSTOMERS;
    } else if ("xinghe".equals(ctx.tenantCode())) {
      names = XINGHE_CUSTOMERS;
    } else {
      names = YUNFAN_CUSTOMERS;
    }
    String[] sources = {"WEB", "REFERRAL", "EXHIBITION", "PHONE", "OTHER"};
    String[] remarks = {
      "长期合作客户，年度采购计划稳定。", "重点培育客户，本季度加强方案沟通。", "通过行业展会建立联系，采购需求较为明确。", "老客户转介绍，合作意愿良好。"
    };
    String[] levels = {"A", "B", "C"};

    long[] customerIds = new long[names.length];
    for (int i = 0; i < names.length; i++) {
      String ownerKey = ctx.full() ? OWNER_BY_INDEX[i] : "admin";
      long ownerId = userId(ctx, ownerKey);
      long deptId = ctx.full() ? ctx.userDeptIds().get(ownerKey) : 1L;
      String name = names[i];
      String shortCompany = shortName(name);
      LocalDateTime createdAt = now.minusDays(120 - i * 3);
      int followCount = 2 + (i % 4);
      LocalDateTime lastContactAt = now.minusDays(30 - (followCount - 1) * 4 + (i % 4));

      long customerId = IdWorker.getId();
      customerIds[i] = customerId;
      jdbc.update(
          "INSERT INTO crm_customer (id, tenant_id, customer_no, customer_name, short_name, "
              + "customer_type, industry, customer_level, customer_source, phone, email, website, "
              + "address, owner_id, dept_id, status, last_contact_at, remark, created_by, "
              + "created_at, updated_by, updated_at, deleted, version) "
              + "VALUES (?, ?, ?, ?, ?, 1, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1, ?, ?, ?, ?, ?, ?, 0, 0)",
          customerId,
          ctx.tenantId(),
          ctx.prefix() + "-C-" + String.format("%04d", i + 1),
          name,
          shortCompany,
          INDUSTRIES[i],
          levels[i < 8 ? 0 : (i < 20 ? 1 : 2)],
          sources[i % sources.length],
          ctx.phoneArea() + "-5888" + String.format("%04d", 1000 + i),
          "contact" + String.format("%02d", i + 1) + "@" + ctx.domain(),
          "https://www." + ctx.domain(),
          ctx.addressPrefix() + (100 + i) + "号",
          ownerId,
          deptId,
          lastContactAt,
          remarks[i % remarks.length],
          ownerId,
          createdAt,
          ownerId,
          createdAt);

      int contactCount = 1 + (i % 3 == 0 ? 1 : 0);
      long[] contactIds = new long[contactCount];
      for (int c = 0; c < contactCount; c++) {
        long contactId = IdWorker.getId();
        contactIds[c] = contactId;
        jdbc.update(
            "INSERT INTO crm_contact (id, tenant_id, customer_id, contact_name, title, mobile, "
                + "email, gender, is_primary, remark, created_by, created_at, updated_by, "
                + "updated_at, deleted, version) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, 0)",
            contactId,
            ctx.tenantId(),
            customerId,
            CONTACT_NAMES[(i * 2 + c) % CONTACT_NAMES.length],
            CONTACT_TITLES[(i + c) % CONTACT_TITLES.length],
            String.format("138%08d", 10000000 + i * 10 + c),
            "contact" + (i + 1) + (c == 0 ? "" : "b") + "@" + ctx.domain(),
            (i + c) % 2 == 0 ? 1 : 2,
            c == 0 ? 1 : 0,
            c == 0 ? "客户方主要对接人" : "客户方备选联系人",
            ownerId,
            createdAt.plusDays(1),
            ownerId,
            createdAt.plusDays(1));
      }

      for (int j = 0; j < followCount; j++) {
        LocalDateTime followAt = now.minusDays(30 - j * 4 + (i % 4));
        String content =
            String.format(FOLLOW_UP_TEMPLATES[(i + j) % FOLLOW_UP_TEMPLATES.length], shortCompany);
        jdbc.update(
            "INSERT INTO crm_follow_up (id, tenant_id, customer_id, contact_id, opportunity_id, "
                + "follow_user_id, follow_type, content, next_follow_at, result, created_by, "
                + "created_at, updated_by, updated_at, deleted, version) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, 0)",
            IdWorker.getId(),
            ctx.tenantId(),
            customerId,
            contactIds[j % contactCount],
            0L,
            ownerId,
            FOLLOW_TYPES[j % FOLLOW_TYPES.length],
            content,
            j == followCount - 1 ? now.plusDays(2 + (i % 10)) : followAt.plusDays(5),
            FOLLOW_RESULTS[(i + j) % FOLLOW_RESULTS.length],
            ownerId,
            followAt,
            ownerId,
            followAt);
      }

      if (i < 18) {
        seedOpportunity(ctx, i, customerId, shortCompany, ownerId, deptId, now);
      }
    }
  }

  private void seedOpportunity(
      SeedContext ctx,
      int index,
      long customerId,
      String customerShortName,
      long ownerId,
      long deptId,
      LocalDateTime now) {
    int stageGroup = index / 3;
    int variant = index % 3;
    String stage = OPPORTUNITY_STAGES[stageGroup];
    BigDecimal amount = new BigDecimal(OPPORTUNITY_AMOUNTS[stageGroup][variant]);
    String status = "WON".equals(stage) ? "WON" : "LOST".equals(stage) ? "LOST" : "OPEN";
    int winRate =
        switch (stage) {
          case "LEAD" -> 10;
          case "QUALIFIED" -> 25;
          case "PROPOSAL" -> 45;
          case "NEGOTIATION" -> 70;
          case "WON" -> 100;
          default -> 0;
        };
    String[] stageLabels = {"线索", "需求确认", "方案报价", "商务谈判", "赢单", "输单"};
    LocalDateTime createdAt = now.minusDays(100 - index * 4);
    LocalDateTime expectedCloseAt = now.plusDays(3 + (index % 15) * 2);
    long opportunityId = IdWorker.getId();
    BigDecimal discountRate =
        "NEGOTIATION".equals(stage) ? new BigDecimal(variant == 0 ? "95.00" : "92.00") : null;
    String contractNo =
        "WON".equals(stage) ? ctx.prefix() + "-HT-2026-" + String.format("%03d", index + 1) : null;
    BigDecimal contractAmount = "WON".equals(stage) ? amount : null;

    jdbc.update(
        "INSERT INTO crm_opportunity (id, tenant_id, customer_id, opportunity_no, "
            + "opportunity_name, owner_id, dept_id, stage, amount, currency, win_rate, "
            + "expected_close_at, status, description, next_follow_at, discount_rate, "
            + "contract_no, contract_amount, approval_status, approval_instance_id, created_by, "
            + "created_at, updated_by, updated_at, deleted, version) "
            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'CNY', ?, ?, ?, ?, ?, ?, ?, ?, NULL, NULL, ?, ?, ?, ?, 0, 0)",
        opportunityId,
        ctx.tenantId(),
        customerId,
        ctx.prefix() + "-O-2026-" + String.format("%03d", index + 1),
        customerShortName + OPPORTUNITY_SOLUTIONS[stageGroup],
        ownerId,
        deptId,
        stage,
        amount,
        winRate,
        expectedCloseAt,
        status,
        OPPORTUNITY_DESCRIPTIONS[stageGroup],
        now.plusDays(1 + (index % 10)),
        discountRate,
        contractNo,
        contractAmount,
        ownerId,
        createdAt,
        ownerId,
        createdAt);

    for (int step = 0; step <= stageGroup; step++) {
      String fromStage = step == 0 ? null : OPPORTUNITY_STAGES[step - 1];
      String toStage = OPPORTUNITY_STAGES[step];
      String fromStatus = step == 0 ? null : "OPEN";
      String toStatus = step == stageGroup ? status : "OPEN";
      String remark = step == 0 ? "完成首次商机录入，进入线索跟进阶段。" : "商机推进至「" + stageLabels[step] + "」阶段。";
      LocalDateTime loggedAt = createdAt.plusDays(step * 4L + 1);
      jdbc.update(
          "INSERT INTO crm_opportunity_stage_log (id, tenant_id, opportunity_id, from_stage, "
              + "to_stage, from_status, to_status, remark, operator_id, created_by, created_at, "
              + "updated_by, updated_at, deleted, version) "
              + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, 0)",
          IdWorker.getId(),
          ctx.tenantId(),
          opportunityId,
          fromStage,
          toStage,
          fromStatus,
          toStatus,
          remark,
          ownerId,
          ownerId,
          loggedAt,
          ownerId,
          loggedAt);
    }
  }

  // ------------------------------------------------------------------ workflow + form seeding

  private Map<String, Object> formField(
      String key, String label, String type, boolean required, Object rules, Object props) {
    Map<String, Object> field = new LinkedHashMap<>();
    field.put("key", key);
    field.put("label", label);
    field.put("type", type);
    if (required) {
      field.put("required", true);
    }
    if (rules != null) {
      field.put("rules", rules);
    }
    if (props != null) {
      field.put("props", props);
    }
    return field;
  }

  private Map<String, Object> rule(String type, Object value) {
    Map<String, Object> rule = new LinkedHashMap<>();
    rule.put("type", type);
    rule.put("value", value);
    return rule;
  }

  private List<Map<String, Object>> options(String... labelValues) {
    List<Map<String, Object>> options = new ArrayList<>();
    for (int i = 0; i + 1 < labelValues.length; i += 2) {
      Map<String, Object> option = new LinkedHashMap<>();
      option.put("label", labelValues[i]);
      option.put("value", labelValues[i + 1]);
      options.add(option);
    }
    return options;
  }

  private Map<String, Object> group(String title, int columns, List<String> fields) {
    Map<String, Object> group = new LinkedHashMap<>();
    group.put("title", title);
    group.put("columns", columns);
    group.put("fields", fields);
    return group;
  }

  private Map<String, Object> layout(List<Map<String, Object>> groups) {
    Map<String, Object> layout = new LinkedHashMap<>();
    layout.put("columns", 2);
    layout.put("groups", groups);
    return layout;
  }

  private Map<String, Object> leaveSchema(boolean v2) {
    List<Map<String, Object>> fields = new ArrayList<>();
    fields.add(
        formField(
            "leaveType",
            "请假类型",
            "SELECT",
            true,
            null,
            Map.of(
                "options",
                options("年假", "ANNUAL", "事假", "PERSONAL", "病假", "SICK", "调休", "COMP_LEAVE"))));
    fields.add(
        formField("days", "请假天数", "NUMBER", true, List.of(rule("min", 1), rule("max", 30)), null));
    fields.add(formField("startDate", "开始日期", "DATE", true, null, null));
    fields.add(formField("endDate", "结束日期", "DATE", true, null, null));
    fields.add(
        formField("reason", "请假事由", "TEXTAREA", true, List.of(rule("maxLength", 500)), null));
    if (v2) {
      fields.add(
          formField(
              "handover", "工作交接说明", "TEXTAREA", false, List.of(rule("maxLength", 200)), null));
      fields.add(
          formField("urgentContact", "紧急联系人", "TEXT", false, List.of(rule("maxLength", 50)), null));
    }
    Map<String, Object> schema = new LinkedHashMap<>();
    schema.put("fields", fields);
    return schema;
  }

  private Map<String, Object> leaveLayout(boolean v2) {
    List<Map<String, Object>> groups = new ArrayList<>();
    groups.add(group("请假信息", 2, List.of("leaveType", "days", "startDate", "endDate")));
    List<String> second = new ArrayList<>();
    second.add("reason");
    if (v2) {
      second.add("handover");
      second.add("urgentContact");
    }
    groups.add(group("申请说明", 1, second));
    return layout(groups);
  }

  private Map<String, Object> contractSchema(boolean v2) {
    List<Map<String, Object>> fields = new ArrayList<>();
    fields.add(formField("contractNo", "合同编号", "TEXT", true, List.of(rule("maxLength", 64)), null));
    fields.add(
        formField("contractName", "合同名称", "TEXT", true, List.of(rule("maxLength", 128)), null));
    fields.add(
        formField("counterparty", "合同相对方", "TEXT", true, List.of(rule("maxLength", 128)), null));
    fields.add(
        formField(
            "amount",
            "合同金额（元）",
            "NUMBER",
            true,
            List.of(rule("min", 1), rule("max", 100000000)),
            null));
    fields.add(formField("signDate", "签订日期", "DATE", true, null, null));
    fields.add(
        formField(
            "termMonths",
            "履行期限（月）",
            "NUMBER",
            true,
            List.of(rule("min", 1), rule("max", 60)),
            null));
    fields.add(
        formField(
            "paymentTerms", "付款条款", "TEXTAREA", false, List.of(rule("maxLength", 500)), null));
    fields.add(
        formField("remark", "补充说明", "TEXTAREA", false, List.of(rule("maxLength", 500)), null));
    if (v2) {
      fields.add(
          formField(
              "contractType",
              "合同类型",
              "SELECT",
              false,
              null,
              Map.of("options", options("销售合同", "SALE", "采购合同", "PURCHASE", "服务合同", "SERVICE"))));
      fields.add(
          formField("filingNo", "归档编号", "TEXT", false, List.of(rule("maxLength", 50)), null));
    }
    Map<String, Object> schema = new LinkedHashMap<>();
    schema.put("fields", fields);
    return schema;
  }

  private Map<String, Object> contractLayout(boolean v2) {
    List<Map<String, Object>> groups = new ArrayList<>();
    groups.add(
        group(
            "合同基本信息",
            2,
            List.of(
                "contractNo", "contractName", "counterparty", "amount", "signDate", "termMonths")));
    List<String> other = new ArrayList<>(List.of("paymentTerms", "remark"));
    if (v2) {
      other.add("contractType");
      other.add("filingNo");
    }
    groups.add(group("其他信息", 1, other));
    return layout(groups);
  }

  private void publishForm(
      SeedContext ctx,
      String formKey,
      String formName,
      Map<String, Object> schema,
      Map<String, Object> layout,
      String remark) {
    actAs(ctx.tenantId(), ctx.adminId(), ctx.adminUsername());
    FormDtos.DefinitionView view =
        formDefinitionService.create(
            new FormDtos.DefinitionSaveRequest(formKey, formName, schema, layout, remark));
    formDefinitionService.publish(view.id());
  }

  private Map<String, Object> startNode(String key, String name) {
    Map<String, Object> node = new LinkedHashMap<>();
    node.put("key", key);
    node.put("name", name);
    node.put("type", "START");
    return node;
  }

  private Map<String, Object> endNode(String key, String name) {
    Map<String, Object> node = new LinkedHashMap<>();
    node.put("key", key);
    node.put("name", name);
    node.put("type", "END");
    return node;
  }

  private Map<String, Object> approvalNode(
      String key, String name, Map<String, Object> approverRule) {
    Map<String, Object> node = new LinkedHashMap<>();
    node.put("key", key);
    node.put("name", name);
    node.put("type", "APPROVAL");
    node.put("approvalMode", "ANY");
    node.put("approver", approverRule);
    return node;
  }

  private Map<String, Object> edge(String from, String to) {
    Map<String, Object> edge = new LinkedHashMap<>();
    edge.put("from", from);
    edge.put("to", to);
    return edge;
  }

  private Map<String, Object> userRule(long userId) {
    Map<String, Object> rule = new LinkedHashMap<>();
    rule.put("type", "USER");
    rule.put("userIds", List.of(String.valueOf(userId)));
    return rule;
  }

  private Map<String, Object> starterManagerRule() {
    return Map.of("type", "STARTER_MANAGER");
  }

  private void createDefinition(
      SeedContext ctx,
      String defKey,
      String defName,
      List<Map<String, Object>> nodes,
      List<Map<String, Object>> edges,
      String remark) {
    actAs(ctx.tenantId(), ctx.adminId(), ctx.adminUsername());
    Map<String, Object> definition = new LinkedHashMap<>();
    definition.put("nodes", nodes);
    definition.put("edges", edges);
    definition.put("settings", Map.of("rejectPolicy", "TO_STARTER"));
    WorkflowDtos.DefinitionView view =
        workflowDefinitionService.create(
            new WorkflowDtos.DefinitionSaveRequest(defKey, defName, definition, remark));
    workflowDefinitionService.publish(view.id());
  }

  private record PendingTask(long id, long assigneeId) {}

  private List<PendingTask> pendingTasks(long tenantId, long instanceId) {
    return jdbc.query(
        "SELECT id, assignee_id FROM wf_task WHERE tenant_id = ? AND instance_id = ? "
            + "AND status = 'PENDING' AND deleted = 0 ORDER BY id",
        (rs, rowNum) -> new PendingTask(rs.getLong("id"), rs.getLong("assignee_id")),
        tenantId,
        instanceId);
  }

  private String instanceStatus(long tenantId, long instanceId) {
    return jdbc.queryForObject(
        "SELECT status FROM wf_instance WHERE tenant_id = ? AND id = ?",
        String.class,
        tenantId,
        instanceId);
  }

  private long startWorkflow(
      SeedContext ctx,
      String starterKey,
      String defKey,
      String businessKey,
      String businessType,
      String title,
      String formKey,
      Map<String, Object> formData,
      Map<String, Object> variables) {
    actAs(ctx.tenantId(), userId(ctx, starterKey), "demo-workflow-user");
    WorkflowDtos.InstanceDetailView view =
        workflowEngineService.start(
            new WorkflowDtos.InstanceStartRequest(
                defKey, businessKey, businessType, title, formData, variables, formKey, null));
    return view.instance().id();
  }

  private void approveInstance(SeedContext ctx, long instanceId) {
    for (int guard = 0; guard < 12; guard++) {
      List<PendingTask> pending = pendingTasks(ctx.tenantId(), instanceId);
      if (pending.isEmpty()) {
        break;
      }
      PendingTask task = pending.get(0);
      actAs(ctx.tenantId(), task.assigneeId(), "demo-workflow-user");
      workflowEngineService.approve(task.id(), "同意，按流程办理。");
    }
    if (!"APPROVED".equals(instanceStatus(ctx.tenantId(), instanceId))) {
      throw new IllegalStateException(
          "DEMO_SEED_INVALID workflow instance not APPROVED: " + instanceId);
    }
  }

  /**
   * Approves any pending tasks until the current pending task is assigned to {@code stopAt}. The
   * stopped task stays PENDING, which is what a RUNNING instance needs for the demo todo list.
   */
  private void approveUntilPendingAt(SeedContext ctx, long instanceId, long stopAt) {
    for (int guard = 0; guard < 12; guard++) {
      List<PendingTask> pending = pendingTasks(ctx.tenantId(), instanceId);
      if (pending.isEmpty()) {
        throw new IllegalStateException(
            "DEMO_SEED_INVALID no pending task while stopping instance " + instanceId);
      }
      PendingTask task = pending.get(0);
      if (task.assigneeId() == stopAt) {
        if (!"RUNNING".equals(instanceStatus(ctx.tenantId(), instanceId))) {
          throw new IllegalStateException(
              "DEMO_SEED_INVALID stopped instance is not RUNNING: " + instanceId);
        }
        return;
      }
      actAs(ctx.tenantId(), task.assigneeId(), "demo-workflow-user");
      workflowEngineService.approve(task.id(), "同意，转下一环节审批。");
    }
    throw new IllegalStateException("DEMO_SEED_INVALID approval loop: " + instanceId);
  }

  private void rejectAt(SeedContext ctx, long instanceId, long rejecterId, String comment) {
    for (int guard = 0; guard < 12; guard++) {
      List<PendingTask> pending = pendingTasks(ctx.tenantId(), instanceId);
      if (pending.isEmpty()) {
        throw new IllegalStateException(
            "DEMO_SEED_INVALID no pending task while rejecting " + instanceId);
      }
      PendingTask task = pending.get(0);
      if (task.assigneeId() == rejecterId) {
        actAs(ctx.tenantId(), rejecterId, "demo-workflow-user");
        workflowEngineService.reject(task.id(), comment);
        if (!"REJECTED".equals(instanceStatus(ctx.tenantId(), instanceId))) {
          throw new IllegalStateException(
              "DEMO_SEED_INVALID workflow instance not REJECTED: " + instanceId);
        }
        return;
      }
      actAs(ctx.tenantId(), task.assigneeId(), "demo-workflow-user");
      workflowEngineService.approve(task.id(), "同意，转下一环节审批。");
    }
    throw new IllegalStateException("DEMO_SEED_INVALID rejection loop: " + instanceId);
  }

  private void approveOnceThenReject(
      SeedContext ctx, long instanceId, long rejecterId, String comment) {
    List<PendingTask> pending = pendingTasks(ctx.tenantId(), instanceId);
    if (pending.isEmpty()) {
      throw new IllegalStateException("DEMO_SEED_INVALID nothing to approve: " + instanceId);
    }
    PendingTask first = pending.get(0);
    actAs(ctx.tenantId(), first.assigneeId(), "demo-workflow-user");
    workflowEngineService.approve(first.id(), "同意，转下一环节审批。");
    rejectAt(ctx, instanceId, rejecterId, comment);
  }

  private Map<String, Object> leaveFormData(int index) {
    String[] leaveTypes = {"ANNUAL", "PERSONAL", "SICK", "COMP_LEAVE"};
    String[] reasons = {
      "计划休年假陪伴家人，期间已安排好工作交接。", "家中有事需要请假一天处理，望批准。", "身体不适需前往医院就诊并休息一天。", "此前加班已安排调休，申请调休一天。"
    };
    int days = 1 + (index % 5);
    LocalDate start = LocalDate.now().plusDays(2 + index);
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("leaveType", leaveTypes[index % 4]);
    data.put("days", days);
    data.put("startDate", start.toString());
    data.put("endDate", start.plusDays(days - 1L).toString());
    data.put("reason", reasons[index % 4]);
    data.put("handover", "已与同事交接在手客户与待办事项，紧急情况可电话联系。");
    data.put("urgentContact", "13800000000");
    return data;
  }

  private String[] customerNamesFor(SeedContext ctx) {
    if (!ctx.full()) {
      return XINGHE_CUSTOMERS;
    }
    return "xinghe".equals(ctx.tenantCode()) ? XINGHE_CUSTOMERS : YUNFAN_CUSTOMERS;
  }

  private Map<String, Object> contractFormData(SeedContext ctx, int index) {
    String[] names = customerNamesFor(ctx);
    String[] contractNames = {"年度仓储物流服务合同", "生产设备采购合同", "数字化系统建设服务合同", "年度软件订阅服务合同", "品牌营销推广服务合同"};
    String[] paymentTerms = {
      "合同签订后支付 30%，验收合格后支付 70%。",
      "货到验收合格后 30 日内支付全部货款。",
      "按项目里程碑分三期支付，比例 30%/40%/30%。",
      "按年度一次性支付。",
      "首付款 50%，项目结项后支付尾款 50%。"
    };
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("contractNo", ctx.prefix() + "-HT-2026-" + String.format("%03d", index));
    data.put("contractName", contractNames[index % contractNames.length]);
    data.put("counterparty", names[(index * 3 + 1) % names.length]);
    data.put("amount", 48000 + index * 37000);
    data.put("signDate", LocalDate.now().minusDays(index * 2L).toString());
    data.put("termMonths", 12);
    data.put("paymentTerms", paymentTerms[index % paymentTerms.length]);
    data.put("remark", "按公司合同评审流程提交审批。");
    data.put("contractType", index % 2 == 0 ? "SALE" : "SERVICE");
    data.put("filingNo", ctx.prefix() + "-DA-2026-" + String.format("%03d", index));
    return data;
  }

  private Map<String, Object> discountFormData(int index) {
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("discountRate", 88 + (index % 4) * 2);
    data.put("contractAmount", 120000 + index * 25000);
    data.put("reason", "客户为长期战略客户，申请年度框架合同的优惠折扣。");
    data.put("applicant", "客户经理");
    return data;
  }

  private long startLeave(
      SeedContext ctx, int index, String starterKey, String title, String businessKey) {
    return startWorkflow(
        ctx,
        starterKey,
        "leave_request",
        businessKey,
        "LEAVE",
        title,
        "leave_request",
        leaveFormData(index),
        Map.of());
  }

  private long startContract(
      SeedContext ctx, int index, String starterKey, String title, String businessKey) {
    return startWorkflow(
        ctx,
        starterKey,
        "contract_approval",
        businessKey,
        "CONTRACT",
        title,
        "contract_approval",
        contractFormData(ctx, index),
        Map.of());
  }

  private long startDiscount(
      SeedContext ctx, int index, String starterKey, String title, String businessKey) {
    Map<String, Object> data = discountFormData(index);
    return startWorkflow(
        ctx, starterKey, "discount_approval", businessKey, "DISCOUNT", title, null, data, data);
  }

  private void seedFormsAndWorkflows(SeedContext ctx) {
    actAs(ctx.tenantId(), ctx.adminId(), ctx.adminUsername());
    if (!ctx.full()) {
      seedPlatformWorkflows(ctx);
      return;
    }
    long chenyiId = userId(ctx, "chenyi");
    long adminId = ctx.adminId();

    // ---- definitions: 3 workflows -------------------------------------------------------
    createDefinition(
        ctx,
        "leave_request",
        "请假申请",
        List.of(
            startNode("start", "开始"),
            approvalNode("manager_review", "部门负责人审批", starterManagerRule()),
            endNode("end", "结束")),
        List.of(edge("start", "manager_review"), edge("manager_review", "end")),
        "员工请假审批：部门负责人审批");
    createDefinition(
        ctx,
        "contract_approval",
        "合同审批",
        List.of(
            startNode("start", "开始"),
            approvalNode("manager_review", "部门负责人审批", starterManagerRule()),
            approvalNode("finance_review", "财务负责人审核", userRule(chenyiId)),
            endNode("end", "结束")),
        List.of(
            edge("start", "manager_review"),
            edge("manager_review", "finance_review"),
            edge("finance_review", "end")),
        "合同审批：部门负责人 → 财务负责人");
    createDefinition(
        ctx,
        "discount_approval",
        "折扣审批",
        List.of(
            startNode("start", "开始"),
            approvalNode("manager_review", "销售负责人审批", starterManagerRule()),
            approvalNode("gm_review", "总经理审批", userRule(adminId)),
            endNode("end", "结束")),
        List.of(
            edge("start", "manager_review"),
            edge("manager_review", "gm_review"),
            edge("gm_review", "end")),
        "折扣审批：销售负责人 → 总经理");

    // ---- form versions: v1 active, instances, then v2 active --------------------------
    publishForm(ctx, "leave_request", "请假申请", leaveSchema(false), leaveLayout(false), "请假申请表单 v1");
    publishForm(
        ctx,
        "contract_approval",
        "合同审批",
        contractSchema(false),
        contractLayout(false),
        "合同审批表单 v1");

    long lv1 = startLeave(ctx, 1, "wangwu", "王五的请假申请（年假 2 天）", ctx.prefix() + "-LV-2026-001");
    approveInstance(ctx, lv1);
    long lv2 = startLeave(ctx, 2, "zhouba", "周八的请假申请（事假 1 天）", ctx.prefix() + "-LV-2026-002");
    rejectAt(ctx, lv2, userId(ctx, "lisi"), "研发项目正处于交付关键期，请调整请假时间后重新提交。");
    long lv3 = startLeave(ctx, 3, "hujing", "胡静的请假申请（病假 1 天）", ctx.prefix() + "-LV-2026-003");
    approveInstance(ctx, lv3);

    long ct1 = startContract(ctx, 1, "wangwu", "年度仓储物流服务合同审批", ctx.prefix() + "-CT-2026-001");
    approveInstance(ctx, ct1);
    long ct2 = startContract(ctx, 2, "zhaoliu", "年度设备采购合同审批", ctx.prefix() + "-CT-2026-002");
    rejectAt(ctx, ct2, chenyiId, "付款条款与公司标准差距较大，请修改后重新提交。");

    publishForm(ctx, "leave_request", "请假申请", leaveSchema(true), leaveLayout(true), "请假申请表单 v2");
    publishForm(
        ctx, "contract_approval", "合同审批", contractSchema(true), contractLayout(true), "合同审批表单 v2");

    startLeave(ctx, 4, "zhaoliu", "赵六的请假申请（调休 2 天）", ctx.prefix() + "-LV-2026-004");
    startLeave(ctx, 5, "zhengshi", "郑十的请假申请（事假 2 天）", ctx.prefix() + "-LV-2026-005");
    long lv6 = startLeave(ctx, 6, "maidong", "麦冬的请假申请（年假 3 天）", ctx.prefix() + "-LV-2026-006");
    approveInstance(ctx, lv6);
    startLeave(ctx, 7, "sunqi", "孙七的请假申请（年假 2 天）", ctx.prefix() + "-LV-2026-007");

    long ct3 = startContract(ctx, 3, "linhao", "数字化系统建设服务合同审批", ctx.prefix() + "-CT-2026-003");
    approveUntilPendingAt(ctx, ct3, chenyiId);
    long ct4 = startContract(ctx, 4, "zhouba", "年度软件订阅服务合同审批", ctx.prefix() + "-CT-2026-004");
    approveUntilPendingAt(ctx, ct4, chenyiId);
    long ct5 = startContract(ctx, 5, "xuming", "品牌营销推广服务合同审批", ctx.prefix() + "-CT-2026-005");
    approveInstance(ctx, ct5);

    long dc1 = startDiscount(ctx, 1, "wangwu", "年度框架合同折扣审批", ctx.prefix() + "-DC-2026-001");
    approveInstance(ctx, dc1);
    long dc2 = startDiscount(ctx, 2, "zhaoliu", "设备采购合同折扣审批", ctx.prefix() + "-DC-2026-002");
    rejectAt(ctx, dc2, userId(ctx, "zhangsan"), "折扣力度超出销售负责人审批权限，请补充成本测算。");
    long dc3 = startDiscount(ctx, 3, "linhao", "大客户年度合同折扣审批", ctx.prefix() + "-DC-2026-003");
    approveUntilPendingAt(ctx, dc3, adminId);
    long dc4 = startDiscount(ctx, 4, "xuming", "渠道合作合同折扣审批", ctx.prefix() + "-DC-2026-004");
    approveInstance(ctx, dc4);
  }

  private void seedPlatformWorkflows(SeedContext ctx) {
    long adminId = ctx.adminId();
    createDefinition(
        ctx,
        "leave_request",
        "请假申请",
        List.of(
            startNode("start", "开始"),
            approvalNode("manager_review", "部门负责人审批", userRule(adminId)),
            endNode("end", "结束")),
        List.of(edge("start", "manager_review"), edge("manager_review", "end")),
        "平台演示：员工请假审批");
    createDefinition(
        ctx,
        "contract_approval",
        "合同审批",
        List.of(
            startNode("start", "开始"),
            approvalNode("manager_review", "部门负责人审批", userRule(adminId)),
            approvalNode("finance_review", "财务负责人审核", userRule(adminId)),
            endNode("end", "结束")),
        List.of(
            edge("start", "manager_review"),
            edge("manager_review", "finance_review"),
            edge("finance_review", "end")),
        "平台演示：合同审批");
    createDefinition(
        ctx,
        "discount_approval",
        "折扣审批",
        List.of(
            startNode("start", "开始"),
            approvalNode("manager_review", "销售负责人审批", userRule(adminId)),
            approvalNode("gm_review", "总经理审批", userRule(adminId)),
            endNode("end", "结束")),
        List.of(
            edge("start", "manager_review"),
            edge("manager_review", "gm_review"),
            edge("gm_review", "end")),
        "平台演示：折扣审批");
    publishForm(ctx, "leave_request", "请假申请", leaveSchema(false), leaveLayout(false), "请假申请表单 v1");
    publishForm(
        ctx,
        "contract_approval",
        "合同审批",
        contractSchema(false),
        contractLayout(false),
        "合同审批表单 v1");

    long lv1 = startLeave(ctx, 1, "admin", "管理员的请假申请（年假 2 天）", "PT-LV-2026-001");
    approveInstance(ctx, lv1);
    long lv2 = startLeave(ctx, 2, "admin", "管理员的请假申请（事假 1 天）", "PT-LV-2026-002");
    rejectAt(ctx, lv2, adminId, "当前有重要客户接待安排，请调整请假时间后再提交。");
    publishForm(ctx, "leave_request", "请假申请", leaveSchema(true), leaveLayout(true), "请假申请表单 v2");
    startLeave(ctx, 3, "admin", "管理员的请假申请（调休 2 天）", "PT-LV-2026-003");
    long lv4 = startLeave(ctx, 4, "admin", "管理员的请假申请（年假 3 天）", "PT-LV-2026-004");
    approveInstance(ctx, lv4);

    long ct1 = startContract(ctx, 1, "admin", "年度仓储物流服务合同审批", "PT-CT-2026-001");
    approveInstance(ctx, ct1);
    long ct2 = startContract(ctx, 2, "admin", "年度设备采购合同审批", "PT-CT-2026-002");
    approveOnceThenReject(ctx, ct2, adminId, "付款条款与公司标准差距较大，请修改后重新提交。");
    publishForm(
        ctx, "contract_approval", "合同审批", contractSchema(true), contractLayout(true), "合同审批表单 v2");
    startContract(ctx, 3, "admin", "数字化系统建设服务合同审批", "PT-CT-2026-003");
    long ct4 = startContract(ctx, 4, "admin", "年度软件订阅服务合同审批", "PT-CT-2026-004");
    approveInstance(ctx, ct4);

    long dc1 = startDiscount(ctx, 1, "admin", "年度框架合同折扣审批", "PT-DC-2026-001");
    approveInstance(ctx, dc1);
    startDiscount(ctx, 2, "admin", "渠道合作合同折扣审批", "PT-DC-2026-002");
  }

  // ------------------------------------------------------------------ report seeding

  private void seedReports(SeedContext ctx) {
    actAs(ctx.tenantId(), ctx.adminId(), ctx.adminUsername());
    String stageSql =
        "SELECT o.stage AS stage, COUNT(*) AS opportunity_count, SUM(o.amount) AS amount_sum "
            + "FROM crm_opportunity o WHERE o.deleted = 0 GROUP BY o.stage";
    ReportDtos.DatasetView stage =
        reportDatasetService.create(
            new ReportDtos.DatasetSaveRequest(
                "商机阶段汇总",
                "按商机阶段统计数量与预计金额，供管理层查看销售漏斗。",
                stageSql,
                List.of(),
                List.of(
                    new ReportDtos.FieldDef("stage", "商机阶段", "STRING"),
                    new ReportDtos.FieldDef("opportunity_count", "商机数量", "NUMBER"),
                    new ReportDtos.FieldDef("amount_sum", "商机金额", "NUMBER")),
                15,
                1000,
                0));
    String overviewSql =
        "SELECT COUNT(*) AS opportunity_count, SUM(o.amount) AS amount_sum, "
            + "COUNT(DISTINCT o.customer_id) AS customer_count "
            + "FROM crm_opportunity o WHERE o.deleted = 0";
    ReportDtos.DatasetView overview =
        reportDatasetService.create(
            new ReportDtos.DatasetSaveRequest(
                "商机总览",
                "商机数量、金额与覆盖客户数的单行汇总指标。",
                overviewSql,
                List.of(),
                List.of(
                    new ReportDtos.FieldDef("opportunity_count", "商机数量", "NUMBER"),
                    new ReportDtos.FieldDef("amount_sum", "商机金额", "NUMBER"),
                    new ReportDtos.FieldDef("customer_count", "覆盖客户数", "NUMBER")),
                15,
                1000,
                0));

    ReportDtos.DatasetRunResult stageRun =
        reportDatasetService.testRun(stage.id(), new ReportDtos.DatasetRunRequest(Map.of()));
    ReportDtos.DatasetRunResult overviewRun =
        reportDatasetService.testRun(overview.id(), new ReportDtos.DatasetRunRequest(Map.of()));
    if (stageRun.rowCount() <= 0 || overviewRun.rowCount() <= 0) {
      throw new IllegalStateException("DEMO_SEED_INVALID report dataset returned no rows");
    }

    Map<String, Object> metricFieldMap = Map.of("valueField", "opportunity_count");
    List<ReportDtos.WidgetSaveRequest> widgets = new ArrayList<>();
    widgets.add(
        new ReportDtos.WidgetSaveRequest(
            "商机总数",
            "METRIC",
            overview.id(),
            Map.of(),
            metricFieldMap,
            Map.of("unit", "个"),
            0,
            0,
            3,
            2));
    widgets.add(
        new ReportDtos.WidgetSaveRequest(
            "商机总金额",
            "METRIC",
            overview.id(),
            Map.of(),
            Map.of("valueField", "amount_sum"),
            Map.of("unit", "元"),
            3,
            0,
            3,
            2));
    widgets.add(
        new ReportDtos.WidgetSaveRequest(
            "各阶段商机金额",
            "BAR",
            stage.id(),
            Map.of(),
            Map.of("xField", "stage", "yFields", List.of("amount_sum")),
            Map.of(),
            0,
            2,
            6,
            4));
    widgets.add(
        new ReportDtos.WidgetSaveRequest(
            "商机阶段占比",
            "PIE",
            stage.id(),
            Map.of(),
            Map.of("nameField", "stage", "valueField", "amount_sum"),
            Map.of(),
            6,
            2,
            6,
            4));
    widgets.add(
        new ReportDtos.WidgetSaveRequest(
            "阶段商机数量",
            "LINE",
            stage.id(),
            Map.of(),
            Map.of("xField", "stage", "yFields", List.of("opportunity_count")),
            Map.of(),
            0,
            6,
            12,
            4));
    widgets.add(
        new ReportDtos.WidgetSaveRequest(
            "商机阶段明细", "TABLE", stage.id(), Map.of(), Map.of(), Map.of(), 0, 10, 12, 4));
    ReportDtos.DashboardView dashboard =
        reportDashboardService.create(
            new ReportDtos.DashboardSaveRequest(
                "销售经营总览", "聚合 CRM 商机数据：商机总数、总金额、阶段金额分布与阶段数量走势。", 12, List.of(), 60, 0, widgets));
    reportDashboardService.publish(dashboard.id(), true);
    ReportDtos.DashboardPreviewView preview =
        reportDashboardService.previewForDesigner(dashboard.id());
    for (ReportDtos.WidgetResult result : preview.results()) {
      if (result.error() != null || result.data() == null || result.data().rowCount() <= 0) {
        throw new IllegalStateException(
            "DEMO_SEED_INVALID dashboard widget failed: " + result.title() + " " + result.error());
      }
    }
  }

  // ------------------------------------------------------------------ billing seeding

  private BillingDtos.PlanView createPlan(
      SeedContext ctx,
      String planCode,
      String planName,
      String description,
      String price,
      BillingDtos.PlanQuotaSaveRequest... quotas) {
    actAs(ctx.tenantId(), ctx.adminId(), ctx.adminUsername());
    return billingPlanService.create(
        new BillingDtos.PlanSaveRequest(
            planCode,
            planName,
            description,
            "MONTH",
            new BigDecimal(price),
            "CNY",
            "OVERAGE",
            "ENABLED",
            List.of(quotas)));
  }

  private BillingDtos.PlanQuotaSaveRequest quota(
      String metricCode, String metricName, String included, String overagePrice, int sortNo) {
    return new BillingDtos.PlanQuotaSaveRequest(
        metricCode, metricName, new BigDecimal(included), new BigDecimal(overagePrice), sortNo);
  }

  private void reportUsage(
      SeedContext ctx,
      long subscriptionId,
      String metricCode,
      String quantity,
      LocalDateTime occurredAt,
      String dedupeSuffix) {
    actAs(ctx.tenantId(), ctx.adminId(), ctx.adminUsername());
    BillingDtos.UsageReportResult result =
        billingUsageService.report(
            new BillingDtos.UsageReportRequest(
                subscriptionId,
                metricCode,
                new BigDecimal(quantity),
                "API",
                null,
                ctx.prefix() + "-" + dedupeSuffix,
                occurredAt,
                "演示：用量上报"));
    if (result.duplicate()) {
      throw new IllegalStateException("DEMO_SEED_INVALID duplicate usage: " + dedupeSuffix);
    }
  }

  private void settleBillByCallback(
      SeedContext ctx, BillingDtos.PaymentView payment, String providerTxnId) {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("paymentNo", payment.paymentNo());
    payload.put("callbackId", "CB-" + payment.paymentNo());
    payload.put("providerTxnId", providerTxnId);
    payload.put("amount", payment.amount());
    payload.put("currency", payment.currency());
    payload.put("status", "SUCCESS");
    String raw = jsonMapper.writeValueAsString(payload);
    String timestamp = String.valueOf(Instant.now().getEpochSecond());
    String nonce = "seed-" + UUID.randomUUID();
    String signature =
        BillingCrypto.sign(billingProperties.getCallbackSecret(), timestamp, nonce, raw);
    BillingDtos.CallbackResult result =
        billingCallbackService.handle(raw, signature, timestamp, nonce);
    if (!result.accepted() || !"SUCCESS".equals(result.paymentStatus())) {
      throw new IllegalStateException(
          "DEMO_SEED_INVALID payment callback not accepted: "
              + result.message()
              + " status="
              + result.paymentStatus());
    }
  }

  private String companyTitle(SeedContext ctx) {
    return switch (ctx.tenantCode()) {
      case "xinghe" -> "星河科技有限公司";
      case "yunfan" -> "云帆制造有限公司";
      default -> "平台运营管理有限公司";
    };
  }

  private String taxNo(SeedContext ctx) {
    return switch (ctx.tenantCode()) {
      case "xinghe" -> "91310115MA1K4X8N2B";
      case "yunfan" -> "91440101MA5C8T7P3Q";
      default -> "91110105MA01B2C3D4";
    };
  }

  private void seedBilling(SeedContext ctx) {
    createPlan(
        ctx,
        "BASIC",
        "基础版",
        "适合初创团队的基础协同套餐。",
        "199.00",
        quota("API_CALLS", "API 调用次数", "10000", "0.0020", 1),
        quota("STORAGE_GB", "存储空间（GB）", "5", "2.0000", 2),
        quota("SEATS", "用户席位", "10", "20.0000", 3));
    BillingDtos.PlanView standard =
        createPlan(
            ctx,
            "STANDARD",
            "标准版",
            "成长型企业常用的标准套餐，包含更多席位与存储。",
            "699.00",
            quota("API_CALLS", "API 调用次数", "50000", "0.0010", 1),
            quota("STORAGE_GB", "存储空间（GB）", "50", "1.0000", 2),
            quota("SEATS", "用户席位", "50", "15.0000", 3));
    BillingDtos.PlanView enterprise =
        createPlan(
            ctx,
            "ENTERPRISE",
            "企业版",
            "中大型企业的企业级套餐，包含高配额与专属服务。",
            "2999.00",
            quota("API_CALLS", "API 调用次数", "200000", "0.0005", 1),
            quota("STORAGE_GB", "存储空间（GB）", "500", "0.5000", 2),
            quota("SEATS", "用户席位", "200", "10.0000", 3));

    LocalDateTime now = LocalDateTime.now().withNano(0);
    LocalDateTime base =
        now.minusMonths(4).withDayOfMonth(1).withHour(9).withMinute(0).withSecond(0).withNano(0);

    // ---- subscription 1: historical, fully paid, invoice issued -----------------------
    actAs(ctx.tenantId(), ctx.adminId(), ctx.adminUsername());
    BillingDtos.SubscriptionView sub1 =
        billingSubscriptionService.create(
            new BillingDtos.SubscriptionCreateRequest(standard.id(), base, true, "演示：首期历史订阅（标准版）"));
    if (!"ACTIVE".equals(sub1.status())) {
      throw new IllegalStateException("DEMO_SEED_INVALID sub1 not active: " + sub1.status());
    }
    reportUsage(ctx, sub1.id(), "API_CALLS", "25000", base.plusDays(2), "U1-API-1");
    reportUsage(ctx, sub1.id(), "API_CALLS", "25000", base.plusDays(15), "U1-API-2");
    reportUsage(ctx, sub1.id(), "API_CALLS", "10000", base.plusDays(25), "U1-API-3");
    reportUsage(ctx, sub1.id(), "STORAGE_GB", "60", base.plusDays(20), "U1-STORAGE-1");
    reportUsage(ctx, sub1.id(), "SEATS", "48", base.plusDays(10), "U1-SEATS-1");
    actAs(ctx.tenantId(), ctx.adminId(), ctx.adminUsername());
    BillingDtos.BillView bill1 =
        billingBillService.generate(new BillingDtos.BillGenerateRequest(sub1.id(), sub1.startAt()));
    BillingDtos.PaymentView payment1 =
        billingPaymentService.create(
            new BillingDtos.PaymentCreateRequest(
                bill1.id(),
                bill1.totalAmount(),
                "ALIPAY",
                ctx.prefix() + "-PAY-" + bill1.billNo(),
                "演示：首期账单在线支付"));
    settleBillByCallback(ctx, payment1, "TXN-" + payment1.paymentNo());
    actAs(ctx.tenantId(), ctx.adminId(), ctx.adminUsername());
    BillingDtos.InvoiceView invoice1 =
        billingInvoiceService.apply(
            new BillingDtos.InvoiceApplyRequest(
                bill1.id(), companyTitle(ctx), taxNo(ctx), "finance@" + ctx.domain(), "演示：首期账单开票"));
    billingInvoiceService.issue(invoice1.id());
    billingSubscriptionService.cancel(
        sub1.id(), new BillingDtos.SubscriptionCancelRequest("演示：历史账期结束，切换下一订阅"));

    // ---- subscription 2: historical, bill issued but unpaid, invoice pending -----------
    actAs(ctx.tenantId(), ctx.adminId(), ctx.adminUsername());
    LocalDateTime secondStart = base.plusMonths(1);
    BillingDtos.SubscriptionView sub2 =
        billingSubscriptionService.create(
            new BillingDtos.SubscriptionCreateRequest(
                standard.id(), secondStart, false, "演示：第二历史订阅（标准版）"));
    reportUsage(ctx, sub2.id(), "API_CALLS", "30000", secondStart.plusDays(4), "U2-API-1");
    reportUsage(ctx, sub2.id(), "API_CALLS", "12000", secondStart.plusDays(18), "U2-API-2");
    reportUsage(ctx, sub2.id(), "STORAGE_GB", "38", secondStart.plusDays(12), "U2-STORAGE-1");
    reportUsage(ctx, sub2.id(), "SEATS", "45", secondStart.plusDays(6), "U2-SEATS-1");
    actAs(ctx.tenantId(), ctx.adminId(), ctx.adminUsername());
    BillingDtos.BillView bill2 =
        billingBillService.generate(new BillingDtos.BillGenerateRequest(sub2.id(), sub2.startAt()));
    billingPaymentService.create(
        new BillingDtos.PaymentCreateRequest(
            bill2.id(),
            bill2.totalAmount(),
            "WECHAT",
            ctx.prefix() + "-PAY-" + bill2.billNo(),
            "演示：第二期账单待支付"));
    billingInvoiceService.apply(
        new BillingDtos.InvoiceApplyRequest(
            bill2.id(), companyTitle(ctx), taxNo(ctx), "finance@" + ctx.domain(), "演示：第二期账单待开票申请"));
    billingSubscriptionService.cancel(
        sub2.id(), new BillingDtos.SubscriptionCancelRequest("演示：未续费，历史订阅到期"));

    // ---- subscription 3: current active subscription ----------------------------------
    actAs(ctx.tenantId(), ctx.adminId(), ctx.adminUsername());
    LocalDateTime activeStart =
        now.minusDays(5).withHour(9).withMinute(0).withSecond(0).withNano(0);
    BillingDtos.PlanView activePlan = "yunfan".equals(ctx.tenantCode()) ? enterprise : standard;
    BillingDtos.SubscriptionView sub3 =
        billingSubscriptionService.create(
            new BillingDtos.SubscriptionCreateRequest(
                activePlan.id(), activeStart, true, "演示：当前生效订阅"));
    reportUsage(ctx, sub3.id(), "API_CALLS", "8000", activeStart.plusDays(1), "U3-API-1");
    reportUsage(ctx, sub3.id(), "API_CALLS", "6000", activeStart.plusDays(2), "U3-API-2");
    reportUsage(ctx, sub3.id(), "API_CALLS", "4000", activeStart.plusDays(3), "U3-API-3");
    reportUsage(ctx, sub3.id(), "STORAGE_GB", "22", activeStart.plusDays(2), "U3-STORAGE-1");
    reportUsage(ctx, sub3.id(), "SEATS", "36", activeStart.plusDays(1), "U3-SEATS-1");
  }

  // ------------------------------------------------------------------ knowledge base seeding

  private void seedKnowledge(SeedContext ctx) {
    actAs(ctx.tenantId(), ctx.adminId(), ctx.adminUsername());
    String spaceName = ctx.full() ? ctx.tenantName() + "知识库" : "平台运营知识库";
    KbDtos.SpaceView space =
        kbSpaceService.create(
            new KbDtos.SpaceSaveRequest(
                spaceName, "沉淀销售方法、客户服务与人事行政制度，供全员查阅。", "PUBLIC", List.of()));
    long spaceId = space.id();

    KbDtos.DocView salesDir =
        kbDocService.create(
            new KbDtos.DocSaveRequest(spaceId, 0L, "销售与客户管理", "DIR", null, "INHERIT", null, 1));
    KbDtos.DocView hrDir =
        kbDocService.create(
            new KbDtos.DocSaveRequest(spaceId, 0L, "人事与行政", "DIR", null, "INHERIT", null, 2));

    String customerGuide =
        "# 客户分级与跟进规范\n\n"
            + "一、客户分级\n"
            + "A 级为重点客户，每月至少两次主动回访；B 级为普通客户，每季度回访一次；"
            + "C 级为潜力客户，按需跟进并关注商机变化。\n\n"
            + "二、跟进要求\n"
            + "每次电话、微信、邮件或拜访后，须在 CRM 中登记跟进记录，"
            + "写明沟通方式、客户反馈与下一步计划。\n\n"
            + "三、客户分配\n"
            + "客户由销售部统一分配；跨部门协同由部门经理牵头，重要客户需同步抄送负责人。";
    KbDtos.DocView customerDoc =
        kbDocService.create(
            new KbDtos.DocSaveRequest(
                spaceId, salesDir.id(), "客户分级与跟进规范", "DOC", customerGuide, "INHERIT", null, 1));
    kbDocService.publish(customerDoc.id(), new KbDtos.PublishRequest("首次发布"));
    String customerGuideV2 =
        customerGuide + "\n\n四、复盘机制（2026 年修订）\n" + "销售部每月召开一次客户经营复盘会，对 A 级客户的跟进进度与商机风险逐项复盘。";
    kbDocService.update(
        customerDoc.id(),
        new KbDtos.DocUpdateRequest(
            salesDir.id(), "客户分级与跟进规范", customerGuideV2, "INHERIT", null, 1));
    kbDocService.publish(customerDoc.id(), new KbDtos.PublishRequest("补充月度复盘机制"));

    String opportunityGuide =
        "# 商机阶段推进指南\n\n"
            + "线索（LEAD）：确认客户基本信息与初步需求，明确对接人与预算范围。\n"
            + "需求确认（QUALIFIED）：完成需求调研，形成需求清单并确认决策链。\n"
            + "方案报价（PROPOSAL）：提交解决方案与报价单，约定方案讲解时间。\n"
            + "商务谈判（NEGOTIATION）：就价格、交付周期与付款条款进行谈判。\n"
            + "赢单（WON）/ 输单（LOST）：记录最终结果、合同编号与复盘结论。\n\n"
            + "每个阶段都应在 CRM 中登记阶段流转说明，大额或高折扣项目需发起审批流程。";
    KbDtos.DocView opportunityDoc =
        kbDocService.create(
            new KbDtos.DocSaveRequest(
                spaceId, salesDir.id(), "商机阶段推进指南", "DOC", opportunityGuide, "INHERIT", null, 2));
    kbDocService.publish(opportunityDoc.id(), new KbDtos.PublishRequest("首次发布"));

    String onboardingGuide =
        "# 员工入职指引\n\n"
            + "一、入职准备\n"
            + "人力资源部提前一个工作日准备工位、办公设备与账号；新员工须携带身份证明与学历证明。\n\n"
            + "二、账号开通\n"
            + "入职当天开通平台账号并分配所属部门与角色，默认密码需在首次登录后修改。\n\n"
            + "三、试用期安排\n"
            + "新员工试用期为三个月，部门负责人应在入职首周安排岗位培训并制定试用期目标。\n\n"
            + "四、常用流程\n"
            + "请假申请、合同审批与折扣审批均在平台审批流程中发起，紧急事项可电话联系部门负责人。";
    KbDtos.DocView onboardingDoc =
        kbDocService.create(
            new KbDtos.DocSaveRequest(
                spaceId, hrDir.id(), "员工入职指引", "DOC", onboardingGuide, "INHERIT", null, 1));
    kbDocService.publish(onboardingDoc.id(), new KbDtos.PublishRequest("首次发布"));
  }

  // ------------------------------------------------------------------ open platform seeding

  private void seedOpenPlatform(SeedContext ctx) {
    actAs(ctx.tenantId(), ctx.adminId(), ctx.adminUsername());
    String baseUrl = "https://open." + ctx.domain();
    String appName = ctx.full() ? ctx.tenantName() + "客户数据开放应用" : "平台数据开放应用";
    OpenDtos.AppCreatedView app =
        openAppService.create(
            new OpenDtos.AppSaveRequest(
                appName,
                "面向合作伙伴的客户与商机数据同步应用，使用 OAuth2 授权码模式接入。",
                List.of(baseUrl + "/oauth/callback"),
                List.of("profile", "crm.read", "workflow.read"),
                120,
                ctx.adminId()));
    long appId = app.app().id();
    OpenDtos.WebhookCreatedView webhook =
        openWebhookService.create(
            new OpenDtos.WebhookSaveRequest(
                appId,
                "商机成交通知订阅",
                baseUrl + "/webhooks/crm",
                List.of("crm.opportunity.won", "workflow.instance.approved", "kb.doc.published"),
                "商机赢单、审批通过及知识库发布时向合作伙伴推送事件通知。"));
    if (webhook.webhook().id() == null || appId <= 0) {
      throw new IllegalStateException("DEMO_SEED_INVALID open platform app/webhook");
    }
  }

  // ------------------------------------------------------------------ notification seeding

  private void seedNotifications(SeedContext ctx) {
    String[][] notifications = {
      {"TODO", "待审批：请假申请", "您有一条新的请假申请需要审批，请前往待办任务查看申请人、请假类型与天数。", "/workflow/task"},
      {"SYSTEM", "欢迎使用数字化运营平台", "您的工作台已准备就绪，可在客户关系模块查看本月客户跟进计划与商机进展。", "/dashboard"},
      {"TODO", "合同审批待您确认", "年度框架采购合同已由部门负责人通过，请财务负责人及时完成审核。", "/workflow/task"},
      {"ANNOUNCEMENT", "十二月销售例会通知", "本周五下午三点在总部会议室召开月度销售例会，请各销售团队提前准备客户复盘材料。", "/dashboard"},
      {"SYSTEM", "本月客户跟进提醒", "A 级客户本月应至少完成两次主动回访，请在 CRM 中补充跟进记录。", "/crm/customer"},
      {"TODO", "折扣审批待总经理确认", "大客户年度合同折扣审批已通过销售负责人审核，等待总经理审批。", "/workflow/task"},
      {"ANNOUNCEMENT", "知识库文档更新", "《客户分级与跟进规范》已更新至第二版，新增月度复盘机制，请销售同事查阅。", "/kb/doc"},
      {"SYSTEM", "账单到期提醒", "本期计费账单已生成，请在到期日前完成支付或联系财务开具发票。", "/billing/bill"}
    };
    String[] receiverKeys = {
      "admin", "admin", "zhangsan", "wangwu", "admin", "zhangsan", "wangwu", "chenyi"
    };
    actAs(ctx.tenantId(), ctx.adminId(), ctx.adminUsername());
    for (int i = 0; i < notifications.length; i++) {
      long receiver = ctx.full() ? userId(ctx, receiverKeys[i]) : ctx.adminId();
      MessageDtos.SendNotificationResult result =
          notificationService.send(
              new MessageDtos.SendNotificationRequest(
                  receiver,
                  notifications[i][0],
                  notifications[i][1],
                  notifications[i][2],
                  List.of("SITE"),
                  null,
                  null,
                  notifications[i][3]));
      if (result.notificationIds().isEmpty()) {
        throw new IllegalStateException("DEMO_SEED_INVALID notification not delivered: " + i);
      }
      if (i == 0 || i == 3 || i == 6) {
        actAs(ctx.tenantId(), receiver, "demo-receiver");
        notificationService.markRead(result.notificationIds().get(0));
        actAs(ctx.tenantId(), ctx.adminId(), ctx.adminUsername());
      }
    }
  }

  // ------------------------------------------------------------------ audit + login log data

  private void seedAuditAndLogin(SeedContext ctx) {
    LocalDateTime now = LocalDateTime.now().withNano(0);
    String[] operatorKeys = {
      "admin",
      "zhangsan",
      "wangwu",
      "zhaoliu",
      "linhao",
      "chenyi",
      "sunqi",
      "lisi",
      "admin",
      "xuming"
    };
    String[][] auditRows = {
      {"crm", "customer", "create", "POST", "/crm/customers", "{\"customerName\":\"上海远航物流有限公司\"}"},
      {"crm", "customer", "update", "PUT", "/crm/customers", "{\"customerLevel\":\"A\"}"},
      {
        "crm",
        "opportunity",
        "create",
        "POST",
        "/crm/opportunities",
        "{\"opportunityName\":\"智能仓储升级项目\"}"
      },
      {
        "workflow",
        "instance",
        "start",
        "POST",
        "/workflow/instances",
        "{\"defKey\":\"leave_request\"}"
      },
      {"workflow", "task", "approve", "POST", "/workflow/tasks", "{\"comment\":\"同意\"}"},
      {
        "form",
        "definition",
        "publish",
        "POST",
        "/form/definitions",
        "{\"formKey\":\"leave_request\"}"
      },
      {"report", "dataset", "create", "POST", "/report/datasets", "{\"datasetName\":\"商机阶段汇总\"}"},
      {"billing", "bill", "generate", "POST", "/billing/bills", "{\"subscriptionId\":1}"},
      {"kb", "doc", "publish", "POST", "/kb/docs", "{\"docName\":\"客户分级与跟进规范\"}"},
      {"open", "app", "create", "POST", "/open/apps", "{\"appName\":\"客户数据开放应用\"}"}
    };
    String userAgent =
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36";
    for (int i = 0; i < auditRows.length; i++) {
      String operatorKey = ctx.full() ? operatorKeys[i] : "admin";
      long operatorId = userId(ctx, operatorKey);
      String username = "admin".equals(operatorKey) ? ctx.adminUsername() : operatorKey;
      LocalDateTime createdAt = now.minusDays(10 - i % 10).withHour(9 + i).withMinute(i * 7 % 60);
      boolean success = i != 5;
      jdbc.update(
          "INSERT INTO sys_audit_log (id, tenant_id, trace_id, user_id, username, module, "
              + "resource, action, http_method, request_uri, request_params, success, error_msg, "
              + "ip, user_agent, duration_ms, created_by, created_at, updated_by, updated_at, "
              + "deleted, version) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, 0)",
          IdWorker.getId(),
          ctx.tenantId(),
          UUID.randomUUID().toString().replace("-", ""),
          operatorId,
          username,
          auditRows[i][0],
          auditRows[i][1],
          auditRows[i][2],
          auditRows[i][3],
          auditRows[i][4],
          auditRows[i][5],
          success ? 1 : 0,
          success ? null : "参数校验失败",
          "10.20.30." + (10 + i),
          userAgent,
          45 + i * 17,
          operatorId,
          createdAt,
          operatorId,
          createdAt);
    }

    String[] loginKeys = {
      "admin",
      "zhangsan",
      "wangwu",
      "zhaoliu",
      "chenyi",
      "sunqi",
      "linhao",
      "lisi",
      "zhengshi",
      "xuming",
      "liuyang",
      "admin"
    };
    for (int i = 0; i < loginKeys.length; i++) {
      String key = ctx.full() ? loginKeys[i] : "admin";
      long operatorId = userId(ctx, key);
      String username = "admin".equals(key) ? ctx.adminUsername() : key;
      boolean success = i != 10;
      LocalDateTime createdAt = now.minusHours(3 + i * 5L).withMinute(i * 11 % 60);
      jdbc.update(
          "INSERT INTO sys_login_log (id, tenant_id, user_id, username, login_type, success, ip, "
              + "user_agent, message, created_by, created_at, updated_by, updated_at, deleted, "
              + "version) VALUES (?, ?, ?, ?, 'PASSWORD', ?, ?, ?, ?, ?, ?, ?, ?, 0, 0)",
          IdWorker.getId(),
          ctx.tenantId(),
          operatorId,
          username,
          success ? 1 : 0,
          "10.20.30." + (20 + i),
          userAgent,
          success ? "登录成功" : "用户名或密码错误",
          operatorId,
          createdAt,
          operatorId,
          createdAt);
    }
  }

  // ------------------------------------------------------------------ internal consistency checks

  private void require(boolean condition, String message) {
    if (!condition) {
      throw new IllegalStateException("DEMO_SEED_INVALID " + message);
    }
  }

  private void verifyBusiness(SeedContext ctx) {
    long t = ctx.tenantId();
    require(tenantCount("crm_customer", t) == 30, "crm_customer count");
    require(tenantCount("crm_contact", t) >= 30, "crm_contact count");
    require(tenantCount("crm_opportunity", t) == 18, "crm_opportunity count");
    require(tenantCount("crm_follow_up", t) >= 60, "crm_follow_up count");
    require(tenantCount("wf_def", t) == 3, "wf_def count");
    require(tenantCount("wf_form_def", t) == 4, "wf_form_def count");
    require(tenantCount("wf_instance", t) >= 10, "wf_instance count");
    require(
        count(
                "SELECT COUNT(DISTINCT status) FROM wf_instance WHERE tenant_id = ? AND deleted = 0",
                t)
            == 3,
        "workflow status coverage");
    require(
        count(
                "SELECT COUNT(*) FROM wf_instance WHERE tenant_id = ? AND deleted = 0 "
                    + "AND status = 'RUNNING'",
                t)
            >= 2,
        "workflow RUNNING coverage");
    require(
        count("SELECT COUNT(*) FROM wf_task_record WHERE tenant_id = ? AND deleted = 0", t) >= 5,
        "workflow timeline");
    require(
        count("SELECT COUNT(*) FROM form_instance WHERE tenant_id = ? AND deleted = 0", t) >= 8,
        "form_instance count");
    require(
        count(
                "SELECT COUNT(DISTINCT form_version) FROM form_instance "
                    + "WHERE tenant_id = ? AND deleted = 0 AND form_key = 'leave_request'",
                t)
            >= 2,
        "form old/new version instances");
    require(tenantCount("report_dataset", t) == 2, "report_dataset count");
    require(tenantCount("report_dashboard", t) == 1, "report_dashboard count");
    require(tenantCount("report_widget", t) == 6, "report_widget count");
    require(tenantCount("billing_plan", t) == 3, "billing_plan count");
    require(tenantCount("billing_subscription", t) == 3, "billing_subscription count");
    require(
        count(
                "SELECT COUNT(DISTINCT status) FROM billing_subscription "
                    + "WHERE tenant_id = ? AND deleted = 0",
                t)
            == 2,
        "billing subscription status coverage");
    require(tenantCount("billing_bill", t) == 2, "billing_bill count");
    require(tenantCount("billing_invoice", t) == 2, "billing_invoice count");
    require(
        count("SELECT COUNT(*) FROM billing_bill WHERE tenant_id = ? AND status = 'PAID'", t) == 1,
        "billing paid bill coverage");
    require(
        count("SELECT COUNT(*) FROM billing_payment WHERE tenant_id = ? AND status = 'SUCCESS'", t)
            == 1,
        "billing success payment");
    require(tenantCount("kb_doc", t) == 5, "kb_doc count (2 dirs + 3 docs)");
    require(tenantCount("kb_space", t) == 1, "kb_space count");
    require(tenantCount("open_app", t) == 1, "open_app count");
    require(tenantCount("open_webhook", t) == 1, "open_webhook count");
    require(tenantCount("sys_notification", t) >= 8, "sys_notification count");
    require(
        count(
                "SELECT COUNT(*) FROM sys_notification WHERE tenant_id = ? AND deleted = 0 "
                    + "AND is_read = 1",
                t)
            >= 1,
        "notification read coverage");
    require(
        count(
                "SELECT COUNT(*) FROM sys_notification WHERE tenant_id = ? AND deleted = 0 "
                    + "AND is_read = 0",
                t)
            >= 1,
        "notification unread coverage");
    require(tenantCount("sys_audit_log", t) >= 8, "sys_audit_log count");
    require(tenantCount("sys_login_log", t) >= 8, "sys_login_log count");
  }

  // === END OF SEEDING ===
}
