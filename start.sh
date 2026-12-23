#!/usr/bin/env bash
# Starts the SACO backend and console together. Ctrl+C stops both.
set -euo pipefail
project_dir="$(cd "$(dirname "$0")" && pwd)"
backend_dir="$project_dir/saco_full_build_repaired/backend"
jar="$backend_dir/target/saco-control-plane-1.0.0.jar"

need() {
  command -v "$1" >/dev/null || { echo "$2 was not found. Install it first, see Requirements in README.md." >&2; exit 1; }
}
need java "Java 17 or newer"
need npm "Node.js with npm"
if lsof -nP -iTCP:8080 -sTCP:LISTEN >/dev/null 2>&1; then
  echo "Port 8080 is occupied. Stop the previous backend with Ctrl+C." >&2; exit 1
fi
if lsof -nP -iTCP:3001 -sTCP:LISTEN >/dev/null 2>&1; then
  echo "Port 3001 is occupied. Stop the previous frontend with Ctrl+C." >&2; exit 1
fi

if [ ! -f "$jar" ]; then
  need mvn "Maven"
  echo "Building the backend. This is only needed the first time."
  (cd "$backend_dir" && mvn -q clean package -DskipTests)
fi

cd "$project_dir/saco_full_build_repaired/frontend"
npm install
java -jar "$jar" &
backend_pid=$!
cleanup() { kill "$backend_pid" 2>/dev/null || true; }
trap cleanup EXIT INT TERM
npm run dev -- --port 3001 --strictPort
