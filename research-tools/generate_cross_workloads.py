import csv
import json
import random
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "research-workloads" / "cross-workload-v1"

TASK_FIELDS = [
    "id", "cpuCores", "ramMb", "storageMb",
    "bandwidthMbps", "lengthMI", "arrivalSeconds",
    "cpuRequest", "priority"
]

VM_FIELDS = [
    "id", "mips", "cpuCores", "ramMb",
    "storageMb", "bandwidthMbps"
]

SCENARIOS = {
    "cpu-intensive-30t-10vm": {
        "seed": 26101,
        "tasks": 30,
        "cpu": [2, 3, 4],
        "ram": [512, 1024, 2048],
        "storage": [1024, 2048, 4096],
        "bandwidth": [10, 25, 50],
        "length": [40000, 80000, 120000],
    },
    "memory-intensive-30t-10vm": {
        "seed": 26102,
        "tasks": 30,
        "cpu": [1, 2],
        "ram": [2048, 4096, 6144],
        "storage": [1024, 2048, 4096],
        "bandwidth": [10, 25, 50],
        "length": [20000, 40000, 80000],
    },
    "mixed-contention-50t-10vm": {
        "seed": 26103,
        "tasks": 50,
        "cpu": [1, 2, 3, 4],
        "ram": [1024, 2048, 4096, 6144],
        "storage": [2048, 4096, 8192],
        "bandwidth": [25, 50, 100],
        "length": [20000, 40000, 80000, 120000],
    },
}

VMS = [
    {
        "id": f"vm-{i:02d}",
        "mips": [1000, 1500, 2000, 2500, 3000][(i - 1) % 5],
        "cpuCores": [4, 6, 8, 8, 12][(i - 1) % 5],
        "ramMb": [4096, 8192, 8192, 12288, 16384][(i - 1) % 5],
        "storageMb": [8192, 16384, 32768, 32768, 65536][(i - 1) % 5],
        "bandwidthMbps": [100, 150, 200, 250, 300][(i - 1) % 5],
    }
    for i in range(1, 11)
]

def fits(task, vm):
    return all(
        float(task[k]) <= float(vm[k])
        for k in ("cpuCores", "ramMb", "storageMb", "bandwidthMbps")
    )

def write_csv(path, fields, rows):
    if path.exists():
        raise SystemExit(f"STOP: Refusing to overwrite {path}")
    with path.open("w", newline="", encoding="utf-8") as handle:
        writer = csv.DictWriter(
            handle, fieldnames=fields, lineterminator="\n"
        )
        writer.writeheader()
        writer.writerows(rows)

def main():
    planned = [
        OUT / name / filename
        for name in SCENARIOS
        for filename in ("tasks.csv", "vms.csv", "manifest.json")
    ]
    existing = [str(p) for p in planned if p.exists()]
    if existing:
        raise SystemExit(
            "STOP: Existing output detected:\n" + "\n".join(existing)
        )

    for name, config in SCENARIOS.items():
        rng = random.Random(config["seed"])
        folder = OUT / name
        folder.mkdir(parents=True, exist_ok=True)

        tasks = []
        for i in range(1, config["tasks"] + 1):
            cpu = rng.choice(config["cpu"])
            task = {
                "id": f"task-{i:03d}",
                "cpuCores": cpu,
                "ramMb": rng.choice(config["ram"]),
                "storageMb": rng.choice(config["storage"]),
                "bandwidthMbps": rng.choice(config["bandwidth"]),
                "lengthMI": rng.choice(config["length"]),
                "arrivalSeconds": rng.choice([0, 5, 10, 15, 20]),
                "cpuRequest": cpu,
                "priority": rng.choice([0, 100, 250, 500]),
            }
            if not any(fits(task, vm) for vm in VMS):
                raise SystemExit(
                    f"STOP: No feasible VM for {name}/{task['id']}"
                )
            tasks.append(task)

        write_csv(folder / "tasks.csv", TASK_FIELDS, tasks)
        write_csv(folder / "vms.csv", VM_FIELDS, VMS)

        manifest = {
            "scenario": name,
            "generatorSeed": config["seed"],
            "taskCount": len(tasks),
            "vmCount": len(VMS),
            "feasibleTasks": sum(
                any(fits(t, vm) for vm in VMS) for t in tasks
            ),
            "optimizerAlgorithms": [
                "SHADE", "FIXED", "FITNESS_ADAPTIVE"
            ],
            "recommendedPilotSeeds": [701, 702, 703],
            "recommendedMainSeedRange": [701, 730],
            "recommendedMaxEvaluations": 10000,
            "note": (
                "Synthetic deterministic workload; feasibility checks "
                "individual task-to-VM resource fit, not aggregate "
                "schedule feasibility."
            ),
        }
        (folder / "manifest.json").write_text(
            json.dumps(manifest, indent=2) + "\n",
            encoding="utf-8"
        )
        print(
            f"PASS {name}: {len(tasks)} tasks, "
            f"{len(VMS)} VMs, all tasks individually feasible"
        )

    print("SUCCESS: Cross-workload datasets generated.")

if __name__ == "__main__":
    main()
