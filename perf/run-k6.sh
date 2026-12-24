#!/usr/bin/env bash
# Stage 14 k6 runner against a running real stack (backend 8080 + MySQL + Redis + MinIO).
# Usage: bash perf/run-k6.sh before|after [captcha-count]
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
NAME="${1:-run}"
COUNT="${2:-1500}"
cd "$ROOT"
python3 perf/prepare-captchas.py "$COUNT"
mkdir -p perf/results
docker run --rm \
  --add-host=host.docker.internal:host-gateway \
  -v "$ROOT/perf:/perf" \
  -e BASE_URL="${K6_BASE_URL:-http://host.docker.internal:8080}" \
  -e CAPTCHA_FILE=/perf/captchas.json \
  grafana/k6:0.57.0 run --quiet --summary-export="/perf/results/${NAME}.json" /perf/k6/core-flow.js \
  | tee "perf/results/${NAME}.log"
echo "summary: perf/results/${NAME}.json"
