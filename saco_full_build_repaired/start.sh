#!/bin/bash
# ─────────────────────────────────────────────────────────────────────────────
# SACO Local Development Startup Script
# Runs Spring Boot API + React console in parallel with live reload.
#
# Prerequisites: JDK 17+, Maven 3.6+, Node 18+
# Usage: bash start.sh [--skip-frontend] [--skip-backend]
# ─────────────────────────────────────────────────────────────────────────────
set -e

SKIP_FRONTEND=false
SKIP_BACKEND=false
for arg in "$@"; do
  case $arg in
    --skip-frontend) SKIP_FRONTEND=true ;;
    --skip-backend)  SKIP_BACKEND=true  ;;
  esac
done

RED='\033[0;31m'; GREEN='\033[0;32m'; CYAN='\033[0;36m'; NC='\033[0m'

echo -e "${CYAN}"
echo "╔══════════════════════════════════════════════╗"
echo "║    SACO — SAMOGA Autonomous Cloud Orchestrator ║"
echo "║    Local Development Startup                  ║"
echo "╚══════════════════════════════════════════════╝"
echo -e "${NC}"

# ── Check SAMOGA jar ──────────────────────────────────────────────────────────
JAR="backend/libs/samoga-framework-1.0.0.jar"
if [ ! -f "$JAR" ]; then
  echo -e "${RED}ERROR: SAMOGA jar not found at $JAR${NC}"
  echo "Copy your built jar: cp path/to/samoga-framework-1.0.0.jar backend/libs/"
  echo "Then re-run this script."
  exit 1
fi
echo -e "${GREEN}✓ SAMOGA jar found${NC}"

# ── Build backend ─────────────────────────────────────────────────────────────
if [ "$SKIP_BACKEND" = false ]; then
  echo ""
  echo -e "${CYAN}Building Spring Boot backend...${NC}"
  cd backend
  mvn clean package -DskipTests -q
  cd ..
  echo -e "${GREEN}✓ Backend built${NC}"
fi

# ── Install frontend deps ─────────────────────────────────────────────────────
if [ "$SKIP_FRONTEND" = false ]; then
  echo ""
  echo -e "${CYAN}Installing frontend dependencies...${NC}"
  cd frontend
  npm install --silent
  cd ..
  echo -e "${GREEN}✓ Frontend dependencies installed${NC}"
fi

echo ""
echo -e "${CYAN}Starting services...${NC}"
echo ""

# ── Start Spring Boot in background ───────────────────────────────────────────
if [ "$SKIP_BACKEND" = false ]; then
  cd backend
  mvn spring-boot:run -q &
  BACKEND_PID=$!
  cd ..
  echo -e "${GREEN}✓ Spring Boot API starting (PID $BACKEND_PID)${NC}"
  echo "  API:       http://localhost:8080"
  echo "  Health:    http://localhost:8080/api/v1/health"
  echo "  Actuator:  http://localhost:8080/actuator"
fi

# ── Start React frontend ───────────────────────────────────────────────────────
if [ "$SKIP_FRONTEND" = false ]; then
  sleep 3  # give Spring Boot a head start
  cd frontend
  npm run dev &
  FRONTEND_PID=$!
  cd ..
  echo -e "${GREEN}✓ React console starting (PID $FRONTEND_PID)${NC}"
  echo "  Console:   http://localhost:3000"
fi

echo ""
echo "─────────────────────────────────────────────────"
echo "Press Ctrl+C to stop all services"
echo "─────────────────────────────────────────────────"

# ── Trap Ctrl+C to kill both processes ────────────────────────────────────────
cleanup() {
  echo ""
  echo -e "${CYAN}Shutting down...${NC}"
  [ -n "$BACKEND_PID"  ] && kill "$BACKEND_PID"  2>/dev/null || true
  [ -n "$FRONTEND_PID" ] && kill "$FRONTEND_PID" 2>/dev/null || true
  echo -e "${GREEN}Done.${NC}"
  exit 0
}
trap cleanup INT TERM

wait
