# SACO

SACO (SAMOGA Autonomous Cloud Orchestrator) is a web control plane around the
SAMOGA scheduler. The backend is a Spring Boot API that runs SAMOGA from
`backend/libs/samoga-framework-1.0.0.jar`, checks capacity and simulates the
resulting schedule. The frontend is a React console for building experiments
and looking at the results.

## Layout

```
backend/     Spring Boot API (Java 17)
  libs/      SAMOGA jar used by the backend
frontend/    React + Vite console
Dockerfile, docker-compose.yml
start.sh     Builds and starts backend and console
```

## Run

The easiest way is `bash start.sh` in the repository root (console on
http://localhost:3001). The `start.sh` in this folder is meant for development. It builds the
backend every time:

```bash
bash start.sh
```

The API then runs on http://localhost:8080 (health check at `/api/v1/health`) and
the console on http://localhost:3000.

With Docker, no Java, Maven or Node is needed:

```bash
docker compose up --build
```

The console is on http://localhost:3000 again. The same Dockerfile also builds the online version, which has limits (see "Host it online" in the main README).

Tests: `cd backend && mvn test`.

## Main endpoints

| Method | Path | Purpose |
|--------|------|---------|
| GET  | /api/v1/health | Health check |
| POST | /api/v1/lessons | Every step of one generation, for the teaching mode |
| GET  | /api/v1/environment | Version of the algorithms and kind of computer, recorded in experiment files |
| POST | /api/v1/optimize | Submit a job (sync or async) |
| GET  | /api/v1/jobs/{id} | Job status |
| GET  | /api/v1/jobs/{id}/result | Finished schedule |
| POST | /api/v1/comparisons | Start a fair comparison of the three GA modes, and optionally your own algorithm or VM prices |
| GET  | /api/v1/comparisons/{id} | Its progress and result |
| DELETE | /api/v1/comparisons/{id} | Stop it |
| POST | /api/v1/sensitivity | Start a sensitivity study. Progress, result and stop work as for comparisons |
| WS   | /ws, topic /topic/jobs/{id} | Job updates (STOMP) |

See `SACO_CONSOLE_GUIDE.md` for a walk-through of the console and the capacity checks.
