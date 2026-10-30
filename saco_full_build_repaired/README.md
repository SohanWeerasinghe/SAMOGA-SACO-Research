# SACO — SAMOGA Autonomous Cloud Orchestrator

Production engineering shell around the SAMOGA research engine.

## Project Structure

```
saco/
├── backend/                          Spring Boot control plane (Java 17)
│   ├── pom.xml
│   ├── libs/  ← put samoga-framework-1.0.0.jar here
│   └── src/main/java/com/saco/
│       ├── SacoApplication.java
│       ├── config/WebSocketConfig.java
│       ├── controller/OptimizeController.java
│       ├── controller/KubernetesSchedulerExtender.java
│       ├── model/Models.java
│       ├── service/SamogaOrchestrationService.java
│       ├── service/ClusterStateService.java
│       └── service/TelemetryService.java
├── frontend/                         React + Vite + Recharts
│   ├── src/main.jsx
│   ├── src/SacoConsole.jsx
│   └── src/sacoApi.js
├── k8s/saco-all.yaml
├── Dockerfile
├── docker-compose.yml
├── prometheus.yml
└── start.sh
```

## Quick Start (3 commands)

```bash
# 1. Place SAMOGA jar
mkdir -p backend/libs
cp /path/to/samoga-framework-1.0.0.jar backend/libs/

# 2. Start everything
chmod +x start.sh && bash start.sh

# 3. Open
# API     → http://localhost:8080/api/v1/health
# Console → http://localhost:3000
```

## Or with Docker Compose

```bash
docker compose up --build
# API :8080  Console :3000  Prometheus :9090  Grafana :3001
```

## Run Tests

```bash
cd backend && mvn test
```

## Key Endpoints

| Method | Path | Description |
|--------|------|-------------|
| GET  | /api/v1/health | Health check |
| POST | /api/v1/optimize | Submit job (mode=sync/async) |
| GET  | /api/v1/jobs/{id} | Poll job status |
| GET  | /api/v1/jobs/{id}/result | Get completed schedule |
| POST | /api/v1/tasks/batch | Enqueue tasks |
| POST | /api/v1/cluster/nodes | Register live node |
| GET  | /api/v1/cluster/state | Cluster snapshot |
| POST | /api/v1/cluster/optimize-now | Optimize now |
| WS   | /ws → /topic/jobs/{id} | Live updates (STOMP) |
| POST | /scheduler/filter | k8s scheduler extender |
| POST | /scheduler/prioritize | k8s node scoring |

## Wire in real SAMOGA engine

In SamogaOrchestrationService.java, find the TODO block and uncomment:

```java
MultiResourceObjective objective = new MultiResourceObjective(n, m)
    .setTaskMips(taskMips).setTaskRamMb(taskRamMb)
    ...
SamogaEngine engine = new SamogaEngine(n, m, objective, config);
DecimalEncoder best = engine.optimize();
int[] chromosome = best.getChromosome();
```

Then delete the simulateOptimization() call below it and rebuild.
