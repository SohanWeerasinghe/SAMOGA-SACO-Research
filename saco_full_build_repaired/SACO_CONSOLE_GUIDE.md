# SACO complete capacity-aware build

Includes updated standalone SAMOGA source + framework JAR, SACO backend + runnable backend JAR, React console, capacity validator, assignment import bridge, standalone capacity optimization page, fixtures and checks. No separate patch installation is needed.

## Start on macOS
Stop the earlier frontend and backend with Ctrl+C in their terminals first.

```bash
unzip -o "$HOME/Downloads/SACO_Complete.zip" -d "$HOME/Downloads/SACO_Complete"
cd "$HOME/Downloads/SACO_Complete"
bash start.sh
```

Requires Java 17 or newer, Node/npm, and network access for npm install. Open http://localhost:3001 after startup. Ctrl+C stops this launcher and backend. The previous project is not overwritten. Java native-access/Unsafe warnings may appear with newer Java versions.

## First check
Click Run SAMOGA in the React console. The supplied workload is synthetic. t1 needs 8192 MB but vm1 only has 4096 MB, so t1 must use vm0. Inspect assignments, eligibility, execution completion/wait metrics and per-task start/finish times. Export request + result JSON from the same console.

Second check: change t0.cpuCores from .3 to 3. Both VMs have 2 cores, so submission must fail with an INFEASIBLE error naming t0. Restore .3.

Other interfaces remain at http://localhost:8080/capacity.html and /assignment-import.html and /capacity-optimize.html.

## All checks
In another terminal:
```bash
cd "$HOME/Downloads/SACO_Complete"
python3 -m venv .checks-venv
source .checks-venv/bin/activate
python -m pip install -r requirements-checks.txt
python checks/run_checks.py
```

The checks compile source, exercise canonical evaluator/RSI, parser, Min-Min, legacy service, capacity-aware service, reservation invariants, Python metrics, seeded benchmark repeatability and HTTP integration. A JDK is required for compilation; it is also required to rebuild with Maven.

## Research experiments (SAMOGA)
The thesis experiments run the SAMOGA jar directly, not through SACO. See `samoga_fixed_repaired/README.md` for the GA modes, the Alibaba 2018 workload model, the heterogeneous four-resource VM fleet with capacity constraints, and `scripts/run_inspection_fix_study.py`. Storage and bandwidth task demands are derived from RAM and CPU in the Alibaba parser, so they are proxies rather than trace measurements.

Note: `backend/libs/samoga-framework-1.0.0.jar` is a copy of an earlier SAMOGA build. Rebuild and copy it (below) if SACO should use the current engine.

## Rebuild after later source changes
Build SAMOGA, copy its JAR to SACO, then build SACO:
```bash
cd "$HOME/Downloads/SACO_Complete/samoga_fixed_repaired"
mvn clean package -DskipTests
cp target/samoga-framework-1.0.0.jar ../saco_full_build_repaired/backend/libs/
cd ../saco_full_build_repaired/backend
mvn clean package -DskipTests
```

## Implemented and limits
capacityAware defaults false in the API for backward compatibility; the new console example explicitly enables it. Every task and VM needs explicit cpuCores; no inference from cpuRequest. Eligibility checks that each task fits the VM on all four resources (CPU cores, RAM, storage, bandwidth), and concurrent reservations are checked over time. Impossible requests are declined before async submission. Initialization and mutation repair and the existing reassignment path respect eligibility. Final assignments undergo automatic reservation simulation. The optimizer metrics remain serial-objective metrics; execution metrics are returned separately.

The validator retains fixed MI/MIPS durations even when tasks overlap. CPU/RAM utilization describes simulated reservations, not measured hardware utilization. Arrival times affect execution simulation, not optimizer fitness. No starvation guarantee, CPU-sharing model, dynamic capacity, live cluster deployment or software novelty is established. Reported capacityViolations is not an independent audit counter; tests separately inspect overlapping resource reservations.

The prior working source and exported fixtures are included. Editing the RAM-test fixture changed workload settings without rerunning its recorded optimization; use it only as a validation test. Current tests/results are not a full research experiment.
