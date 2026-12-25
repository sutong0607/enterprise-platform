#!/usr/bin/env bash
# Stage 15-3 demo helper: start admin-api against enterprise_platform_demo and run the
# DemoDataSeeder once per startup (a complete demo dataset is skipped automatically).
#
# Usage:
#   scripts/demo/run-demo-backend.sh              # seed if missing, then keep serving
#   scripts/demo/run-demo-backend.sh rebuild      # purge + reseed the demo scopes, then serve
#
# Always loads the gitignored .env (DB/REDIS/JWT/BILLING...); never prints secrets.
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT_DIR"

MODE="${1:-}"
if [[ "$MODE" == "rebuild" ]]; then
  shift
  export DEMO_SEED_REBUILD=true
fi

if [[ -f .env ]]; then
  set -a
  # shellcheck disable=SC1091
  source .env
  set +a
fi

export DB_NAME="${DEMO_DB_NAME:-enterprise_platform_demo}"
export DEMO_SEED_ENABLED="${DEMO_SEED_ENABLED:-true}"
if [[ "${DB_NAME}" != "enterprise_platform_demo" ]]; then
  echo "Refusing to run: DB_NAME must be enterprise_platform_demo (got ${DB_NAME})." >&2
  echo "Use DEMO_DB_NAME=enterprise_platform_demo if you want another source variable." >&2
  exit 1
fi
: "${DB_HOST:?DB_HOST is required; copy .env.example to .env and fill it}"
: "${DB_USER:?DB_USER is required}"
: "${REDIS_HOST:?REDIS_HOST is required}"

JAR="backend/admin-api/target/admin-api-0.1.0-SNAPSHOT.jar"
if [[ ! -f "$JAR" ]]; then
  echo "Missing $JAR. Build it first:" >&2
  echo "  JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-25.jdk/Contents/Home mvn -B -ntp -f backend/pom.xml -pl admin-api -am -DskipTests package" >&2
  exit 1
fi
if [[ -z "${JAVA_HOME:-}" ]]; then
  echo "JAVA_HOME is not set; using 'java' from PATH. JDK 21+ is required." >&2
fi

JAVA_BIN="java"
if [[ -n "${JAVA_HOME:-}" ]]; then
  JAVA_BIN="${JAVA_HOME}/bin/java"
fi

echo "Starting demo backend: DB_NAME=${DB_NAME} DEMO_SEED_ENABLED=${DEMO_SEED_ENABLED} DEMO_SEED_REBUILD=${DEMO_SEED_REBUILD:-false}" >&2
echo "Watch the log for DEMO_SEED_START / SKIP / PURGE / SCOPE / DONE." >&2
exec "$JAVA_BIN" -jar "$JAR" "$@"
