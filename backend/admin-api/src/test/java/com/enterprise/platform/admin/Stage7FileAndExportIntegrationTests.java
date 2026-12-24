package com.enterprise.platform.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.file.config.FileProperties;
import com.enterprise.platform.file.service.FileUrlSigner;
import com.enterprise.platform.file.storage.FileStorage;
import com.enterprise.platform.iam.store.AuthStore;
import com.enterprise.platform.iam.store.InMemoryAuthStore;
import com.jayway.jsonpath.JsonPath;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

/** Stage 7 backend integration tests: multipart upload, instant upload, signed URLs, export. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Stage7FileAndExportIntegrationTests {

  @Autowired private MockMvc mockMvc;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private AuthStore authStore;
  @Autowired private JsonMapper jsonMapper;
  @Autowired private FileStorage fileStorage;
  @Autowired private FileProperties fileProperties;
  @Autowired private FileUrlSigner fileUrlSigner;

  @BeforeEach
  void setUp() {
    TenantContext.clear();
    if (authStore instanceof InMemoryAuthStore memory) {
      memory.clear();
    }
    cleanup();
  }

  @AfterEach
  void tearDown() {
    TenantContext.clear();
    if (authStore instanceof InMemoryAuthStore memory) {
      memory.clear();
    }
    cleanup();
  }

  // ------------------------------------------------------------------ multipart

  @Test
  void multipartUploadResumesWithUploadedPartListThenDedupesBySha256() throws Exception {
    String admin = adminToken();
    byte[] data = new byte[3000];
    for (int i = 0; i < data.length; i++) {
      data[i] = (byte) (i % 251);
    }
    String sha = sha256(data);

    Map<String, Object> init = new LinkedHashMap<>();
    init.put("fileName", "s7-report.txt");
    init.put("fileSize", data.length);
    init.put("contentType", "text/plain");
    init.put("chunkSize", 1024);
    init.put("sha256", sha);
    String initBody = okBody(perform(post("/files/uploads/multipart"), admin, init));
    assertThat((Boolean) JsonPath.read(initBody, "$.data.instant")).isFalse();
    assertThat(((Number) JsonPath.read(initBody, "$.data.totalChunks")).intValue()).isEqualTo(3);
    String uploadId = JsonPath.read(initBody, "$.data.uploadId");
    String fileId = JsonPath.read(initBody, "$.data.fileId");

    // Upload parts 1 and 3 only: the progress endpoint must report a resumable state.
    assertThat(putPart(admin, uploadId, 1, slice(data, 0, 1024)).getResponse().getStatus())
        .isEqualTo(200);
    assertThat(putPart(admin, uploadId, 3, slice(data, 2048, 3000)).getResponse().getStatus())
        .isEqualTo(200);
    String progress = okBody(perform(get("/files/uploads/{id}", uploadId), admin, null));
    assertThat((List<?>) JsonPath.read(progress, "$.data.uploadedParts")).hasSize(2);
    assertThat((List<Integer>) JsonPath.read(progress, "$.data.uploadedParts[*].partNumber"))
        .containsExactly(1, 3);

    MvcResult incomplete =
        perform(post("/files/uploads/{id}/complete", uploadId), admin, Map.of("sha256", sha));
    assertStandardError(incomplete, 400);
    assertThat(messageOf(incomplete)).contains("缺少分片").contains("2");

    // Retrying a part is allowed and overwrites it.
    assertThat(putPart(admin, uploadId, 2, slice(data, 1024, 2048)).getResponse().getStatus())
        .isEqualTo(200);
    assertThat(putPart(admin, uploadId, 1, slice(data, 0, 1024)).getResponse().getStatus())
        .isEqualTo(200);

    String completed =
        okBody(
            perform(post("/files/uploads/{id}/complete", uploadId), admin, Map.of("sha256", sha)));
    assertThat((Boolean) JsonPath.read(completed, "$.data.duplicate")).isFalse();
    assertThat((String) JsonPath.read(completed, "$.data.file.id")).isEqualTo(fileId);
    assertThat((String) JsonPath.read(completed, "$.data.file.sha256")).isEqualTo(sha);
    assertThat((String) JsonPath.read(completed, "$.data.file.uploadStatus")).isEqualTo("SUCCESS");
    assertThat(
            Long.parseLong(
                String.valueOf((Object) JsonPath.read(completed, "$.data.file.fileSize"))))
        .isEqualTo(3000L);

    // sha256 already uploaded -> instant (秒传) returns the same file without a new session.
    String second = okBody(perform(post("/files/uploads/multipart"), admin, init));
    assertThat((Boolean) JsonPath.read(second, "$.data.instant")).isTrue();
    assertThat((String) JsonPath.read(second, "$.data.file.id")).isEqualTo(fileId);
    assertThat((Object) JsonPath.read(second, "$.data.uploadId")).isNull();
  }

  @Test
  void uploadValidationRejectsIllegalTypeOversizeBadChunkAndBadPartSize() throws Exception {
    String admin = adminToken();

    assertThat(
            messageOf(
                perform(
                    post("/files/uploads/multipart"),
                    admin,
                    multipart("virus.exe", 100L, "application/octet-stream", null, 1024L))))
        .contains("不支持的文件类型");

    assertThat(
            messageOf(
                perform(
                    post("/files/uploads/multipart"),
                    admin,
                    multipart("big.txt", 1_073_741_824L + 1, "text/plain", null, 1024L))))
        .contains("超过上限");

    assertThat(
            messageOf(
                perform(
                    post("/files/uploads/multipart"),
                    admin,
                    multipart("a.txt", 10L, "application/x-msdownload", null, 1024L))))
        .contains("不支持的文件类型");

    assertThat(
            messageOf(
                perform(
                    post("/files/uploads/multipart"),
                    admin,
                    multipart("a.txt", 10L, "text/plain", null, 512L))))
        .contains("分片大小必须");

    assertThat(
            messageOf(
                perform(
                    post("/files/uploads/multipart"),
                    admin,
                    multipart("a.txt", 10L, "text/plain", "not-a-sha", 1024L))))
        .contains("sha256");

    // Bad part size and out-of-range part number are rejected by the backend.
    String init =
        okBody(
            perform(
                post("/files/uploads/multipart"),
                admin,
                multipart("a.txt", 3000L, "text/plain", null, 1024L)));
    String uploadId = JsonPath.read(init, "$.data.uploadId");
    MvcResult badSize = putPart(admin, uploadId, 1, new byte[100]);
    assertStandardError(badSize, 400);
    assertThat(messageOf(badSize)).contains("分片大小不正确");
    MvcResult outOfRange = putPart(admin, uploadId, 4, new byte[1024]);
    assertStandardError(outOfRange, 400);
    assertThat(messageOf(outOfRange)).contains("越界");
  }

  @Test
  void directPresignedUploadIsConfirmedIntoFileRecord() throws Exception {
    String admin = adminToken();
    byte[] data = "stage7 direct upload payload".getBytes(StandardCharsets.UTF_8);
    Map<String, Object> request = new LinkedHashMap<>();
    request.put("fileName", "s7-direct.txt");
    request.put("fileSize", data.length);
    request.put("contentType", "text/plain");
    String presign = okBody(perform(post("/files/uploads/direct"), admin, request));
    assertThat((Boolean) JsonPath.read(presign, "$.data.instant")).isFalse();
    assertThat((String) JsonPath.read(presign, "$.data.method")).isEqualTo("PUT");
    assertThat((String) JsonPath.read(presign, "$.data.uploadUrl")).startsWith("memory://put/");
    assertThat((String) JsonPath.read(presign, "$.data.headers.Content-Type"))
        .isEqualTo("text/plain");
    String uploadId = JsonPath.read(presign, "$.data.uploadId");
    String objectKey = JsonPath.read(presign, "$.data.objectKey");

    // Simulate the browser's direct PUT to the pre-signed URL.
    fileStorage.putObject(fileProperties.minio().bucket(), objectKey, data, "text/plain");
    String confirm =
        okBody(
            perform(
                post("/files/uploads/{id}/complete", uploadId),
                admin,
                Map.of("sha256", sha256(data))));
    String fileId = JsonPath.read(confirm, "$.data.file.id");
    assertThat((String) JsonPath.read(confirm, "$.data.file.originalName"))
        .isEqualTo("s7-direct.txt");
    String detail = okBody(perform(get("/files/{id}", fileId), admin, null));
    assertThat((String) JsonPath.read(detail, "$.data.uploadStatus")).isEqualTo("SUCCESS");

    // Wrong declared sha256 is rejected and does not produce a SUCCESS file.
    String presign2 = okBody(perform(post("/files/uploads/direct"), admin, request));
    String uploadId2 = JsonPath.read(presign2, "$.data.uploadId");
    String objectKey2 = JsonPath.read(presign2, "$.data.objectKey");
    fileStorage.putObject(fileProperties.minio().bucket(), objectKey2, data, "text/plain");
    byte[] other = "other".getBytes(StandardCharsets.UTF_8);
    MvcResult mismatch =
        perform(
            post("/files/uploads/{id}/complete", uploadId2),
            admin,
            Map.of("sha256", sha256(other)));
    assertStandardError(mismatch, 400);
    assertThat(messageOf(mismatch)).contains("SHA-256");
  }

  // ------------------------------------------------------------------ download / thumbnail

  @Test
  void signedDownloadUrlWorksThenExpiresAndRejectsTampering() throws Exception {
    String admin = adminToken();
    byte[] data = "signed download payload".getBytes(StandardCharsets.UTF_8);
    String fileId = uploadSimple(admin, "s7-download.txt", "text/plain", data);

    String body = okBody(perform(get("/files/{id}/download", fileId), admin, null));
    String url = JsonPath.read(body, "$.data.url");
    assertThat(url).startsWith("/api/files/signed-download?");
    assertThat(((Number) JsonPath.read(body, "$.data.expiresInSeconds")).longValue())
        .isEqualTo(fileProperties.downloadUrlSeconds());

    MvcResult ok = mockMvc.perform(get(url.replaceFirst("^/api", ""))).andReturn();
    assertThat(ok.getResponse().getStatus()).isEqualTo(200);
    assertThat(ok.getResponse().getContentAsByteArray()).isEqualTo(data);
    assertThat(ok.getResponse().getContentType()).startsWith("text/plain");

    String tampered = url.replaceFirst("signature=([0-9a-f]+)", "signature=deadbeef");
    MvcResult bad = mockMvc.perform(get(tampered.replaceFirst("^/api", ""))).andReturn();
    assertStandardError(bad, 403);
    assertThat(messageOf(bad)).contains("下载链接无效");

    // A URL signed for the past (same canonical HMAC) is rejected with 403.
    String expired =
        fileUrlSigner
            .sign(1L, Long.parseLong(fileId), null, null, null, Duration.ofSeconds(-5))
            .url()
            .replaceFirst("^/api", "");
    MvcResult late = mockMvc.perform(get(expired)).andReturn();
    assertStandardError(late, 403);
    assertThat(messageOf(late)).contains("已过期");
  }

  @Test
  void thumbnailIsGeneratedFromImageAndReturnedAsSignedPng() throws Exception {
    String admin = adminToken();
    BufferedImage source = new BufferedImage(40, 20, BufferedImage.TYPE_INT_RGB);
    ByteArrayOutputStream png = new ByteArrayOutputStream();
    ImageIO.write(source, "png", png);
    String fileId = uploadSimple(admin, "s7-image.png", "image/png", png.toByteArray());

    String body =
        okBody(
            perform(
                get("/files/{id}/thumbnail", fileId).param("width", "20").param("height", "20"),
                admin,
                null));
    String url = JsonPath.read(body, "$.data.url");
    assertThat(url).startsWith("/api/files/signed-download?");
    assertThat(url).contains("variant=thumb");
    MvcResult imageResult = mockMvc.perform(get(url.replaceFirst("^/api", ""))).andReturn();
    assertThat(imageResult.getResponse().getStatus()).isEqualTo(200);
    assertThat(imageResult.getResponse().getContentType()).isEqualTo("image/png");
    BufferedImage thumb =
        ImageIO.read(new ByteArrayInputStream(imageResult.getResponse().getContentAsByteArray()));
    assertThat(thumb).isNotNull();
    assertThat(thumb.getWidth()).isLessThanOrEqualTo(20);
    assertThat(thumb.getHeight()).isLessThanOrEqualTo(20);
    assertThat(thumb.getWidth()).isGreaterThan(0);

    // Size bounds and non-image files are rejected.
    assertStandardError(
        perform(get("/files/{id}/thumbnail", fileId).param("width", "5000"), admin, null), 400);
    String textId =
        uploadSimple(
            admin, "s7-not-image.txt", "text/plain", "hello".getBytes(StandardCharsets.UTF_8));
    assertStandardError(perform(get("/files/{id}/thumbnail", textId), admin, null), 400);
  }

  // ------------------------------------------------------------------ recycle bin

  @Test
  void recycleBinSupportsLogicalDeleteRestoreAndHardPurge() throws Exception {
    String admin = adminToken();
    byte[] data = "recycle me".getBytes(StandardCharsets.UTF_8);
    String fileId = uploadSimple(admin, "s7-recycle.txt", "text/plain", data);

    okBody(perform(delete("/files/{id}", fileId), admin, null));
    String list = okBody(perform(get("/files").param("keyword", "s7-recycle"), admin, null));
    assertThat((List<?>) JsonPath.read(list, "$.data.list")).isEmpty();
    String trash = okBody(perform(get("/files/trash").param("keyword", "s7-recycle"), admin, null));
    assertThat((List<?>) JsonPath.read(trash, "$.data.list")).hasSize(1);
    assertStandardError(perform(get("/files/{id}", fileId), admin, null), 404);

    String restored = okBody(perform(post("/files/{id}/restore", fileId), admin, null));
    assertThat((String) JsonPath.read(restored, "$.data.id")).isEqualTo(fileId);
    String listAfter = okBody(perform(get("/files").param("keyword", "s7-recycle"), admin, null));
    assertThat((List<?>) JsonPath.read(listAfter, "$.data.list")).hasSize(1);

    // Purging an active file must be refused: move to recycle bin first.
    assertStandardError(perform(delete("/files/{id}/purge", fileId), admin, null), 404);

    okBody(perform(delete("/files/{id}", fileId), admin, null));
    okBody(perform(delete("/files/{id}/purge", fileId), admin, null));
    String trashAfter =
        okBody(perform(get("/files/trash").param("keyword", "s7-recycle"), admin, null));
    assertThat((List<?>) JsonPath.read(trashAfter, "$.data.list")).isEmpty();
    assertStandardError(perform(get("/files/{id}", fileId), admin, null), 404);
  }

  // ------------------------------------------------------------------ exports

  @Test
  void auditAndLoginLogExportsAreMaskedXlsxAttachments() throws Exception {
    String admin = adminToken();
    jdbcTemplate.update(
        "INSERT INTO sys_audit_log (id, tenant_id, trace_id, user_id, username, module, resource,"
            + " action, http_method, request_uri, request_params, success, error_msg, ip, user_agent,"
            + " duration_ms, created_at, deleted, version) VALUES (?, 1, 's7-trace', 1, 'admin',"
            + " 's7-export', 'sys_config', 'update', 'PUT', '/system/configs/1', ?, 0, ?, '127.0.0.1',"
            + " 'JUnit', 12, CURRENT_TIMESTAMP, 0, 0)",
        990001L,
        "{\"password\":\"SuperSecret123\",\"mobile\":\"13812345678\"}",
        "登录失败 13812345678");

    MvcResult audit =
        mockMvc
            .perform(
                get("/system/audit-logs/export")
                    .param("module", "s7-export")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
            .andReturn();
    assertThat(audit.getResponse().getStatus()).isEqualTo(200);
    assertThat(audit.getResponse().getContentType())
        .isEqualTo("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
    assertThat(audit.getResponse().getHeader(HttpHeaders.CONTENT_DISPOSITION))
        .contains("attachment")
        .contains(".xlsx");
    String auditText = xlsxText(audit.getResponse().getContentAsByteArray());
    assertThat(auditText)
        .contains("audit-logs")
        .contains("s7-export")
        .contains("***")
        .doesNotContain("SuperSecret123")
        .doesNotContain("13812345678");

    jdbcTemplate.update(
        "INSERT INTO sys_login_log (id, tenant_id, user_id, username, login_type, success, ip,"
            + " user_agent, message, created_at, deleted, version) VALUES (?, 1, 1, 's7_export_user',"
            + " 'PASSWORD', 0, '127.0.0.1', 'JUnit', ?, CURRENT_TIMESTAMP, 0, 0)",
        990002L,
        "手机号 13900002222 验证码错误");

    MvcResult login =
        mockMvc
            .perform(
                get("/system/login-logs/export")
                    .param("username", "s7_export_user")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
            .andReturn();
    assertThat(login.getResponse().getStatus()).isEqualTo(200);
    assertThat(login.getResponse().getContentType())
        .isEqualTo("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
    String loginText = xlsxText(login.getResponse().getContentAsByteArray());
    assertThat(loginText)
        .contains("login-logs")
        .contains("s7_export_user")
        .contains("***")
        .doesNotContain("13900002222");
  }

  @Test
  void exportEndpointsRequireExportPermissionButListPermissionCanRead() throws Exception {
    String admin = adminToken();
    String roleId = createRole(admin, "S7_EXPORT_ONLY", "S7 仅可查看日志");
    assignPermissions(admin, roleId, List.of(33L, 34L));
    createUser(admin, "s7_log_viewer", "Stage7@123", List.of(Long.parseLong(roleId)));
    String viewer = loginAccess("s7_log_viewer", "Stage7@123");

    assertThat(
            mockMvc
                .perform(
                    get("/system/audit-logs").header(HttpHeaders.AUTHORIZATION, "Bearer " + viewer))
                .andReturn()
                .getResponse()
                .getStatus())
        .isEqualTo(200);
    MvcResult denied =
        mockMvc
            .perform(
                get("/system/audit-logs/export")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + viewer))
            .andReturn();
    assertStandardError(denied, 403);
    MvcResult deniedLogin =
        mockMvc
            .perform(
                get("/system/login-logs/export")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + viewer))
            .andReturn();
    assertStandardError(deniedLogin, 403);
  }

  // ------------------------------------------------------------------ helpers

  private String uploadSimple(String token, String name, String contentType, byte[] data)
      throws Exception {
    Map<String, Object> init = new LinkedHashMap<>();
    init.put("fileName", name);
    init.put("fileSize", data.length);
    init.put("contentType", contentType);
    init.put("chunkSize", 1024);
    init.put("sha256", sha256(data));
    String initBody = okBody(perform(post("/files/uploads/multipart"), token, init));
    String uploadId = JsonPath.read(initBody, "$.data.uploadId");
    int total = ((Number) JsonPath.read(initBody, "$.data.totalChunks")).intValue();
    for (int part = 1; part <= total; part++) {
      byte[] chunk = slice(data, (part - 1) * 1024, Math.min(part * 1024, data.length));
      assertThat(putPart(token, uploadId, part, chunk).getResponse().getStatus())
          .as("part " + part)
          .isEqualTo(200);
    }
    String completed =
        okBody(
            perform(
                post("/files/uploads/{id}/complete", uploadId),
                token,
                Map.of("sha256", sha256(data))));
    return JsonPath.read(completed, "$.data.file.id");
  }

  private MvcResult putPart(String token, String uploadId, int part, byte[] data) throws Exception {
    MockHttpServletRequestBuilder builder =
        put("/files/uploads/{uploadId}/parts/{partNumber}", uploadId, part)
            .contentType(MediaType.APPLICATION_OCTET_STREAM)
            .content(data)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    return mockMvc.perform(builder).andReturn();
  }

  private Map<String, Object> multipart(
      String name, long size, String contentType, String sha, long chunkSize) {
    Map<String, Object> init = new LinkedHashMap<>();
    init.put("fileName", name);
    init.put("fileSize", size);
    init.put("contentType", contentType);
    if (sha != null) {
      init.put("sha256", sha);
    }
    init.put("chunkSize", chunkSize);
    return init;
  }

  private byte[] slice(byte[] data, int from, int to) {
    return java.util.Arrays.copyOfRange(data, from, to);
  }

  private String sha256(byte[] data) throws Exception {
    return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
  }

  private String xlsxText(byte[] bytes) throws Exception {
    StringBuilder text = new StringBuilder();
    try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
      Sheet sheet = workbook.getSheetAt(0);
      text.append(sheet.getSheetName()).append('\n');
      for (Row row : sheet) {
        for (Cell cell : row) {
          text.append(cell.toString()).append('|');
        }
        text.append('\n');
      }
    }
    return text.toString();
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

  private String adminToken() throws Exception {
    return loginAccess("admin", "Admin@123456");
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

  private String createRole(String admin, String code, String name) throws Exception {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("roleCode", code);
    payload.put("roleName", name);
    String body = okBody(perform(post("/system/roles"), admin, payload));
    return JsonPath.read(body, "$.data.id");
  }

  private String createUser(String admin, String username, String password, List<Long> roleIds)
      throws Exception {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("username", username);
    payload.put("password", password);
    payload.put("nickname", username);
    payload.put("deptId", 1L);
    payload.put("roleIds", roleIds);
    String body = okBody(perform(post("/system/users"), admin, payload));
    return JsonPath.read(body, "$.data.id");
  }

  private void assignPermissions(String admin, String roleId, List<Long> permissionIds)
      throws Exception {
    MvcResult result =
        perform(
            put("/system/roles/{id}/permissions", roleId),
            admin,
            Map.of("permissionIds", permissionIds));
    assertThat(result.getResponse().getStatus()).isEqualTo(200);
  }

  private void cleanup() {
    jdbcTemplate.update("DELETE FROM sys_file_upload");
    jdbcTemplate.update("DELETE FROM sys_file");
    jdbcTemplate.update("DELETE FROM sys_audit_log WHERE module LIKE 's7-%'");
    jdbcTemplate.update("DELETE FROM sys_login_log WHERE username LIKE 's7_%'");
    jdbcTemplate.update(
        "DELETE FROM sys_user_role WHERE user_id IN (SELECT id FROM sys_user WHERE username LIKE 's7_%')");
    jdbcTemplate.update("DELETE FROM sys_user WHERE username LIKE 's7_%'");
    jdbcTemplate.update(
        "DELETE FROM sys_role_permission WHERE role_id IN (SELECT id FROM sys_role WHERE role_code LIKE 'S7_%')");
    jdbcTemplate.update(
        "DELETE FROM sys_role_menu WHERE role_id IN (SELECT id FROM sys_role WHERE role_code LIKE 'S7_%')");
    jdbcTemplate.update("DELETE FROM sys_role WHERE role_code LIKE 'S7_%'");
  }
}
