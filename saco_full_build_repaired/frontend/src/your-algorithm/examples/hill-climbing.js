// Starts with a random schedule, moves a few tasks at a time and keeps every
// change that is not worse.
const name = 'Hill climbing';

// Up to 6 settings. The best one is found during tuning, as for every algorithm.
const settings = [
  {label: 'move 1 task', moves: 1},
  {label: 'move 2 tasks', moves: 2},
  {label: 'move 4 tasks', moves: 4},
  {label: 'move 8 tasks', moves: 8}
];

function schedule(problem, tools, setting) {
  const pick = t => {
    const choices = tools.allowedVms[t];
    return choices[tools.randomInt(choices.length)];
  };
  let current = problem.tasks.map((_, t) => pick(t));
  let fitness = tools.evaluate(current);   // lower is better

  while (tools.evaluationsLeft() > 0) {
    const next = current.slice();
    for (let i = 0; i < setting.moves; i++) {
      const t = tools.randomInt(next.length);
      next[t] = pick(t);
    }
    const nextFitness = tools.evaluate(next);
    if (nextFitness <= fitness) {
      current = next;
      fitness = nextFitness;
    }
  }
  return current;
}
