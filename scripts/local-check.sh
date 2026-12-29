#!/usr/bin/env bash
# Quick local sanity checks (no Jenkins needed). Run from the repo root.
set -euo pipefail

echo "==> Maven build + tests"
mvn -B clean test package

echo "==> Docker build"
docker build -t devsecops-demo-app:local .

echo "==> Trivy image scan (HIGH/CRITICAL, report only)"
if command -v trivy >/dev/null 2>&1; then
  trivy image --severity HIGH,CRITICAL --ignore-unfixed devsecops-demo-app:local
else
  echo "trivy not installed - skipping (https://aquasecurity.github.io/trivy/)"
fi

echo "==> Run it:  docker run --rm -p 8080:8080 devsecops-demo-app:local"
echo "==> Then:    curl localhost:8080/health && curl localhost:8080/metrics"
