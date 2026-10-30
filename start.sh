#!/usr/bin/env bash
set -euo pipefail
project_dir="$(cd "$(dirname "$0")" && pwd)"
command -v java >/dev/null
command -v npm >/dev/null
if lsof -nP -iTCP:8080 -sTCP:LISTEN >/dev/null 2>&1; then
  echo "Port 8080 is occupied. Stop the previous backend with Ctrl+C." >&2; exit 1
fi
if lsof -nP -iTCP:3001 -sTCP:LISTEN >/dev/null 2>&1; then
  echo "Port 3001 is occupied. Stop the previous frontend with Ctrl+C." >&2; exit 1
fi
cd "$project_dir/saco_full_build_repaired/frontend"
npm install
java -jar "$project_dir/saco_full_build_repaired/backend/target/saco-control-plane-1.0.0.jar" &
backend_pid=$!
cleanup() { kill "$backend_pid" 2>/dev/null || true; }
trap cleanup EXIT INT TERM
npm run dev -- --port 3001 --strictPort
