# Nginx 证书占位目录 / TLS certificate placeholders

本目录默认**不含任何证书**。`https.conf.template` 中引用的容器内路径为：

- `/etc/nginx/certs/fullchain.pem` —— 服务器证书 + 中间证书链
- `/etc/nginx/certs/privkey.pem` —— 私钥（**绝不提交到 Git**）

## 启用 HTTPS

1. 取得正式证书（或本地自签测试证书），放到本目录：

   ```bash
   # 本地自签测试（仅用于验证 TLS，不要用于生产）
   openssl req -x509 -newkey rsa:4096 -nodes -days 30 \
     -keyout deploy/nginx/certs/privkey.pem \
     -out deploy/nginx/certs/fullchain.pem \
     -subj "/CN=localhost" -addext "subjectAltName=DNS:localhost,IP:127.0.0.1"
   ```

2. 启用 HTTPS server block，并把 `${SERVER_NAME}` 替换为真实域名：

   ```bash
   cp deploy/nginx/https.conf.template deploy/nginx/conf.d/enterprise-https.conf
   sed -i '' 's/${SERVER_NAME}/platform.example.com/' deploy/nginx/conf.d/enterprise-https.conf
   ```

3. 使用 TLS override 启动（会移除 HTTP-only 的 `enterprise-http.conf`；TLS 模板自带 80→443 的 301 重定向）：

   ```bash
   docker compose -f docker-compose.prod.yml -f docker-compose.tls.yml up -d --build
   ```

4. 验证：`curl -kSI --resolve localhost:443:127.0.0.1 https://localhost/` → 返回 200 与安全响应头。

> `.gitignore` 已忽略 `deploy/nginx/certs/*.pem` 与 `*.key`；证书与私钥只通过卷挂载注入。
