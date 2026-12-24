# deploy/k8s · 可选 Kubernetes 模板（Stage 13）

> **可选交付**：强制的是 `docker-compose.prod.yml` 生产模板；本目录为 K8s 部署参考，未在真实集群 apply（YAML 语法已校验）。Helm chart 未提供——需要时以这些 manifests 为 values/模板基线扩展。

## 内容

| 文件 | 说明 |
| --- | --- |
| `backend-deployment.yaml` | 2 副本、RollingUpdate（maxUnavailable=0）、readiness `/actuator/health/readiness`、liveness `/actuator/health/liveness`、startupProbe、preStop 10s、`runAsNonRoot` uid 10001、Prometheus scrape annotations（8080 `/actuator/prometheus`） |
| `frontend-deployment.yaml` | 2 副本 Nginx 静态前端镜像（内置 `deploy/nginx` 配置，`/api` → `backend:8080`） |
| `services.yaml` | Service `backend`（8080）/ `frontend`（80） |
| `configmap.yaml` | 非敏感 env（prod profile、DB/Redis/MinIO 主机、LOG_FORMAT=ecs、TEST_ENDPOINTS_ENABLED=false、SLOW_SQL_THRESHOLD_MS 等） |
| `secret.example.yaml` | **仅键清单占位**（未纳入 kustomization）；真实 Secret 通过 `kubectl create secret` / External Secrets / Vault 注入 |
| `ingress.yaml` | 统一入口 → `frontend:80`（所有路径，Nginx 内再反代 `/api` 与 `/ws` 到 backend），TLS secret `${...}-tls`（cert-manager 或已有证书） |
| `hpa.yaml` | backend HPA 2–6，CPU 70% |
| `kustomization.yaml` | 汇总除 placeholder secret 外的资源；namespace `enterprise-platform` |

## 使用步骤（摘要）

```bash
# 1) 创建命名空间与 Secret（真实值不入库）
kubectl create namespace enterprise-platform
kubectl -n enterprise-platform create secret generic enterprise-platform-secrets \
  --from-literal=DB_PASSWORD='...' --from-literal=REDIS_PASSWORD='...' \
  --from-literal=MINIO_ROOT_USER='...' --from-literal=MINIO_ROOT_PASSWORD='...' \
  --from-literal=JWT_SECRET="$(openssl rand -hex 32)" \
  --from-literal=OPEN_MASTER_KEY="$(openssl rand -hex 32)" \
  --from-literal=BILLING_CALLBACK_SECRET="$(openssl rand -hex 32)"

# 2) 替换 deploy/k8s/*.yaml 中 ghcr.io/example/enterprise-platform/...:sha-REPLACE_ME 为已发布镜像
#    （CI main push 推送 ghcr.io/<repo>/{backend,frontend}:sha-<12>）
# 3) 准备 MySQL / Redis / MinIO（托管服务或集群内 chart）；调整 configmap.yaml 的 DB_HOST 等
# 4) 应用
kubectl apply -k deploy/k8s
kubectl -n enterprise-platform rollout status deployment/enterprise-backend --timeout=180s
```

## 必做与注意

- **上线后管理员调用一次 `POST /billing/jobs/ensure`**（见 `docs/stage13-release-checklist.md` §3.2）；生产必须注入 `BILLING_CALLBACK_SECRET` 与 `OPEN_MASTER_KEY`。
- 多副本 + Flyway：当前迁移在 backend 启动时执行。**首次部署或新增 V14+ 迁移时，先以 1 副本/临时关闭业务流量让一个 Pod 完成迁移**，再扩到 2 副本（或增加独立的 Flyway Job/initContainer）；不要让两个 Pod 同时首次迁移同一个空库（本项目 compose 为单 backend，无此问题）。
- `application-prod.yml` 已启用 readiness/liveness 探针与 ECS JSON 日志；`/actuator/prometheus` 仅集群内抓取（Ingress 进 frontend Nginx，Nginx 边缘对 `/actuator/**` 返回 404；Prometheus 通过 Service 直连）。
- TLS：`ingress.yaml` 的证书由 cert-manager/预先创建的 Secret 提供；也可不用 Ingress 而走内网 LoadBalancer + Nginx 自带 `https.conf.template`（见 `deploy/nginx/certs/README.md`）。
- `secret.example.yaml` **不要 apply**；`kustomization.yaml` 未引用它。
- 未提供 Helm；若需要，可将这些 manifests 转为 Chart（values：image tag、replicas、host、资源限额、secret 引用名）。
