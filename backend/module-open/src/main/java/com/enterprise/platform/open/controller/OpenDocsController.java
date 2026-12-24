package com.enterprise.platform.open.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Public, login-free developer portal: integration guide (HTML) and OpenAPI 3 JSON. */
@RestController
@RequestMapping("/open/docs")
@Tag(name = "Open Developer Docs", description = "Public open-platform documentation")
public class OpenDocsController {

  @GetMapping(produces = MediaType.TEXT_HTML_VALUE)
  @Operation(summary = "Public HTML integration guide")
  public ResponseEntity<String> docs() {
    return ResponseEntity.ok()
        .contentType(MediaType.TEXT_HTML)
        .header("Cache-Control", "no-store")
        .body(HTML);
  }

  @GetMapping(value = "/openapi.json", produces = MediaType.APPLICATION_JSON_VALUE)
  @Operation(summary = "Public OpenAPI 3.0 description of signed, OAuth and webhook APIs")
  public Map<String, Object> openapi() {
    Map<String, Object> paths = new LinkedHashMap<>();
    paths.put(
        "/open/api/v1/ping",
        Map.of(
            "get",
            Map.of(
                "summary",
                "Signed ping",
                "description",
                "Send X-App-Key, X-Timestamp (epoch seconds), X-Nonce and X-Signature headers.",
                "responses",
                Map.of("200", Map.of("description", "Result<data> with app identity")))));
    paths.put(
        "/open/api/v1/whoami",
        Map.of(
            "get",
            Map.of(
                "summary",
                "Signed identity echo",
                "responses",
                Map.of("200", Map.of("description", "OK")))));
    paths.put(
        "/open/oauth/authorize",
        Map.of(
            "post",
            Map.of(
                "summary",
                "Authorize app as the logged-in user (JWT required)",
                "responses",
                Map.of("200", Map.of("description", "One-time code")))));
    paths.put(
        "/open/oauth/token",
        Map.of(
            "post",
            Map.of(
                "summary",
                "Exchange authorization_code + AppSecret for an access token",
                "responses",
                Map.of("200", Map.of("description", "Access token")))));
    paths.put(
        "/open/oauth/userinfo",
        Map.of(
            "get",
            Map.of(
                "summary",
                "Bearer token userinfo",
                "responses",
                Map.of("200", Map.of("description", "User profile")))));
    Map<String, Object> info = new LinkedHashMap<>();
    info.put("title", "Enterprise Platform Open Platform API");
    info.put("version", "1.0.0");
    info.put(
        "description",
        "AppKey HMAC signed API, simplified OAuth2 authorization-code flow and webhooks.");
    Map<String, Object> document = new LinkedHashMap<>();
    document.put("openapi", "3.0.3");
    document.put("info", info);
    document.put("servers", List.of(Map.of("url", "/")));
    document.put("paths", paths);
    document.put(
        "components",
        Map.of(
            "securitySchemes",
            Map.of(
                "AppKeySignature",
                Map.of(
                    "type", "apiKey",
                    "in", "header",
                    "name", "X-App-Key",
                    "description", "See /open/docs for the canonical signing string"))));
    return document;
  }

  private static final String HTML =
      """
      <!doctype html>
      <html lang="zh-CN"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
      <title>开放平台接入指南 · Enterprise Platform</title>
      <style>
      body{font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,"Helvetica Neue",Arial,sans-serif;line-height:1.65;color:#111827;max-width:960px;margin:0 auto;padding:28px 20px 60px;background:#f8fafc}
      h1{font-size:28px;margin:0 0 6px} h2{margin-top:34px;border-bottom:1px solid #e2e8f0;padding-bottom:6px} h3{margin-top:22px}
      code,pre{font-family:ui-monospace,SFMono-Regular,Menlo,Consolas,monospace} code{background:#eef2f7;padding:1px 5px;border-radius:4px;font-size:.92em}
      pre{background:#0f172a;color:#e2e8f0;padding:14px 16px;border-radius:10px;overflow:auto;font-size:13px;line-height:1.5}
      table{border-collapse:collapse;width:100%;background:#fff;margin:12px 0;font-size:14px} th,td{border:1px solid #e2e8f0;padding:8px 10px;text-align:left;vertical-align:top} th{background:#f1f5f9}
      .tag{display:inline-block;background:#dbeafe;color:#1d4ed8;border-radius:999px;padding:2px 10px;font-size:12px;margin-right:6px}
      a{color:#2563eb} .muted{color:#64748b}
      </style></head><body>
      <h1>Enterprise Platform 开放平台接入指南</h1>
      <p class="muted">公开可读 · 无需登录 · Stage 12-1 · <a href="/open/docs/openapi.json">OpenAPI 3.0 JSON</a></p>
      <h2>1. 申请应用</h2>
      <ol>
        <li>登录管理后台，进入 <b>开放平台 → 应用管理</b>，新建应用。</li>
        <li>创建成功后页面只展示一次 <code>AppKey</code> 与 <code>AppSecret</code>，请立即保存；之后仅可轮换或重置，服务端以 AES-256-GCM 密文保存，列表/详情不会返回密钥。</li>
        <li>按需配置回调地址白名单（OAuth2 必填）与每分钟限流阈值（按 AppKey 计数）。</li>
        <li>禁用应用后所有签名、OAuth 令牌换取与访问令牌请求立即被拒绝；轮换 Secret 后旧 Secret 失效。</li>
      </ol>
      <h2>2. 签名调用 /open/api/**</h2>
      <p>请求头：<code>X-App-Key</code>、<code>X-Timestamp</code>（Unix epoch 秒）、<code>X-Nonce</code>（8-128 位随机串，至少 8 位）、<code>X-Signature</code>（小写十六进制 HMAC-SHA256）。</p>
      <p>签名原文（各段用换行 <code>\n</code> 连接，最后无换行）：</p>
      <pre>appKey
      timestamp
      nonce
      METHOD
      /open/api/v1/ping?query=raw
      sha256hex(rawBody)</pre>
      <p><code>path?query</code> 使用请求实际 URI 与原始 query string；<code>rawBody</code> 为原始请求体字节，空体哈希为 <code>e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855</code>。签名 = <code>hex(HMAC_SHA256(AppSecret, 原文))</code>。</p>
      <h3>Node.js 示例</h3>
      <pre>const crypto = require('crypto');
      const appKey = process.env.OPEN_APP_KEY, appSecret = process.env.OPEN_APP_SECRET;
      const ts = Math.floor(Date.now() / 1000).toString();
      const nonce = crypto.randomUUID();
      const method = 'GET', path = '/open/api/v1/ping', body = '';
      const bodyHash = crypto.createHash('sha256').update(body).digest('hex');
      const canonical = [appKey, ts, nonce, method, path, bodyHash].join('\n');
      const sign = crypto.createHmac('sha256', appSecret).update(canonical).digest('hex');
      await fetch('http://127.0.0.1:8080' + path, { headers: {
        'X-App-Key': appKey, 'X-Timestamp': ts, 'X-Nonce': nonce, 'X-Signature': sign } });</pre>
      <h3>curl 示例（配合上面的计算）</h3>
      <pre>curl -s http://127.0.0.1:8080/open/api/v1/ping \\
        -H "X-App-Key: $OPEN_APP_KEY" -H "X-Timestamp: $TS" \\
        -H "X-Nonce: $NONCE" -H "X-Signature: $SIGNATURE"</pre>
      <p>防重放：时间戳偏移默认 ±300 秒；nonce 在 Redis（或不可用时的进程内存）以 SET NX 保存 600 秒，任何重复 nonce 的合法签名请求都会返回 401。</p>
      <p>限流：每个 AppKey 在 60 秒固定窗口内最多 N 次（创建应用时配置），通过 Redis INCR/EXPIRE 计数；超限返回 HTTP 429 和 <code>Retry-After</code>，响应头包含 <code>X-RateLimit-Limit</code> / <code>X-RateLimit-Remaining</code>。</p>
      <h2>3. 错误格式</h2>
      <p>与平台统一返回一致：<code>{ "code": 401, "message": "签名校验失败", "data": null, "traceId": "..." }</code>。签名失败/时间戳超窗/重放=401，未授权 scope=403，限流=429。</p>
      <h2>4. OAuth2 授权码模式（简化版）</h2>
      <ol>
        <li><b>授权</b>（需登录 JWT）：<code>POST /open/oauth/authorize</code>，body <code>{appKey, redirectUri, scopes?, state?}</code>。redirectUri 必须命中应用回调白名单；返回一次性 <code>code</code>（5 分钟有效），并回显 state。</li>
        <li><b>换取令牌</b>：<code>POST /open/oauth/token</code>，body <code>{grantType:"authorization_code", appKey, appSecret, code, redirectUri}</code>。授权码一次有效，校验 AppSecret 与回调地址后返回 <code>{accessToken, tokenType:"Bearer", expiresIn, scope, appKey}</code>。服务端只保存 token 的 SHA-256 摘要。</li>
        <li><b>读取用户</b>：<code>GET /open/oauth/userinfo</code>，请求头 <code>Authorization: Bearer &lt;accessToken&gt;</code>；按 AppKey+用户限流。</li>
      </ol>
      <p>所有响应使用平台统一 Result 外壳：<code>{code, message, data, traceId}</code>，令牌字段位于 <code>data</code>。</p>
      <h2>5. Webhook</h2>
      <p>在 <b>开放平台 → Webhook</b> 为应用订阅事件（<code>*</code> 订阅全部）。当前事件：<code>crm.customer.created</code>、<code>crm.customer.updated</code>、<code>crm.customer.deleted</code>、<code>crm.opportunity.created</code>、<code>crm.opportunity.updated</code>、<code>crm.opportunity.deleted</code>、<code>crm.opportunity.stage_changed</code>、<code>kb.doc.published</code>、<code>kb.doc.rollback</code>、<code>kb.doc.deleted</code>。</p>
      <p>投递请求头：<code>X-Webhook-Id</code>、<code>X-Webhook-Event</code>、<code>X-Webhook-Delivery</code>、<code>X-Webhook-Timestamp</code>（epoch 秒）、<code>X-Webhook-Signature: sha256=&lt;hex&gt;</code>。签名原文为 <code>timestamp + "." + rawBody</code>，HMAC-SHA256 密钥是创建 Webhook 时只展示一次的 <code>whsec_…</code> secret。验签时请用原始 Body 字节与当前时间窗口（建议 ±300 秒）。</p>
      <p>每个订阅事件生成一条投递日志：成功 2xx → SUCCESS；失败 → PENDING 并按指数退避自动重试（默认最多 3 次，由调度器扫描到期记录），达到上限 → FAILED；管理端可对 PENDING/FAILED 手工“重试”。日志保留 attempts、lastHttpStatus、lastError、responseBody 摘要、nextRetryAt、deliveredAt。</p>
      <h2>6. 管理接口</h2>
      <table><thead><tr><th>接口</th><th>权限</th><th>说明</th></tr></thead><tbody>
      <tr><td>GET /open/apps</td><td>open:app:list</td><td>应用列表（不含密钥）</td></tr>
      <tr><td>POST /open/apps</td><td>open:app:create</td><td>新建；一次性返回 appSecret</td></tr>
      <tr><td>PUT /open/apps/{id}</td><td>open:app:update</td><td>修改元数据/回调/scope/限流</td></tr>
      <tr><td>POST /open/apps/{id}/disable|enable</td><td>open:app:update</td><td>禁用/启用</td></tr>
      <tr><td>POST /open/apps/{id}/rotate-secret</td><td>open:app:update</td><td>轮换；一次性返回新 secret</td></tr>
      <tr><td>DELETE /open/apps/{id}</td><td>open:app:delete</td><td>删除应用</td></tr>
      <tr><td>GET/POST /open/webhooks</td><td>open:webhook:list / create</td><td>订阅查询/创建（secret 一次性）</td></tr>
      <tr><td>PUT/DELETE /open/webhooks/{id}</td><td>open:webhook:update / delete</td><td>修改/删除订阅</td></tr>
      <tr><td>GET /open/webhooks/{id}/deliveries</td><td>open:webhook:list</td><td>投递日志分页</td></tr>
      <tr><td>POST /open/webhooks/{id}/deliveries/{did}/retry</td><td>open:webhook:update</td><td>手工重试</td></tr>
      </tbody></table>
      <p class="muted">生产环境请通过环境变量 <code>OPEN_MASTER_KEY</code> 注入高熵主密钥；Webhook/AppSecret 均使用 AES-256-GCM 加密保存。本页与 OpenAPI JSON 为公开只读页面。</p>
      </body></html>
      """;
}
