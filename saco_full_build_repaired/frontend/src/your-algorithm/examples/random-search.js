// The same idea written as a class. Tries random schedules and keeps the best.
const name = 'Random search';

class Scheduler {
  schedule(problem, tools) {
    let best = null, bestFitness = Infinity;
    while (tools.evaluationsLeft() > 0) {
      const next = tools.allowedVms.map(vms => vms[tools.randomInt(vms.length)]);
      const fitness = tools.evaluate(next);
      if (fitness < bestFitness) { best = next; bestFitness = fitness; }
    }
    return best;
  }
}
