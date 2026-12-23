// Puts the longest tasks first, each on the VM that finishes it earliest.
const name = 'Longest task first';

function schedule(problem, tools) {
  const {tasks, vms} = problem;
  const order = tasks.map((_, t) => t).sort((a, b) => tasks[b].lengthMI - tasks[a].lengthMI);
  const finish = vms.map(() => 0);
  const result = [];

  for (const t of order) {
    let best = -1, bestTime = Infinity;
    for (const v of tools.allowedVms[t]) {
      const time = finish[v] + tasks[t].lengthMI / vms[v].mips;
      if (time < bestTime) { best = v; bestTime = time; }
    }
    result[t] = best;
    finish[best] = bestTime;
  }
  return result;   // one VM number for every task
}
