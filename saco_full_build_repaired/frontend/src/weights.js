/** The calculations behind the weight sliders. Shares are {makespan, cost, balance} and add up to 1. */

export const GOALS = [['makespan', 'Makespan'], ['cost', 'Cost'], ['balance', 'Balance']];

const BALANCE_PARTS = ['ram', 'storage', 'bandwidth', 'fairness', 'cpuBalance'];
const PLACES = [1, 2, 3, 4, 6];   // where the backend puts them in the parts of a run
const DEFAULTS = {ram: 0.2, storage: 0.15, bandwidth: 0.15, fairness: 0.1, cpuBalance: 0};
const RESAMPLES = 1000;
export const CLEAR = 0.975;   // as in the sensitivity view

const total = values => values.reduce((sum, v) => sum + v, 0);
const mean = values => total(values) / values.length;

export function sharesOf(sliders) {
  const sum = total(GOALS.map(([goal]) => sliders[goal]));
  return Object.fromEntries(GOALS.map(([goal]) => [goal, sum ? sliders[goal] / sum : 1 / GOALS.length]));
}

/** The slider positions that give the weights of Run an experiment. */
export function slidersOf(weights) {
  const makespan = Math.round(weights.cpu * 100);
  return {makespan, cost: 0, balance: 100 - makespan};
}

/** How the balance parts share the balance weight. They keep the proportions of the builder. */
function insideBalance(weights) {
  const sum = total(BALANCE_PARTS.map(part => weights[part] ?? 0));
  const from = sum > 0 ? weights : DEFAULTS;
  const all = total(BALANCE_PARTS.map(part => from[part] ?? 0));
  return BALANCE_PARTS.map(part => (from[part] ?? 0) / all);
}

/** The workload weights and the cost weight to run with. */
export function weightsFor(shares, weights) {
  const rest = shares.makespan + shares.balance;
  const same = Math.abs(shares.makespan - weights.cpu * rest) < 1e-9;
  // Unchanged proportions keep the exact numbers, so the run repeats the other pages.
  if (!rest || same) return {weights, cost: shares.cost};
  const inside = insideBalance(weights);
  return {
    weights: {
      cpu: shares.makespan / rest,
      ...Object.fromEntries(BALANCE_PARTS.map((part, i) => [part, shares.balance / rest * inside[i]]))
    },
    cost: shares.cost
  };
}

/** Prices to start with. A VM that is twice as fast costs about 2.5 times as much. */
export function examplePrices(vms) {
  return vms.map(vm => Number((0.04 * (vm.mips / 1000) ** 1.3).toPrecision(2)));
}

/** Every algorithm with the makespan, cost and balance part of each run. */
export function contestants(result, weights) {
  const inside = insideBalance(weights);
  const goals = run => ({
    makespan: run.parts[0],
    balance: total(inside.map((share, i) => share * (run.parts[PLACES[i]] ?? 0))),
    cost: run.parts[5]
  });
  const row = (a, runs) => ({
    key: a.algorithm, name: a.name, runs: runs.map(goals),
    seconds: mean(runs.map(r => r.makespan)), dollars: mean(runs.map(r => r.cost))
  });
  return [
    ...result.algorithms.map(a => row(a, a.runs)),
    ...result.baselines.map(b => row(b, result.testSeeds.map(() => b)))
  ];
}

const score = (goals, shares) => total(GOALS.map(([goal]) => shares[goal] * goals[goal]));

/** The contestants from best to worst, with the size of each part of the mean fitness. */
export function rank(rows, shares) {
  return rows.map(row => {
    const parts = Object.fromEntries(GOALS.map(([goal]) =>
      [goal, shares[goal] * mean(row.runs.map(r => r[goal]))]));
    return {...row, parts, fitness: total(Object.values(parts))};
  }).sort((a, b) => a.fitness - b.fitness);
}

/** Which seeds are drawn in every resample. Always the same draws, so the page gives stable numbers. */
export function resamples(seeds) {
  let state = 20261;
  const random = () => {   // mulberry32
    state = (state + 0x6D2B79F5) | 0;
    let t = Math.imul(state ^ (state >>> 15), 1 | state);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 2 ** 32;
  };
  return Array.from({length: RESAMPLES}, () =>
    Array.from({length: seeds}, () => Math.floor(random() * seeds)));
}

/** How often each algorithm has the lowest mean when the seeds are drawn again. Ties are shared. */
export function chanceOfFirst(rows, shares, draws) {
  const fitness = rows.map(row => row.runs.map(run => score(run, shares)));
  const wins = rows.map(() => 0);
  for (const draw of draws) {
    const means = fitness.map(values => mean(draw.map(i => values[i])));
    const best = Math.min(...means);
    const first = means.map(m => m - best < 1e-12);
    const count = first.filter(Boolean).length;
    first.forEach((is, i) => { if (is) wins[i] += 1 / count; });
  }
  return Object.fromEntries(rows.map((row, i) => [row.key, wins[i] / draws.length]));
}

/** Who has the lowest mean when one goal goes from 0% to 100% and the others keep their proportions. */
export function winnersAlong(goal, rows, shares) {
  const others = GOALS.map(([g]) => g).filter(g => g !== goal);
  const rest = total(others.map(g => shares[g]));
  const ranges = [];
  for (let percent = 0; percent <= 100; percent++) {
    const at = {[goal]: percent / 100};
    for (const g of others) at[g] = (1 - percent / 100) * (rest ? shares[g] / rest : 1 / others.length);
    const {name} = rank(rows, at)[0];
    const last = ranges.at(-1);
    if (last?.name === name) last.to = percent;
    else ranges.push({name, from: percent, to: percent});
  }
  return ranges;
}
