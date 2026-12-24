# syntax=docker/dockerfile:1
# Stage 13 frontend static image (Vite build -> Nginx). Build context: repository ROOT.
#   docker build -f frontend/Dockerfile -t enterprise-platform-frontend:local .
# Optional build args: VITE_SENTRY_DSN, VITE_SENTRY_ENVIRONMENT, VITE_SENTRY_RELEASE,
# VITE_WEB_VITALS_ENDPOINT (empty DSN keeps Sentry disabled).

FROM node:24-alpine AS build
RUN corepack enable && corepack prepare pnpm@12.25.1 --activate
WORKDIR /repo
COPY package.json pnpm-lock.yaml pnpm-workspace.yaml ./
COPY frontend/package.json frontend/package.json
COPY e2e/package.json e2e/package.json
RUN pnpm install --frozen-lockfile --filter @enterprise-platform/frontend...

COPY frontend frontend
ARG VITE_SENTRY_DSN=""
ARG VITE_SENTRY_ENVIRONMENT="production"
ARG VITE_SENTRY_RELEASE=""
ARG VITE_WEB_VITALS_ENDPOINT=""
ENV VITE_SENTRY_DSN=$VITE_SENTRY_DSN \
    VITE_SENTRY_ENVIRONMENT=$VITE_SENTRY_ENVIRONMENT \
    VITE_SENTRY_RELEASE=$VITE_SENTRY_RELEASE \
    VITE_WEB_VITALS_ENDPOINT=$VITE_WEB_VITALS_ENDPOINT
RUN pnpm --filter @enterprise-platform/frontend build

FROM nginx:1.27-alpine
RUN rm -f /etc/nginx/conf.d/default.conf
COPY deploy/nginx/nginx.conf /etc/nginx/nginx.conf
COPY deploy/nginx/conf.d/ /etc/nginx/conf.d/
COPY deploy/nginx/snippets/ /etc/nginx/snippets/
COPY --from=build /repo/frontend/dist /usr/share/nginx/html
EXPOSE 80 443
HEALTHCHECK --interval=30s --timeout=5s --start-period=10s --retries=3 \
  CMD wget -qO- http://127.0.0.1/ >/dev/null || exit 1
STOPSIGNAL SIGQUIT
