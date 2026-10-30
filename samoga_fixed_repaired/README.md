# SAMOGA Framework v1.0.0

**Self-Adaptive Multi-Objective Genetic Algorithm for Cloud Task Scheduling**

A research framework that bridges the *Deployment Reality Gap* — the first unified system to combine four-resource co-optimization, SHADE self-adaptive feedback, and stochastic uncertainty tracking into a single CloudSim Plus plugin.

---

## Architecture

```
samoga/
├── pom.xml                              Maven build (CloudSim Plus 7.3.2)
│
├── src/main/java/com/samoga/
│   ├── SamogaRunner.java                ← Main entry point (standalone mode)
│   │
│   ├── encoder/
│   │   └── DecimalEncoder.java          ← O(N) schedule representation
│   │                                       Task→VM as int[], not binary matrix
│   ├── engine/
│   │   ├── SamogaEngine.java            ← Core GA loop + SHADE integration
│   │   ├── ShadeArchive.java            ← Self-adaptive CR/MR parameter history
│   │   └── MultiResourceObjective.java  ← 4-resource objective (CPU+RAM+Stor+BW)
│   │
│   ├── broker/
│   │   └── SamogaBroker.java            ← CloudSim DatacenterBroker extension
│   │
│   ├── parser/
│   │   └── GoogleTraceParser.java       ← Google Cluster Traces v3 preprocessor
│   │
│   ├── noise/
│   │   └── StochasticNoiseInjector.java ← ±10% MIPS variance + RSI measurement
│   │
│   └── metrics/
│       ├── GenerationStats.java         ← Per-generation data record
│       └── MetricsExporter.java         ← CSV export for Python visualization
│
└── scripts/
    └── visualize.py                     ← Dashboard: convergence, heatmap, RSI
```

---

## What's Novel

| Feature | SAMOGA | Most Literature |
|---|---|---|
| CPU optimization | ✓ | ✓ |
| RAM optimization | ✓ | Partial |
| Storage optimization | ✓ | ✗ |
| Bandwidth optimization | ✓ | ✗ |
| Self-adaptive parameters (SHADE) | ✓ | ✗ |
| Schedule stability metric (RSI) | ✓ | ✗ |
| O(N) memory representation | ✓ | ✗ (binary O(N×M)) |
| Google Traces v3 scale (400K tasks) | ✓ | Rarely |

---

## Quick Start

### Standalone (no CloudSim needed)
```bash
# Build
mvn clean package -q

# Run synthetic workload (5000 tasks, 50 VMs)
java -jar target/samoga-framework-1.0.0.jar \
     --mode synthetic --tasks 5000 --vms 50 --gen 300

# Run with Google Cluster Traces v3
java -jar target/samoga-framework-1.0.0.jar \
     --mode trace --file task_events_part000.csv \
     --tasks 50000 --vms 200 --gen 500
```

### Visualize results
```bash
pip install matplotlib pandas numpy
python scripts/visualize.py output/
# → output/samoga_dashboard.png
```

### CloudSim Plus integration
```java
CloudSimPlus sim = new CloudSimPlus();

SamogaBroker broker = new SamogaBroker(sim);

SamogaEngine.Config cfg = new SamogaEngine.Config();
cfg.maxGenerations = 500;
cfg.populationSize = 100;
broker.setEngineConfig(cfg)
      .setMeasureRsi(true)
      .setNoiseLevel(0.10);

broker.submitVmList(vms);
broker.submitCloudletList(cloudlets);
sim.start();

System.out.println("RSI: " + broker.getRsiResult());
```

---

## Components

### 1. DecimalEncoder — O(N) Schedule Representation

Replaces binary O(N×M) matrices with a single `int[N]` array where `chromosome[taskId] = vmId`.

| Scale | Binary matrix | Decimal encoder | Reduction |
|---|---|---|---|
| 1,000 tasks × 100 VMs | 400 KB | 4 KB | **100×** |
| 50,000 tasks × 500 VMs | 100 MB | 200 KB | **500×** |
| 400,000 tasks × 500 VMs | 800 MB | 1.6 MB | **500×** |

### 2. ShadeArchive — Self-Adaptive Parameters

Implements the SHADE history mechanism (Tanabe & Fukunaga, IEEE CEC 2013) adapted for GA crossover rate (CR) and mutation rate (MR):

- CR sampled from `N(μCR, 0.1)` — Gaussian, stable
- MR sampled from `C(μMR, 0.1)` — Cauchy, allows occasional large jumps
- Archive updated via weighted Lehmer mean of successful parameters
- Archive size H=10 is typically sufficient; larger H = more conservative adaptation

### 3. MultiResourceObjective — Four-Resource Co-Optimization

```
F = 0.40 × norm_makespan
  + 0.20 × RAM_CV
  + 0.15 × Storage_CV
  + 0.15 × BW_CV
  + 0.10 × Fairness_Penalty
```

All sub-objectives normalized to [0,1]. Fairness penalty uses Jain's Fairness Index.
Weights are configurable per experiment via `setWeights(cpu, ram, storage, bw, fairness)`.

### 4. StochasticNoiseInjector — Rolling Stability Index

```
RSI = 1 - σ(F_noisy) / μ(F_noisy)
```

RSI ≥ 0.90 = robust schedule. RSI < 0.85 = "paper-optimal but deployment-fragile."
Noise modes: Uniform, Gaussian, Spike (for bursty-neighbour simulation).

### 5. GoogleTraceParser — Google Cluster Traces v3

Downloads: https://github.com/google/cluster-data/blob/master/ClusterData2019.md

Reads `task_events/*.csv.gz`, extracts SUBMIT events, scales normalized resource fractions to
absolute MIPS/MB/Mbps values using configurable machine capacity constants.

---

## Experimental Setup (for your paper)

### Baselines to compare against
1. **Min-Min** — classic greedy (assign each task to VM that finishes it earliest)
2. **Max-Min** — prioritize longest tasks first
3. **HEFT** — Heterogeneous Earliest Finish Time
4. **Standard GA** — same GA without SHADE (fixed CR=0.5, MR=0.05)
5. **MOEA/D or NSGA-II** — if you want Pareto-front comparison

### Metrics to report
- Makespan (seconds)
- Resource utilization balance (CV for CPU, RAM, Storage, BW)
- Jain's Fairness Index
- Rolling Stability Index (RSI) under ±10% noise
- Convergence speed (generations to within 5% of best)
- Memory footprint at scale

### Scale experiments
- 1K, 5K, 10K, 50K, 100K tasks (justify subset selection from 400K trace)
- 10, 50, 100, 200 VMs

---

## Citation

If you use this framework in a publication:
```bibtex
@software{samoga2026,
  title   = {SAMOGA: Self-Adaptive Multi-Objective GA for Cloud Scheduling},
  year    = {2026},
  note    = {Research Tier — CloudSim Plus Plugin}
}
```

SHADE algorithm basis:
```bibtex
@inproceedings{tanabe2013,
  author    = {Tanabe, Ryoji and Fukunaga, Alex},
  title     = {Success-history based parameter adaptation for Differential Evolution},
  booktitle = {IEEE Congress on Evolutionary Computation},
  year      = {2013}
}
```
