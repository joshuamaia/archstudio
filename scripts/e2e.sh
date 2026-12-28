#!/usr/bin/env sh
# Runs the browser tests in a container that shares the network of the frontend, against "docker compose up".
# The database keeps its data: every test deletes what it creates.
#   sh scripts/e2e.sh [arguments of playwright test]
set -e
cd "$(dirname "$0")/../frontend"
version=$(node -p "require('./package.json').devDependencies['@playwright/test']" 2>/dev/null || sed -n 's/.*"@playwright\/test": "\(.*\)".*/\1/p' package.json)
MSYS_NO_PATHCONV=1 exec docker run --rm --init --ipc=host --network "container:archstudio-frontend-1" \
  -v "$(pwd -W 2>/dev/null || pwd):/work" -w /work -e BASE_URL=http://localhost:8080 -e CI \
  "mcr.microsoft.com/playwright:v$version-noble" sh -c '
  # Chromium cannot finish downloads in a folder shared with Windows, so the results are copied at the end.
  npx playwright test --output /tmp/results "$@"; code=$?
  rm -rf test-results && cp -r /tmp/results test-results 2>/dev/null
  exit $code' e2e "$@"
