# SACO console guide

What every page of the console does, and how to check the build.

## Start
```bash
# from the repository root
bash start.sh
```

This needs Java 17 or newer, Maven, Node.js with npm, and a network connection the first time. Open http://localhost:3001 when the terminal shows that address. Ctrl+C stops the console and the backend. Newer Java versions may print warnings about native access or Unsafe, which are harmless.

## Finding your way
The app opens on Start here. An example workload with 50 tasks and 10 VMs is already loaded, so every button works at once.

| Menu | Pages |
|---|---|
| Learn | Teaching mode |
| Set up | Workload, Trace import, Your algorithm |
| Run | Run an experiment, Compare algorithms, Sensitivity view, Weight sliders |
| Results | Latest result, Saved runs, Repeat an experiment |

The line at the top shows which workload is loaded. Every page uses that workload and the settings from Run an experiment.

The button at the top right switches between light and dark mode. The app follows the setting of your computer until you use it, and then remembers your choice in this browser. Charts you download with Export SVG always have a white background.

## One run
Click Run it now on Start here, or choose the algorithm and settings in Run an experiment and click Run. Latest result then shows the schedule and its scores.

* Makespan is the work of the busiest VM, one task after another, without arrivals and waiting. The algorithms use this number.
* Last task finishes comes from the simulation, where tasks arrive over time, wait for room and can run side by side. The two numbers are therefore different.
* Every finished run is kept in Saved runs, in this browser.

Under What makes a schedule good you choose the formula. Main formula is the one behind the main results: 40% makespan, 20% RAM, 15% storage and 15% bandwidth balance, and 10% task fairness. Proposal formula is the one from the project proposal: 50% makespan and 12.5% each for CPU, RAM, storage and bandwidth balance. You can also type your own weights. Every page that runs an algorithm uses the formula you chose.

The app starts with the settings of the Alibaba experiments: population 20, 10,000 evaluations, capacity limits on and load balanced by VM size.

To see a capacity limit at work, give a task in Run an experiment more CPU cores than any VM has. The run does not start, and the message names the task.

The backend also serves three simple pages of its own: http://localhost:8080/capacity.html, /assignment-import.html and /capacity-optimize.html.

## Trace import
Open Trace import, choose a trace file and click Import trace. The tasks and VMs become the current workload. Compare the algorithms on it then runs the Fair comparison.

| Trace | File | From the trace | Generated |
|---|---|---|---|
| [Alibaba 2018](https://github.com/alibaba/clusterdata/blob/master/cluster-trace-v2018/trace_2018.md) | `batch_task.csv` or `batch_task.tar.gz` | CPU, RAM, run time | storage, bandwidth |
| [Google 2011](https://github.com/google/cluster-data/blob/master/ClusterData2011_2.md) | one or more `task_events` part files | CPU, RAM, storage, run time | bandwidth |
| [Azure 2020 packing trace](https://github.com/Azure/AzurePublicDataset/blob/master/AzureTracesForPacking2020.md) | the `.zip`, or the `.sqlite` file in it | CPU, RAM, storage (SSD), bandwidth, lifetime | nothing |

* The file is read in the browser and is not uploaded. The full Alibaba file (800 MB) takes about half a minute. Up to 1,000 tasks are sampled, and the same file, size and sample seed always give the same tasks.
* Alibaba: with the default settings this gives the same tasks and VMs as the experiments in `results/`.
* Google and Azure give each request as a share of a machine. A full machine is taken as the largest VM in the workload. Azure shares differ by machine model, so the model that can hold the most requests is used.
* Google: the run time is from the last start of a task to its finish. Tasks that were evicted, failed or did not finish in the chosen files are left out.
* Azure: a task is a virtual machine, not a batch job. Machines without a known end are left out, and by default those that lived longer than 24 hours, because a few of them would decide the whole makespan. Low-priority machines may have been stopped early.
* Task length is requested cores x run time x 1,000 MIPS. Arrival times and dependencies are not used.
* The Google and Azure traces are published under CC-BY. Their pages say what to cite.

## Compare algorithms
Compare algorithms has three kinds of comparison:

* Fair comparison tunes every algorithm and tests whether the difference could be chance. Use this one for conclusions.
* Many seeds repeats the three genetic algorithms with the same settings, without tuning.
* One run each is a quick first look. It also shows the runs you tick in Saved runs.

## Fair comparison
Open Compare algorithms and click Start fair comparison. It uses the workload that is loaded.

1. Tuning: 6 settings for each algorithm, all on the same tuning seeds (from 101). The setting with the lowest mean fitness is chosen. These are the same settings as in `scripts/run_tuned_comparison.py`.
2. Test: the chosen settings run on separate test seeds (from 1), the same for every algorithm. Every run uses exactly the same number of evaluations.
3. Statistics: paired t-test and Wilcoxon signed-rank test for each pair, Holm-corrected. A difference counts as clear only when both are below 0.05.

Balance load by VM size is on at the start, as in the Alibaba experiments. Switch it off to compare the raw load of the VMs.

Round-Robin and Min-Min are shown for reference. They have no randomness and nothing to tune, so they are not part of the tests. Tuning uses the same workload as the test, only with different seeds, and the crossover rate is not tuned.

## Sensitivity view
Open Sensitivity view and click Show the sensitivity. Every algorithm runs with several settings on the same seeds. The page shows how far its mean fitness moves between the best and the worst setting.

* Each algorithm's own settings: the 6 settings, seeds (from 101) and budget of the tuning step in the Fair comparison, so both pages give the same numbers. Your own algorithm is included when it has at least two settings.
* Population size: 10, 20, 40, 80 and 160 for all three GAs, with the same number of evaluations. The other parameters stay at their defaults.

Average loss is what a randomly picked setting costs on average compared with the best one. "Do the settings matter?" is a Friedman test over the seeds, Holm-corrected. An algorithm is called clearly less sensitive than another only if that holds in at least 97.5% of 2,000 repeated draws of the seeds.

The size of the move depends on which settings are tried, and the algorithms have different parameters. Report the settings together with the numbers. A small move does not mean the best result.

## Weight sliders
Weight sliders show how the ranking depends on what matters to you: makespan, cost or balance. Click Run the algorithms once, then move the sliders. The ranking changes at once.

* Moving a slider scores the same schedules again with other weights. Click Run again with these weights to let the genetic algorithms look for new schedules. The page says which of the two you see.
* Before the run, every genetic algorithm gets its best of 6 settings, tried on 5 separate seeds, as in the fair comparison.
* Balance combines the resource balance and task fairness weights of Run an experiment in their own proportions. With cost at 0% the fitness is the same as on the other pages.
* Cost is the busy time of every VM multiplied by its price. In the fitness it is divided by the lowest possible cost. The prices at the start are examples, not those of a provider, so enter your own if you have them.
* If every VM asks the same price for the same amount of work, all schedules cost the same and cost cannot change the ranking.
* Your own algorithm does not take part, because scripts cannot see the prices.

## Repeat an experiment
Click Save experiment file next to the result of a single run, a comparison with many seeds, a fair comparison or a sensitivity study. The .json file holds the tasks, VMs, settings, seeds and results, and your own script if you used one.

Anyone with this app can open the file in Repeat an experiment and click Run it again. The page checks every number against the file (differences below 1e-12 count as equal) and says how many are the same.

* The file also records the version of the algorithms, the Java version and the kind of computer. Another kind of computer can round the last digit of a calculation differently, and a few runs then give a slightly different result. The page says so when the numbers differ.
* Running times are not compared. A run without a random seed cannot be saved.
* The tasks are in the file. If they come from a public trace, check the terms of the trace before you share it.

## Teaching mode
Teaching mode shows one generation of the genetic algorithm in small steps: the population, the parents, crossover, mutation, the score and what the algorithm learns. Click Next step, or Play to let it run. Next generation continues the same run, up to generation 30.

* Choose SHADE, Fixed GA or Fitness-adaptive GA to see how each one sets its rates.
* The small example has 12 tasks and 4 VMs. The loaded workload works too, with at most 24 tasks and 8 VMs.
* The steps come from a real run. The backend repeats the run with the same random numbers and checks every schedule against the SAMOGA engine before it shows the lesson.

## Your own algorithm
Open Your algorithm to write or upload a short JavaScript scheduler. Three examples are included. Click Check script to try it on the current workload, then Compare it. That opens the Fair comparison page and starts a comparison with your algorithm included. The result appears there.

The script has a function `schedule(problem, tools, setting)`, or a class `Scheduler` with a method `schedule(problem, tools)`, that returns one VM number for every task. The page lists what `problem` and `tools` contain.

It follows the same rules as the built-in algorithms: the same workload, tuning seeds and test seeds, at most the same number of evaluations, and up to 6 settings to tune. The backend scores its schedules again with the SAMOGA evaluator and refuses them if a task is on a VM it does not fit. Its running time is not compared.

The script runs in a sandboxed frame in the browser. It cannot reach the network, the console or saved data, and a single run is stopped after 60 seconds. Random numbers come from the seed, so the same script gives the same result again.

With a fourth algorithm there are six pairs instead of three, so the Holm correction is stricter for every pair.

## All checks
In another terminal:
```bash
# from the repository root
python3 -m venv .checks-venv
source .checks-venv/bin/activate
python -m pip install -r requirements-checks.txt
python checks/run_checks.py
```

The checks compile source, exercise canonical evaluator/RSI, parser, Min-Min, legacy service, capacity-aware service, reservation invariants, Python metrics, seeded benchmark repeatability and HTTP integration. A JDK is required for compilation; it is also required to rebuild with Maven.

## Research experiments (SAMOGA)
The thesis experiments run the SAMOGA jar directly, not through SACO. See `samoga_fixed_repaired/README.md` for the GA modes, the Alibaba 2018 workload model, the heterogeneous four-resource VM fleet with capacity constraints, and `scripts/run_comparison.py`. The trace has no storage or bandwidth, so the Alibaba parser generates those task demands (log-normal draws by default, or values derived from RAM and CPU with `--resource-model proxy`). They are modelling assumptions, not trace measurements.

Note: `backend/libs/samoga-framework-1.0.0.jar` is built from the current SAMOGA source. Rebuild and copy it (below) after changing SAMOGA.

## Rebuild after later source changes
Build SAMOGA, copy its JAR to SACO, then build SACO:
```bash
cd samoga_fixed_repaired
mvn clean package -DskipTests
cp target/samoga-framework-1.0.0.jar ../saco_full_build_repaired/backend/libs/
cd ../saco_full_build_repaired/backend
mvn clean package -DskipTests
```

## Implemented and limits
capacityAware is off by default in the API. The console switches it on. Every task and VM needs explicit cpuCores; no inference from cpuRequest. Eligibility checks that each task fits the VM on all four resources (CPU cores, RAM, storage, bandwidth), and concurrent reservations are checked over time. Impossible requests are declined before async submission. Initialization and mutation repair and the existing reassignment path respect eligibility. Final assignments undergo automatic reservation simulation. The optimizer metrics remain serial-objective metrics; execution metrics are returned separately.

The validator retains fixed MI/MIPS durations even when tasks overlap. CPU, RAM, storage and bandwidth utilization describe simulated reservations, not measured hardware utilization. Arrival times affect execution simulation, not optimizer fitness. No starvation guarantee, CPU-sharing model, dynamic capacity, live cluster deployment or software novelty is established. Reported capacityViolations is not an independent audit counter; tests separately inspect overlapping resource reservations.

Editing the RAM-test fixture changed workload settings without rerunning its recorded optimization; use it only as a validation test. Current tests/results are not a full research experiment.
