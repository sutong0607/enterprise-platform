package com.enterprise.platform.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.iam.store.AuthStore;
import com.enterprise.platform.iam.store.InMemoryAuthStore;
import com.enterprise.platform.workflow.event.WorkflowEvent;
import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

/** Stage 8 workflow engine integration tests (H2 + real MockMvc + real Spring event bus). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Stage8WorkflowIntegrationTests {

  private static final String PASSWORD = "Stage8@123";

  @Autowired private MockMvc mockMvc;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private AuthStore authStore;
  @Autowired private JsonMapper jsonMapper;
  @Autowired private WorkflowEventCapture eventCapture;

  private String adminToken;
  private String aId;
  private String bId;
  private String cId;
  private String starterId;
  private String deptId;
  private String aToken;
  private String bToken;
  private String cToken;
  private String starterToken;

  static class WorkflowEventCapture {
    final List<WorkflowEvent> events = new CopyOnWriteArrayList<>();

    @EventListener
    public void onWorkflowEvent(WorkflowEvent event) {
      events.add(event);
    }

    boolean has(String type) {
      return events.stream().anyMatch(e -> type.equals(e.type()));
    }

    long count(String type) {
      return events.stream().filter(e -> type.equals(e.type())).count();
    }
  }

  @TestConfiguration
  static class CaptureConfig {
    @Bean
    WorkflowEventCapture workflowEventCapture() {
      return new WorkflowEventCapture();
    }
  }

  @BeforeEach
  void setUp() throws Exception {
    TenantContext.clear();
    if (authStore instanceof InMemoryAuthStore memory) memory.clear();
    cleanup();
    eventCapture.events.clear();
    adminToken = loginAccess("admin", "Admin@123456");
    List<Long> workflowPermissions =
        jdbcTemplate.queryForList(
            "SELECT id FROM sys_permission WHERE module = 'workflow' AND deleted = 0 ORDER BY id",
            Long.class);
    String approverRole = createRole("S8_APPROVERS", "S8 Approvers", workflowPermissions);
    aId = createUser("s8_a", 1L, List.of(Long.parseLong(approverRole)));
    bId = createUser("s8_b", 1L, List.of(Long.parseLong(approverRole)));
    cId = createUser("s8_c", 1L, List.of(Long.parseLong(approverRole)));
    String deptBody =
        okBody(
            perform(
                post("/system/depts"),
                adminToken,
                Map.of(
                    "parentId",
                    1,
                    "deptName",
                    "S8-LEADER-DEPT",
                    "sortNo",
                    10,
                    "leaderId",
                    Long.parseLong(aId),
                    "status",
                    1)));
    deptId = JsonPath.read(deptBody, "$.data.id");
    String starterRole = createRole("S8_STARTER_ROLE", "S8 Starter", workflowPermissions);
    starterId =
        createUser("s8_starter", Long.parseLong(deptId), List.of(Long.parseLong(starterRole)));
    aToken = loginAccess("s8_a", PASSWORD);
    bToken = loginAccess("s8_b", PASSWORD);
    cToken = loginAccess("s8_c", PASSWORD);
    starterToken = loginAccess("s8_starter", PASSWORD);
  }

  @AfterEach
  void tearDown() {
    TenantContext.clear();
    if (authStore instanceof InMemoryAuthStore memory) memory.clear();
    cleanup();
  }

  // ------------------------------------------------------------------ 1 full flow

  @Test
  void fullFlowCountersignThenConditionBranchThenEnd() throws Exception {
    Map<String, Object> def =
        definition(
            "TO_STARTER",
            List.of(
                nStart("start"),
                nApproval("review", "会签审批", "ALL", userRule(aId, bId)),
                nCondition("gate", "金额条件网关"),
                nApproval("finance", "财务审批", "ANY", userRule(cId)),
                nEnd("end")),
            List.of(
                edge("start", "review"),
                edge("review", "gate"),
                condEdge("gate", "finance", "$amount >= 1000"),
                edge("gate", "end"),
                edge("finance", "end")));
    String defId = createAndPublish("s8_full", "S8 全流程", def);

    // Form data drives the high-amount branch.
    String started =
        startInstance(
            adminToken, "s8_full", "S8-FULL-HIGH", "S8 全流程-高额", Map.of("amount", 5000), Map.of());
    String instanceId = JsonPath.read(started, "$.data.instance.id");
    assertThat((String) JsonPath.read(started, "$.data.instance.status")).isEqualTo("RUNNING");
    assertThat((String) JsonPath.read(started, "$.data.instance.currentNodeKey"))
        .isEqualTo("review");
    assertThat(taskId(started, "review", aId, "PENDING")).isNotBlank();
    assertThat(taskId(started, "review", bId, "PENDING")).isNotBlank();
    Map<String, Object> reviewNode = node(started, "review");
    assertThat(String.valueOf(reviewNode.get("requiredCount"))).isEqualTo("2");
    assertThat(String.valueOf(reviewNode.get("approveCount"))).isEqualTo("0");

    // First counter-signer approves: the node must stay RUNNING.
    String afterA = approve(aToken, taskId(started, "review", aId, "PENDING"));
    assertThat((String) JsonPath.read(afterA, "$.data.instance.status")).isEqualTo("RUNNING");
    assertThat((String) JsonPath.read(afterA, "$.data.instance.currentNodeKey"))
        .isEqualTo("review");
    assertThat(String.valueOf(node(afterA, "review").get("approveCount"))).isEqualTo("1");
    assertThat(taskId(afterA, "review", bId, "PENDING")).isNotBlank();

    // Second counter-signer approves: review done -> condition -> finance created.
    String afterB = approve(bToken, taskId(afterA, "review", bId, "PENDING"));
    assertThat((String) JsonPath.read(afterB, "$.data.instance.currentNodeKey"))
        .isEqualTo("finance");
    assertThat((String) node(afterB, "review").get("status")).isEqualTo("APPROVED");
    assertThat((String) node(afterB, "gate").get("status")).isEqualTo("APPROVED");
    assertThat((String) node(afterB, "gate").get("branchTarget")).isEqualTo("finance");
    assertThat(taskId(afterB, "finance", cId, "PENDING")).isNotBlank();

    String afterC = approve(cToken, taskId(afterB, "finance", cId, "PENDING"));
    assertThat((String) JsonPath.read(afterC, "$.data.instance.status")).isEqualTo("APPROVED");
    assertThat((String) JsonPath.read(afterC, "$.data.instance.endedAt")).isNotBlank();
    assertThat((String) node(afterC, "end").get("status")).isEqualTo("APPROVED");
    assertThat(nodeIndex(afterC, "start", 1)).isNotNull();
    assertThat(list(afterC, "$.data.tasks[*].status"))
        .containsExactly("APPROVED", "APPROVED", "APPROVED");
    assertThat(list(afterC, "$.data.tasks[*].status")).doesNotContain("PENDING");

    // The low-amount instance driven by variables skips finance and ends at the default edge.
    String low =
        startInstance(
            adminToken, "s8_full", "S8-FULL-LOW", "S8 全流程-低额", Map.of(), Map.of("amount", 100));
    String lowId = JsonPath.read(low, "$.data.instance.id");
    String lowA = approve(aToken, taskId(low, "review", aId, "PENDING"));
    String lowB = approve(bToken, taskId(lowA, "review", bId, "PENDING"));
    assertThat((String) JsonPath.read(lowB, "$.data.instance.status")).isEqualTo("APPROVED");
    assertThat((String) node(lowB, "gate").get("branchTarget")).isEqualTo("end");
    assertThat(list(lowB, "$.data.nodes[*].nodeKey"))
        .contains("review", "gate", "end")
        .doesNotContain("finance");
    assertThat(lowId).isNotBlank();

    // Domain events were published for instance/task/node state changes.
    assertThat(eventCapture.has("INSTANCE_STARTED")).isTrue();
    assertThat(eventCapture.has("TASK_CREATED")).isTrue();
    assertThat(eventCapture.has("TASK_APPROVED")).isTrue();
    assertThat(eventCapture.has("NODE_APPROVED")).isTrue();
    assertThat(eventCapture.has("INSTANCE_APPROVED")).isTrue();
  }

  // ------------------------------------------------------------------ 2 countersign reject /
  // reject policy

  @Test
  void countersignRequiresAllButOneRejectAppliesConfiguredPolicy() throws Exception {
    Map<String, Object> def =
        definition(
            "TO_STARTER",
            List.of(
                nStart("start"),
                nApproval("review", "会签审批", "ALL", userRule(aId, bId)),
                nEnd("end")),
            List.of(edge("start", "review"), edge("review", "end")));
    createAndPublish("s8_reject_starter", "S8 驳回-发起人", def);

    String started =
        startInstance(
            adminToken, "s8_reject_starter", "S8-REJECT-STARTER", "退发起人", Map.of(), Map.of());
    String aTask = taskId(started, "review", aId, "PENDING");
    String bTask = taskId(started, "review", bId, "PENDING");
    String afterA = approve(aToken, aTask);
    assertThat((String) JsonPath.read(afterA, "$.data.instance.status")).isEqualTo("RUNNING");
    MvcResult rejected =
        perform(post("/workflow/tasks/{id}/reject", bTask), bToken, Map.of("comment", "不同意"));
    String afterReject = okBody(rejected);
    assertThat((String) JsonPath.read(afterReject, "$.data.instance.status")).isEqualTo("REJECTED");
    assertThat((String) JsonPath.read(afterReject, "$.data.instance.endedAt")).isNotBlank();
    assertThat((String) node(afterReject, "review").get("status")).isEqualTo("REJECTED");
    assertThat(taskStatus(afterReject, aTask)).isEqualTo("APPROVED");
    assertThat(taskStatus(afterReject, bTask)).isEqualTo("REJECTED");
    assertThat(list(afterReject, "$.data.tasks[*].status")).doesNotContain("PENDING");
    assertThat(list(afterReject, "$.data.records[*].action")).contains("APPROVE", "REJECT");
    assertThat(eventCapture.has("TASK_REJECTED")).isTrue();
    assertThat(eventCapture.has("INSTANCE_REJECTED")).isTrue();

    // TO_PREVIOUS: rejecting the second approval node re-opens the previous approval node.
    Map<String, Object> prevDef =
        definition(
            "TO_PREVIOUS",
            List.of(
                nStart("start"),
                nApproval("manager", "经理审批", "ANY", userRule(aId)),
                nApproval("director", "总监审批", "ANY", userRule(bId)),
                nEnd("end")),
            List.of(
                edge("start", "manager"), edge("manager", "director"), edge("director", "end")));
    createAndPublish("s8_reject_prev", "S8 驳回-上一节点", prevDef);
    String s =
        startInstance(adminToken, "s8_reject_prev", "S8-REJECT-PREV", "退回上一节点", Map.of(), Map.of());
    String managerTask = taskId(s, "manager", aId, "PENDING");
    String atDirector = approve(aToken, managerTask);
    String directorTask = taskId(atDirector, "director", bId, "PENDING");
    String backToManager =
        okBody(
            perform(
                post("/workflow/tasks/{id}/reject", directorTask),
                bToken,
                Map.of("comment", "退回重审")));
    assertThat((String) JsonPath.read(backToManager, "$.data.instance.status"))
        .isEqualTo("RUNNING");
    assertThat((String) JsonPath.read(backToManager, "$.data.instance.currentNodeKey"))
        .isEqualTo("manager");
    assertThat(nodeIndex(backToManager, "manager", 2)).isNotNull();
    assertThat(nodeIndex(backToManager, "manager", 2).get("status")).isEqualTo("RUNNING");
    assertThat(nodeIndex(backToManager, "director", 1).get("status")).isEqualTo("REJECTED");
    assertThat(taskStatus(backToManager, directorTask)).isEqualTo("REJECTED");
    String reopenedTask = taskId(backToManager, "manager", aId, "PENDING");
    String againAtDirector = approve(aToken, reopenedTask);
    assertThat((String) JsonPath.read(againAtDirector, "$.data.instance.currentNodeKey"))
        .isEqualTo("director");
    String directorTask2 = taskId(againAtDirector, "director", bId, "PENDING");
    String approved = approve(bToken, directorTask2);
    assertThat((String) JsonPath.read(approved, "$.data.instance.status")).isEqualTo("APPROVED");
  }

  // ------------------------------------------------------------------ 3 or-sign

  @Test
  void orSignAnyOneApprovalAdvancesAndCancelsSiblings() throws Exception {
    Map<String, Object> def =
        definition(
            "TO_STARTER",
            List.of(
                nStart("start"),
                nApproval("orSign", "或签审批", "ANY", userRule(aId, bId)),
                nEnd("end")),
            List.of(edge("start", "orSign"), edge("orSign", "end")));
    createAndPublish("s8_any", "S8 或签", def);
    String started = startInstance(adminToken, "s8_any", "S8-ANY-1", "或签", Map.of(), Map.of());
    String aTask = taskId(started, "orSign", aId, "PENDING");
    String bTask = taskId(started, "orSign", bId, "PENDING");
    String after = approve(aToken, aTask);
    assertThat((String) JsonPath.read(after, "$.data.instance.status")).isEqualTo("APPROVED");
    assertThat(taskStatus(after, aTask)).isEqualTo("APPROVED");
    assertThat(taskStatus(after, bTask)).isEqualTo("CANCELED");
    assertThat((String) node(after, "orSign").get("status")).isEqualTo("APPROVED");
    assertThat(((Number) JsonPath.read(after, "$.data.nodes.length()")).longValue()).isEqualTo(3L);
    // No duplicate progression: only one approval record and only one end node execution.
    assertThat(list(after, "$.data.records[*].action")).containsExactly("APPROVE");
    assertThat(
            (list(after, "$.data.nodes[*].nodeKey")).stream().filter(k -> "end".equals(k)).count())
        .isEqualTo(1);
  }

  // ------------------------------------------------------------------ 5 transfer / add-sign /
  // withdraw

  @Test
  void transferAddSignAndWithdrawKeepOwnershipAndStateConsistent() throws Exception {
    // ---- transfer
    Map<String, Object> transferDef =
        definition(
            "TO_STARTER",
            List.of(
                nStart("start"),
                nApproval("review", "会签审批", "ALL", userRule(aId, bId)),
                nEnd("end")),
            List.of(edge("start", "review"), edge("review", "end")));
    createAndPublish("s8_transfer", "S8 转交", transferDef);
    String started =
        startInstance(adminToken, "s8_transfer", "S8-TRANSFER-1", "转交", Map.of(), Map.of());
    String aTask = taskId(started, "review", aId, "PENDING");
    String bTask = taskId(started, "review", bId, "PENDING");
    String afterTransfer =
        okBody(
            perform(
                post("/workflow/tasks/{id}/transfer", aTask),
                aToken,
                Map.of("targetUserId", Long.parseLong(cId), "comment", "转交财务")));
    assertThat(taskStatus(afterTransfer, aTask)).isEqualTo("TRANSFERRED");
    assertThat(list(afterTransfer, "$.data.tasks[*].assigneeId")).contains(cId);
    String cTask = taskId(afterTransfer, "review", cId, "PENDING");
    assertThat(task(afterTransfer, cTask).get("assigneeType")).isEqualTo("TRANSFER");
    assertThat((String) JsonPath.read(afterTransfer, "$.data.instance.currentNodeKey"))
        .isEqualTo("review");
    assertThat(list(afterTransfer, "$.data.records[*].action")).contains("TRANSFER");
    String afterC = approve(cToken, cTask);
    assertThat((String) JsonPath.read(afterC, "$.data.instance.status")).isEqualTo("RUNNING");
    String approved = approve(bToken, bTask);
    assertThat((String) JsonPath.read(approved, "$.data.instance.status")).isEqualTo("APPROVED");

    // ---- add-sign (后加签) on an ALL node
    Map<String, Object> signDef =
        definition(
            "TO_STARTER",
            List.of(nStart("start"), nApproval("sign", "会签审批", "ALL", userRule(aId)), nEnd("end")),
            List.of(edge("start", "sign"), edge("sign", "end")));
    createAndPublish("s8_addsign", "S8 加签", signDef);
    String signStarted =
        startInstance(adminToken, "s8_addsign", "S8-ADDSIGN-1", "加签", Map.of(), Map.of());
    String signTask = taskId(signStarted, "sign", aId, "PENDING");
    String added =
        okBody(
            perform(
                post("/workflow/tasks/{id}/add-sign", signTask),
                aToken,
                Map.of("targetUserId", Long.parseLong(bId), "comment", "请法务加签")));
    assertThat(taskStatus(added, signTask)).isEqualTo("APPROVED");
    String addSignTask = taskId(added, "sign", bId, "PENDING");
    assertThat(task(added, addSignTask).get("assigneeType")).isEqualTo("ADD_SIGN");
    assertThat(String.valueOf(node(added, "sign").get("requiredCount"))).isEqualTo("2");
    assertThat(String.valueOf(node(added, "sign").get("approveCount"))).isEqualTo("1");
    assertThat((String) JsonPath.read(added, "$.data.instance.status")).isEqualTo("RUNNING");
    assertThat(list(added, "$.data.records[*].action")).contains("ADD_SIGN");
    String signDone = approve(bToken, addSignTask);
    assertThat((String) JsonPath.read(signDone, "$.data.instance.status")).isEqualTo("APPROVED");

    // ---- withdraw: starter only; task-level and instance-level entry points
    Map<String, Object> withdrawDef =
        definition(
            "TO_STARTER",
            List.of(
                nStart("start"),
                nApproval("review", "会签审批", "ALL", userRule(aId, bId)),
                nEnd("end")),
            List.of(edge("start", "review"), edge("review", "end")));
    createAndPublish("s8_withdraw", "S8 撤回", withdrawDef);
    String w = startInstance(adminToken, "s8_withdraw", "S8-WITHDRAW-1", "撤回", Map.of(), Map.of());
    String wA = taskId(w, "review", aId, "PENDING");
    String wB = taskId(w, "review", bId, "PENDING");
    MvcResult forbidden =
        perform(
            post("/workflow/tasks/{id}/withdraw", wB), aToken, Map.of("comment", "not starter"));
    assertStandardError(forbidden, 403);
    assertThat(messageOf(forbidden)).contains("只有发起人");
    String withdrawn =
        okBody(
            perform(
                post("/workflow/tasks/{id}/withdraw", wB), adminToken, Map.of("comment", "撤回申请")));
    assertThat((String) JsonPath.read(withdrawn, "$.data.instance.status")).isEqualTo("CANCELED");
    assertThat(taskStatus(withdrawn, wA)).isEqualTo("CANCELED");
    assertThat(taskStatus(withdrawn, wB)).isEqualTo("CANCELED");
    assertThat((String) node(withdrawn, "review").get("status")).isEqualTo("CANCELED");
    assertThat(list(withdrawn, "$.data.records[*].action")).contains("WITHDRAW");
    assertThat(eventCapture.has("INSTANCE_CANCELED")).isTrue();

    String w2 =
        startInstance(adminToken, "s8_withdraw", "S8-WITHDRAW-2", "实例撤回", Map.of(), Map.of());
    String w2Id = JsonPath.read(w2, "$.data.instance.id");
    String withdrawn2 =
        okBody(
            perform(
                post("/workflow/instances/{id}/withdraw", w2Id),
                adminToken,
                Map.of("comment", "实例级撤回")));
    assertThat((String) JsonPath.read(withdrawn2, "$.data.instance.status")).isEqualTo("CANCELED");
  }

  // ------------------------------------------------------------------ 6 idempotency

  @Test
  void businessKeyIdempotencyRejectsSecondStartEvenAcrossDefinitionVersions() throws Exception {
    Map<String, Object> def =
        definition(
            "TO_STARTER",
            List.of(nStart("start"), nApproval("review", "审批", "ANY", userRule(aId)), nEnd("end")),
            List.of(edge("start", "review"), edge("review", "end")));
    String v1 = createAndPublish("s8_idem", "S8 幂等", def);
    String first = startInstance(adminToken, "s8_idem", "S8-IDEM-1", "第一次", Map.of(), Map.of());
    assertThat((String) JsonPath.read(first, "$.data.instance.status")).isEqualTo("RUNNING");

    MvcResult second =
        perform(
            post("/workflow/instances"),
            adminToken,
            startRequest("s8_idem", "S8-IDEM-1", "第二次", Map.of(), Map.of()));
    assertStandardError(second, 400);
    assertThat(messageOf(second)).contains("businessKey");
    Integer count =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM wf_instance WHERE business_key = 'S8-IDEM-1'", Integer.class);
    assertThat(count).isEqualTo(1);

    // A new version of the same defKey must not bypass (defKey, businessKey) idempotency.
    String v2 = createDefinition("s8_idem", "S8 幂等 v2", def);
    okBody(perform(post("/workflow/definitions/{id}/publish", v2), adminToken, null));
    MvcResult acrossVersion =
        perform(
            post("/workflow/instances"),
            adminToken,
            startRequest("s8_idem", "S8-IDEM-1", "第二次-v2", Map.of(), Map.of()));
    assertStandardError(acrossVersion, 400);
    assertThat(messageOf(acrossVersion)).contains("businessKey");
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM wf_instance WHERE business_key = 'S8-IDEM-1'", Integer.class))
        .isEqualTo(1);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT status FROM wf_def WHERE id = ?", String.class, Long.parseLong(v1)))
        .isEqualTo("ARCHIVED");
  }

  // ------------------------------------------------------------------ 7 concurrency

  @Test
  void concurrentApprovalsAdvanceOnlyOnce() throws Exception {
    Map<String, Object> def =
        definition(
            "TO_STARTER",
            List.of(
                nStart("start"),
                nApproval("orSign", "或签审批", "ANY", userRule(aId, bId)),
                nEnd("end")),
            List.of(edge("start", "orSign"), edge("orSign", "end")));
    createAndPublish("s8_concurrent", "S8 并发", def);
    String started =
        startInstance(adminToken, "s8_concurrent", "S8-CONCURRENT-1", "并发", Map.of(), Map.of());
    String aTask = taskId(started, "orSign", aId, "PENDING");
    String bTask = taskId(started, "orSign", bId, "PENDING");

    ExecutorService pool = Executors.newFixedThreadPool(2);
    CountDownLatch ready = new CountDownLatch(2);
    CountDownLatch go = new CountDownLatch(1);
    Callable<MvcResult> callA =
        () -> {
          ready.countDown();
          go.await(3, TimeUnit.SECONDS);
          return perform(
              post("/workflow/tasks/{id}/approve", aTask), aToken, Map.of("comment", "A 通过"));
        };
    Callable<MvcResult> callB =
        () -> {
          ready.countDown();
          go.await(3, TimeUnit.SECONDS);
          return perform(
              post("/workflow/tasks/{id}/approve", bTask), bToken, Map.of("comment", "B 通过"));
        };
    Future<MvcResult> fa = pool.submit(callA);
    Future<MvcResult> fb = pool.submit(callB);
    assertThat(ready.await(3, TimeUnit.SECONDS)).isTrue();
    go.countDown();
    MvcResult ra = fa.get(15, TimeUnit.SECONDS);
    MvcResult rb = fb.get(15, TimeUnit.SECONDS);
    pool.shutdownNow();

    List<Integer> statuses =
        new ArrayList<>(List.of(ra.getResponse().getStatus(), rb.getResponse().getStatus()));
    statuses.sort(Integer::compareTo);
    assertThat(statuses)
        .as(
            "exactly one approval wins, the other is rejected by the instance lock/conditional update")
        .containsExactly(200, 400);
    String detail =
        okBody(
            perform(
                get(
                    "/workflow/instances/{id}",
                    String.valueOf((Object) JsonPath.read(started, "$.data.instance.id"))),
                adminToken,
                null));
    assertThat((String) JsonPath.read(detail, "$.data.instance.status")).isEqualTo("APPROVED");
    assertThat(list(detail, "$.data.records[*].action")).containsExactly("APPROVE");
    List<Map<String, Object>> tasks = JsonPath.read(detail, "$.data.tasks");
    assertThat(tasks.stream().filter(t -> "APPROVED".equals(t.get("status"))).count()).isEqualTo(1);
    assertThat(tasks.stream().filter(t -> "CANCELED".equals(t.get("status"))).count()).isEqualTo(1);
    assertThat(tasks.stream().filter(t -> "PENDING".equals(t.get("status"))).count()).isZero();
    assertThat(
            (list(detail, "$.data.nodes[*].nodeKey")).stream().filter(k -> "end".equals(k)).count())
        .isEqualTo(1L);
  }

  // ------------------------------------------------------------------ 8 timeout

  @Test
  void timeoutReminderAndAutoApproveAreTriggeredByTheScanJob() throws Exception {
    Map<String, Object> remindDef =
        definition(
            "TO_STARTER",
            List.of(
                nStart("start"),
                nApproval("timeout", "超时提醒节点", "ANY", userRule(aId), 1, "REMIND"),
                nEnd("end")),
            List.of(edge("start", "timeout"), edge("timeout", "end")));
    createAndPublish("s8_timeout_remind", "S8 超时提醒", remindDef);
    String remindStarted =
        startInstance(
            adminToken, "s8_timeout_remind", "S8-TIMEOUT-REMIND", "超时提醒", Map.of(), Map.of());
    String remindNode = remindStarted;

    Map<String, Object> autoDef =
        definition(
            "TO_STARTER",
            List.of(
                nStart("start"),
                nApproval("timeout", "超时自动通过节点", "ANY", userRule(aId), 1, "AUTO_APPROVE"),
                nEnd("end")),
            List.of(edge("start", "timeout"), edge("timeout", "end")));
    createAndPublish("s8_timeout_auto", "S8 超时自动通过", autoDef);
    String autoStarted =
        startInstance(
            adminToken, "s8_timeout_auto", "S8-TIMEOUT-AUTO", "超时自动通过", Map.of(), Map.of());
    String autoInstanceId = JsonPath.read(autoStarted, "$.data.instance.id");

    // Register a job pointing at the workflow timeout handler (same code path as the V8 seed job).
    String jobBody =
        okBody(
            perform(
                post("/ops/jobs"),
                adminToken,
                Map.of(
                    "jobName", "S8 超时扫描",
                    "invokeTarget", "workflow.timeout.scan",
                    "cronExpression", "0 0 4 * * *",
                    "status", 0,
                    "retryCount", 0)));
    String jobId = JsonPath.read(jobBody, "$.data.id");

    Thread.sleep(1300); // both nodes have a 1-second timeout
    String jobLog = okBody(perform(post("/ops/jobs/{id}/execute", jobId), adminToken, null));
    assertThat(((Number) JsonPath.read(jobLog, "$.data.success")).intValue()).isEqualTo(1);

    String remindDetail =
        detail(adminToken, Long.parseLong(JsonPath.read(remindNode, "$.data.instance.id")));
    Map<String, Object> remindExec = node(remindDetail, "timeout");
    assertThat((String) remindExec.get("status")).isEqualTo("RUNNING");
    assertThat((String) remindExec.get("timeoutAction")).isEqualTo("REMIND");
    assertThat(remindExec.get("remindedAt")).isNotNull();
    assertThat(taskStatus(remindDetail, taskId(remindStarted, "timeout", aId, "PENDING")))
        .isEqualTo("PENDING");
    Integer reminders =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM sys_notification WHERE receiver_id = ? AND title LIKE '审批超时提醒：%'",
            Integer.class, Long.parseLong(aId));
    assertThat(reminders).isEqualTo(1);
    Integer unreadA =
        JsonPath.read(
            okBody(perform(get("/notifications/unread-count"), aToken, null)), "$.data.count");
    assertThat(unreadA).isGreaterThanOrEqualTo(1);

    // A second scan must not remind twice.
    okBody(perform(post("/ops/jobs/{id}/execute", jobId), adminToken, null));
    Integer reminders2 =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM sys_notification WHERE receiver_id = ? AND title LIKE '审批超时提醒：%'",
            Integer.class, Long.parseLong(aId));
    assertThat(reminders2).isEqualTo(1);

    String autoDetail = detail(adminToken, Long.parseLong(autoInstanceId));
    assertThat((String) JsonPath.read(autoDetail, "$.data.instance.status")).isEqualTo("APPROVED");
    Map<String, Object> autoExec = node(autoDetail, "timeout");
    assertThat((String) autoExec.get("status")).isEqualTo("APPROVED");
    assertThat(autoExec.get("timeoutAt")).isNotNull();
    assertThat(list(autoDetail, "$.data.tasks[*].status")).containsExactly("CANCELED");
    assertThat(list(autoDetail, "$.data.records[*].action")).contains("TIMEOUT_APPROVE");
    assertThat(eventCapture.has("NODE_TIMEOUT_REMIND")).isTrue();
    assertThat(eventCapture.has("NODE_TIMEOUT_AUTO_APPROVE")).isTrue();
    assertThat(eventCapture.has("INSTANCE_APPROVED")).isTrue();
  }

  // ------------------------------------------------------------------ approver rules

  @Test
  void approverRulesResolveUserRoleDeptLeaderStarterManagerAndFormField() throws Exception {
    Map<String, Object> roleRule = new LinkedHashMap<>();
    roleRule.put("type", "ROLE");
    roleRule.put("roleCode", "S8_APPROVERS");
    Map<String, Object> deptRule = new LinkedHashMap<>();
    deptRule.put("type", "DEPT_LEADER");
    Map<String, Object> managerRule = new LinkedHashMap<>();
    managerRule.put("type", "STARTER_MANAGER");
    Map<String, Object> formRule = new LinkedHashMap<>();
    formRule.put("type", "FORM_FIELD");
    formRule.put("field", "approverId");

    Map<String, Object> def =
        definition(
            "TO_STARTER",
            List.of(
                nStart("start"),
                nApproval("byUser", "指定人", "ANY", userRule(aId)),
                nApproval("byRole", "角色", "ANY", roleRule),
                nApproval("byDept", "部门负责人", "ANY", deptRule),
                nApproval("byManager", "发起人上级", "ANY", managerRule),
                nApproval("byForm", "表单字段", "ANY", formRule),
                nEnd("end")),
            List.of(
                edge("start", "byUser"),
                edge("byUser", "byRole"),
                edge("byRole", "byDept"),
                edge("byDept", "byManager"),
                edge("byManager", "byForm"),
                edge("byForm", "end")));
    createAndPublish("s8_rules", "S8 审批人规则", def);

    String started =
        startInstance(
            starterToken, "s8_rules", "S8-RULES-1", "审批人规则", Map.of("approverId", cId), Map.of());
    assertThat(taskId(started, "byUser", aId, "PENDING")).isNotBlank();

    String atRole = approve(aToken, taskId(started, "byUser", aId, "PENDING"));
    List<Map<String, Object>> roleTasks = JsonPath.read(atRole, "$.data.tasks");
    assertThat(
            roleTasks.stream()
                .filter(t -> "byRole".equals(t.get("nodeKey")))
                .map(t -> String.valueOf(t.get("assigneeId")))
                .sorted()
                .toList())
        .containsExactlyInAnyOrder(aId, bId, cId);
    assertThat(taskId(atRole, "byRole", aId, "PENDING")).isNotBlank();

    String atDept = approve(aToken, taskId(atRole, "byRole", aId, "PENDING"));
    assertThat(taskId(atDept, "byDept", aId, "PENDING")).isNotBlank();

    String atManager = approve(aToken, taskId(atDept, "byDept", aId, "PENDING"));
    assertThat(taskId(atManager, "byManager", aId, "PENDING")).isNotBlank();

    String atForm = approve(aToken, taskId(atManager, "byManager", aId, "PENDING"));
    assertThat(taskId(atForm, "byForm", cId, "PENDING")).isNotBlank();

    String done = approve(cToken, taskId(atForm, "byForm", cId, "PENDING"));
    assertThat((String) JsonPath.read(done, "$.data.instance.status")).isEqualTo("APPROVED");
  }

  // ------------------------------------------------------------------ definition
  // lifecycle/validation

  @Test
  void definitionLifecycleIsImmutableAfterPublishAndValidatesJson() throws Exception {
    Map<String, Object> valid =
        definition(
            "TO_STARTER",
            List.of(nStart("start"), nApproval("review", "审批", "ANY", userRule(aId)), nEnd("end")),
            List.of(edge("start", "review"), edge("review", "end")));
    String v1 = createDefinition("s8_lifecycle", "S8 生命周期", valid);
    String draft = okBody(perform(get("/workflow/definitions/{id}", v1), adminToken, null));
    assertThat((String) JsonPath.read(draft, "$.data.status")).isEqualTo("DRAFT");
    assertThat((Integer) JsonPath.read(draft, "$.data.definition.nodes.length()")).isEqualTo(3);

    // DRAFT is editable.
    Map<String, Object> edited = new LinkedHashMap<>(valid);
    edited.put("settings", Map.of("rejectPolicy", "TO_STARTER"));
    Map<String, Object> updateRequest = new LinkedHashMap<>();
    updateRequest.put("defKey", "s8_lifecycle");
    updateRequest.put("defName", "S8 生命周期2");
    updateRequest.put("definition", edited);
    okBody(perform(put("/workflow/definitions/{id}", v1), adminToken, updateRequest));
    assertThat(
            (String)
                JsonPath.read(
                    okBody(perform(get("/workflow/definitions/{id}", v1), adminToken, null)),
                    "$.data.defName"))
        .isEqualTo("S8 生命周期2");

    String published =
        okBody(perform(post("/workflow/definitions/{id}/publish", v1), adminToken, null));
    assertThat((String) JsonPath.read(published, "$.data.status")).isEqualTo("ACTIVE");

    // Immutable after publish: update/delete are rejected.
    MvcResult updateActive =
        perform(put("/workflow/definitions/{id}", v1), adminToken, updateRequest);
    assertStandardError(updateActive, 400);
    assertThat(messageOf(updateActive)).contains("不可变");
    MvcResult deleteActive = perform(delete("/workflow/definitions/{id}", v1), adminToken, null);
    assertStandardError(deleteActive, 400);
    assertThat(messageOf(deleteActive)).contains("不可变");

    // Same defKey creates a new version; publishing it archives the previous ACTIVE.
    String v2 = createDefinition("s8_lifecycle", "S8 生命周期 v2", valid);
    assertThat(
            (Integer)
                JsonPath.read(
                    okBody(perform(get("/workflow/definitions/{id}", v2), adminToken, null)),
                    "$.data.defVersion"))
        .isEqualTo(2);
    okBody(perform(post("/workflow/definitions/{id}/publish", v2), adminToken, null));
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT status FROM wf_def WHERE id = ?", String.class, Long.parseLong(v1)))
        .isEqualTo("ARCHIVED");
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM wf_def WHERE def_key = 's8_lifecycle' AND status = 'ACTIVE' AND deleted = 0",
                Integer.class))
        .isEqualTo(1);
    String list =
        okBody(
            perform(
                get("/workflow/definitions").param("defKey", "s8_lifecycle"), adminToken, null));
    assertThat(((Number) JsonPath.read(list, "$.data.total")).intValue()).isEqualTo(2);

    // Disable active -> no active definition -> starting is rejected.
    okBody(perform(post("/workflow/definitions/{id}/disable", v2), adminToken, null));
    MvcResult startDisabled =
        perform(
            post("/workflow/instances"),
            adminToken,
            startRequest("s8_lifecycle", "S8-LIFE-1", "生命周期", Map.of(), Map.of()));
    assertStandardError(startDisabled, 400);
    assertThat(messageOf(startDisabled)).contains("未发布或已停用");

    // Validation failures: no cycle (DAG only), start/end required, gateway default edge, bad DSL.
    Map<String, Object> cyclic = new LinkedHashMap<>();
    cyclic.put("nodes", List.of(nStart("start"), nCondition("gate", "网关"), nEnd("end")));
    cyclic.put(
        "edges",
        List.of(edge("start", "gate"), condEdge("gate", "start", "true"), edge("gate", "end")));
    assertStandardError(createDefinitionRaw("s8_bad_cycle", "S8 环", cyclic), 400);

    Map<String, Object> noStart = new LinkedHashMap<>();
    noStart.put("nodes", List.of(nApproval("review", "审批", "ANY", userRule(aId)), nEnd("end")));
    noStart.put("edges", List.of(edge("review", "end")));
    assertStandardError(createDefinitionRaw("s8_bad_nostart", "S8 无起点", noStart), 400);

    Map<String, Object> noDefault = new LinkedHashMap<>();
    noDefault.put(
        "nodes",
        List.of(
            nStart("start"),
            nCondition("gate", "网关"),
            nApproval("review", "审批", "ANY", userRule(aId)),
            nEnd("end")));
    noDefault.put(
        "edges",
        List.of(edge("start", "gate"), condEdge("gate", "review", "true"), edge("review", "end")));
    assertStandardError(createDefinitionRaw("s8_bad_nodefault", "S8 无默认边", noDefault), 400);

    Map<String, Object> badExpr = new LinkedHashMap<>();
    badExpr.put("nodes", List.of(nStart("start"), nCondition("gate", "网关"), nEnd("end")));
    badExpr.put(
        "edges",
        List.of(
            edge("start", "gate"), condEdge("gate", "end", "$amount >>> 1"), edge("gate", "end")));
    assertStandardError(createDefinitionRaw("s8_bad_expr", "S8 坏表达式", badExpr), 400);

    Map<String, Object> badRule = new LinkedHashMap<>();
    badRule.put("type", "NOT_A_RULE");
    Map<String, Object> badApprover = new LinkedHashMap<>();
    badApprover.put(
        "nodes", List.of(nStart("start"), nApproval("review", "审批", "ANY", badRule), nEnd("end")));
    badApprover.put("edges", List.of(edge("start", "review"), edge("review", "end")));
    assertStandardError(createDefinitionRaw("s8_bad_rule", "S8 坏规则", badApprover), 400);
  }

  @Test
  void workflowEndpointsRequirePermissions() throws Exception {
    String noPermRole = createRole("S8_NO_PERM", "S8 无权限", List.of());
    createUser("s8_noperm", 1L, List.of(Long.parseLong(noPermRole)));
    String noPerm = loginAccess("s8_noperm", PASSWORD);
    assertStandardError(perform(get("/workflow/definitions"), noPerm, null), 403);
    assertStandardError(perform(get("/workflow/instances"), noPerm, null), 403);
    assertStandardError(perform(get("/workflow/tasks/todo"), noPerm, null), 403);
    assertStandardError(
        perform(
            post("/workflow/instances"),
            noPerm,
            startRequest("anything", "S8-NOPERM-1", "无权限", Map.of(), Map.of())),
        403);
  }

  @Test
  void instanceListTodoDoneCountsAndFiltersWork() throws Exception {
    Map<String, Object> def =
        definition(
            "TO_STARTER",
            List.of(nStart("start"), nApproval("review", "审批", "ANY", userRule(aId)), nEnd("end")),
            List.of(edge("start", "review"), edge("review", "end")));
    createAndPublish("s8_inbox", "S8 收件箱", def);
    String started =
        startInstance(adminToken, "s8_inbox", "S8-INBOX-1", "S8 收件箱查询", Map.of(), Map.of());
    String instanceId = JsonPath.read(started, "$.data.instance.id");

    String list =
        okBody(
            perform(
                get("/workflow/instances")
                    .param("defKey", "s8_inbox")
                    .param("status", "RUNNING")
                    .param("keyword", "收件箱查询")
                    .param("mine", "true"),
                adminToken,
                null));
    assertThat(((Number) JsonPath.read(list, "$.data.total")).intValue()).isEqualTo(1);
    assertThat((String) JsonPath.read(list, "$.data.list[0].id")).isEqualTo(instanceId);
    assertThat((String) JsonPath.read(list, "$.data.list[0].startedByName")).isNotBlank();
    String notMine =
        okBody(
            perform(
                get("/workflow/instances").param("defKey", "s8_inbox").param("mine", "true"),
                aToken,
                null));
    assertThat(((Number) JsonPath.read(notMine, "$.data.total")).intValue()).isZero();

    String todo =
        okBody(perform(get("/workflow/tasks/todo").param("keyword", "收件箱查询"), aToken, null));
    assertThat(((Number) JsonPath.read(todo, "$.data.total")).intValue()).isEqualTo(1);
    assertThat((String) JsonPath.read(todo, "$.data.list[0].instanceTitle")).isEqualTo("S8 收件箱查询");
    assertThat((String) JsonPath.read(todo, "$.data.list[0].assigneeName")).isNotBlank();
    String countsBefore = okBody(perform(get("/workflow/tasks/counts"), aToken, null));
    assertThat(((Number) JsonPath.read(countsBefore, "$.data.todo")).longValue())
        .isGreaterThanOrEqualTo(1L);

    String taskId = taskId(started, "review", aId, "PENDING");
    approve(aToken, taskId);

    String done =
        okBody(perform(get("/workflow/tasks/done").param("keyword", "收件箱查询"), aToken, null));
    assertThat(((Number) JsonPath.read(done, "$.data.total")).intValue()).isEqualTo(1);
    assertThat((String) JsonPath.read(done, "$.data.list[0].status")).isEqualTo("APPROVED");
    String todoAfter =
        okBody(perform(get("/workflow/tasks/todo").param("keyword", "收件箱查询"), aToken, null));
    assertThat(((Number) JsonPath.read(todoAfter, "$.data.total")).intValue()).isZero();
    String countsAfter = okBody(perform(get("/workflow/tasks/counts"), aToken, null));
    assertThat(((Number) JsonPath.read(countsAfter, "$.data.done")).longValue())
        .isGreaterThanOrEqualTo(1L);

    String approvedList =
        okBody(
            perform(
                get("/workflow/instances").param("defKey", "s8_inbox").param("status", "APPROVED"),
                adminToken,
                null));
    assertThat(((Number) JsonPath.read(approvedList, "$.data.total")).intValue()).isEqualTo(1);
    assertThat((String) JsonPath.read(approvedList, "$.data.list[0].status")).isEqualTo("APPROVED");
    MvcResult badTime =
        perform(get("/workflow/instances").param("startTime", "2026/01/01"), adminToken, null);
    assertStandardError(badTime, 400);
  }

  // ------------------------------------------------------------------ helpers

  private String createAndPublish(String key, String name, Map<String, Object> def)
      throws Exception {
    String id = createDefinition(key, name, def);
    okBody(perform(post("/workflow/definitions/{id}/publish", id), adminToken, null));
    return id;
  }

  private String createDefinition(String key, String name, Map<String, Object> def)
      throws Exception {
    String body = okBody(createDefinitionRaw(key, name, def));
    return JsonPath.read(body, "$.data.id");
  }

  private MvcResult createDefinitionRaw(String key, String name, Map<String, Object> def)
      throws Exception {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("defKey", key);
    payload.put("defName", name);
    payload.put("definition", def);
    payload.put("remark", "Stage 8 test");
    return perform(post("/workflow/definitions"), adminToken, payload);
  }

  private Map<String, Object> definition(
      String rejectPolicy, List<Map<String, Object>> nodes, List<Map<String, Object>> edges) {
    Map<String, Object> def = new LinkedHashMap<>();
    def.put("nodes", nodes);
    def.put("edges", edges);
    def.put("settings", Map.of("rejectPolicy", rejectPolicy));
    return def;
  }

  private Map<String, Object> nStart(String key) {
    Map<String, Object> node = baseNode(key, "start", "START");
    return node;
  }

  private Map<String, Object> nEnd(String key) {
    return baseNode(key, "end", "END");
  }

  private Map<String, Object> nCondition(String key, String name) {
    return baseNode(key, name, "CONDITION");
  }

  private Map<String, Object> baseNode(String key, String name, String type) {
    Map<String, Object> node = new LinkedHashMap<>();
    node.put("key", key);
    node.put("name", name);
    node.put("type", type);
    return node;
  }

  private Map<String, Object> nApproval(
      String key, String name, String mode, Map<String, Object> rule) {
    return nApproval(key, name, mode, rule, null, null);
  }

  private Map<String, Object> nApproval(
      String key,
      String name,
      String mode,
      Map<String, Object> rule,
      Integer timeoutSeconds,
      String timeoutAction) {
    Map<String, Object> node = baseNode(key, name, "APPROVAL");
    node.put("approvalMode", mode);
    node.put("approver", rule);
    if (timeoutSeconds != null) {
      node.put("timeoutSeconds", timeoutSeconds);
      node.put("timeoutAction", timeoutAction);
    }
    return node;
  }

  private Map<String, Object> userRule(String... userIds) {
    Map<String, Object> rule = new LinkedHashMap<>();
    rule.put("type", "USER");
    rule.put("userIds", List.of(userIds));
    return rule;
  }

  private Map<String, Object> edge(String from, String to) {
    Map<String, Object> edge = new LinkedHashMap<>();
    edge.put("from", from);
    edge.put("to", to);
    return edge;
  }

  private Map<String, Object> condEdge(String from, String to, String condition) {
    Map<String, Object> edge = edge(from, to);
    edge.put("condition", condition);
    return edge;
  }

  private Map<String, Object> startRequest(
      String defKey,
      String businessKey,
      String title,
      Map<String, Object> formData,
      Map<String, Object> variables) {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("defKey", defKey);
    payload.put("businessKey", businessKey);
    payload.put("title", title);
    payload.put("formData", formData);
    payload.put("variables", variables);
    return payload;
  }

  private String startInstance(
      String token,
      String defKey,
      String businessKey,
      String title,
      Map<String, Object> formData,
      Map<String, Object> variables)
      throws Exception {
    String body =
        okBody(
            perform(
                post("/workflow/instances"),
                token,
                startRequest(defKey, businessKey, title, formData, variables)));
    return body;
  }

  private String approve(String token, String taskId) throws Exception {
    return okBody(
        perform(post("/workflow/tasks/{id}/approve", taskId), token, Map.of("comment", "同意")));
  }

  private String detail(String token, long instanceId) throws Exception {
    return okBody(perform(get("/workflow/instances/{id}", instanceId), token, null));
  }

  @SuppressWarnings("unchecked")
  private List<Object> list(String detailJson, String path) {
    return (List<Object>) JsonPath.read(detailJson, path);
  }

  private Map<String, Object> node(String detailJson, String nodeKey) throws Exception {
    List<Map<String, Object>> nodes = JsonPath.read(detailJson, "$.data.nodes");
    return nodes.stream()
        .filter(n -> nodeKey.equals(n.get("nodeKey")))
        .reduce((first, second) -> second)
        .orElseThrow(() -> new AssertionError("node not found: " + nodeKey));
  }

  private Map<String, Object> nodeIndex(String detailJson, String nodeKey, int visitNo)
      throws Exception {
    List<Map<String, Object>> nodes = JsonPath.read(detailJson, "$.data.nodes");
    return nodes.stream()
        .filter(
            n ->
                nodeKey.equals(n.get("nodeKey"))
                    && String.valueOf(n.get("visitNo")).equals(String.valueOf(visitNo)))
        .findFirst()
        .orElse(null);
  }

  private Map<String, Object> task(String detailJson, String taskId) throws Exception {
    List<Map<String, Object>> tasks = JsonPath.read(detailJson, "$.data.tasks");
    return tasks.stream()
        .filter(t -> taskId.equals(String.valueOf(t.get("id"))))
        .findFirst()
        .orElseThrow(() -> new AssertionError("task not found: " + taskId));
  }

  private String taskStatus(String detailJson, String taskId) throws Exception {
    return String.valueOf(task(detailJson, taskId).get("status"));
  }

  private String taskId(String detailJson, String nodeKey, String assigneeId, String status)
      throws Exception {
    List<Map<String, Object>> tasks = JsonPath.read(detailJson, "$.data.tasks");
    return tasks.stream()
        .filter(
            t ->
                nodeKey.equals(t.get("nodeKey"))
                    && String.valueOf(t.get("assigneeId")).equals(assigneeId)
                    && status.equals(t.get("status")))
        .map(t -> String.valueOf(t.get("id")))
        .findFirst()
        .orElseThrow(
            () ->
                new AssertionError(
                    "task not found: node="
                        + nodeKey
                        + " assignee="
                        + assigneeId
                        + " status="
                        + status
                        + " in "
                        + detailJson));
  }

  private MvcResult perform(
      MockHttpServletRequestBuilder builder, String accessToken, Object payload) throws Exception {
    if (accessToken != null) {
      builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
    }
    if (payload != null) {
      builder
          .contentType(MediaType.APPLICATION_JSON)
          .content(jsonMapper.writeValueAsString(payload));
    }
    return mockMvc.perform(builder).andReturn();
  }

  private String okBody(MvcResult result) throws Exception {
    assertThat(result.getResponse().getStatus())
        .as(result.getResponse().getContentAsString())
        .isEqualTo(200);
    String raw = result.getResponse().getContentAsString();
    @SuppressWarnings("unchecked")
    Map<String, Object> body = jsonMapper.readValue(raw, Map.class);
    assertThat(body.get("code")).isEqualTo(0);
    return raw;
  }

  private void assertStandardError(MvcResult result, int expectedStatus) throws Exception {
    assertThat(result.getResponse().getStatus())
        .as(result.getResponse().getContentAsString())
        .isEqualTo(expectedStatus);
    @SuppressWarnings("unchecked")
    Map<String, Object> body =
        jsonMapper.readValue(result.getResponse().getContentAsString(), Map.class);
    assertThat(body).containsKeys("code", "message", "data", "traceId");
    assertThat(body.get("code")).isEqualTo(expectedStatus);
  }

  private String messageOf(MvcResult result) throws Exception {
    @SuppressWarnings("unchecked")
    Map<String, Object> body =
        jsonMapper.readValue(result.getResponse().getContentAsString(), Map.class);
    return String.valueOf(body.get("message"));
  }

  private String loginAccess(String username, String password) throws Exception {
    String uuid = UUID.randomUUID().toString();
    authStore.storeCaptcha(uuid, "AB12", Duration.ofMinutes(2));
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("username", username);
    payload.put("password", password);
    payload.put("uuid", uuid);
    payload.put("code", "ab12");
    MvcResult result = perform(post("/auth/login"), null, payload);
    if (result.getResponse().getStatus() != 200) {
      throw new AssertionError(
          "login failed: "
              + result.getResponse().getStatus()
              + " "
              + result.getResponse().getContentAsString());
    }
    return JsonPath.read(result.getResponse().getContentAsString(), "$.data.accessToken");
  }

  private String createRole(String code, String name, List<Long> permissionIds) throws Exception {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("roleCode", code);
    payload.put("roleName", name);
    String body = okBody(perform(post("/system/roles"), adminToken, payload));
    String id = JsonPath.read(body, "$.data.id");
    if (!permissionIds.isEmpty()) {
      okBody(
          perform(
              put("/system/roles/{id}/permissions", id),
              adminToken,
              Map.of("permissionIds", permissionIds)));
    }
    return id;
  }

  private String createUser(String username, long deptId, List<Long> roleIds) throws Exception {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("username", username);
    payload.put("password", PASSWORD);
    payload.put("nickname", username);
    payload.put("deptId", deptId);
    payload.put("roleIds", roleIds);
    String body = okBody(perform(post("/system/users"), adminToken, payload));
    return JsonPath.read(body, "$.data.id");
  }

  private void cleanup() {
    jdbcTemplate.update("DELETE FROM wf_task_record");
    jdbcTemplate.update("DELETE FROM wf_task");
    jdbcTemplate.update("DELETE FROM wf_node_exec");
    jdbcTemplate.update("DELETE FROM wf_instance");
    jdbcTemplate.update("DELETE FROM wf_def");
    jdbcTemplate.update("DELETE FROM sys_notification");
    jdbcTemplate.update("DELETE FROM sys_notification_preference");
    jdbcTemplate.update(
        "DELETE FROM sys_job WHERE job_name LIKE 'S8 %' OR invoke_target = 'workflow.timeout.scan'");
    jdbcTemplate.update(
        "DELETE FROM sys_user_role WHERE user_id IN (SELECT id FROM sys_user WHERE username LIKE 's8_%')");
    jdbcTemplate.update("DELETE FROM sys_user WHERE username LIKE 's8_%'");
    jdbcTemplate.update(
        "DELETE FROM sys_role_permission WHERE role_id IN (SELECT id FROM sys_role WHERE role_code LIKE 'S8_%')");
    jdbcTemplate.update(
        "DELETE FROM sys_role_menu WHERE role_id IN (SELECT id FROM sys_role WHERE role_code LIKE 'S8_%')");
    jdbcTemplate.update("DELETE FROM sys_role WHERE role_code LIKE 'S8_%'");
    jdbcTemplate.update("DELETE FROM sys_dept WHERE dept_name LIKE 'S8-%'");
  }
}
