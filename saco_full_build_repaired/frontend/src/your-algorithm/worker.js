// Runs a user's scheduling script. It is loaded as text into a sandboxed frame,
// so the script cannot reach the network, the page or saved data.

function coefficientOfVariation(values) {
  let sum = 0;
  for (const v of values) sum += v;
  const mean = sum / values.length;
  if (mean === 0) return 0;
  let variance = 0;
  for (const v of values) variance += (v - mean) * (v - mean);
  return Math.sqrt(variance / values.length) / mean;
}

// The same score as CompositeFitnessMetric in SAMOGA. The backend scores every
// schedule again and refuses the comparison if the two differ.
function makeScore({tasks, vms, weights, balanceByVmSize}) {
  const lengths = tasks.map(t => Math.trunc(t.lengthMI));
  const reference = lengths.reduce((a, b) => a + b, 0) /
    vms.reduce((a, v) => a + v.mips, 0);
  const resources = ['ramMb', 'storageMb', 'bandwidthMbps', 'cpuCores'];
  const cpuBalance = weights.cpuBalance || 0;
  const demands = resources.map(r => tasks.map(t => t[r]));

  return schedule => {
    const finish = new Array(vms.length).fill(0);
    const count = new Array(vms.length).fill(0);
    const loads = resources.map(() => new Array(vms.length).fill(0));
    for (let t = 0; t < schedule.length; t++) {
      const v = schedule[t];
      finish[v] += lengths[t] / vms[v].mips;
      count[v]++;
      for (let r = 0; r < resources.length; r++) loads[r][v] += demands[r][t];
    }
    if (balanceByVmSize) {
      loads.forEach((load, r) => vms.forEach((vm, v) => { load[v] /= vm[resources[r]]; }));
    }
    const squares = count.reduce((a, c) => a + c * c, 0);
    const fairness = schedule.length * schedule.length / (vms.length * squares);
    return weights.cpu * (Math.max(...finish) / Math.max(reference, 1e-9))
      + weights.ram * coefficientOfVariation(loads[0])
      + weights.storage * coefficientOfVariation(loads[1])
      + weights.bandwidth * coefficientOfVariation(loads[2])
      + weights.fairness * (1 - fairness)
      + (cpuBalance && cpuBalance * coefficientOfVariation(loads[3]));
  };
}

// Seeded random numbers, so the same seed always gives the same result.
function makeRandom(seed) {
  let state = (seed ^ 0x9e3779b9) >>> 0;
  return () => {
    state = (state + 0x6d2b79f5) >>> 0;
    let x = state;
    x = Math.imul(x ^ (x >>> 15), x | 1);
    x ^= x + Math.imul(x ^ (x >>> 7), x | 61);
    return ((x ^ (x >>> 14)) >>> 0) / 4294967296;
  };
}

// Browsers have a built-in Scheduler, which is not the user's class.
const BUILT_IN_SCHEDULER = globalThis.Scheduler;

function load(script) {
  const parts = new Function(`"use strict";
${script}
;return {
  name: typeof name === 'string' ? name : '',
  settings: typeof settings === 'undefined' ? null : settings,
  schedule: typeof schedule === 'function' ? schedule : null,
  Scheduler: typeof Scheduler === 'function' ? Scheduler : null
};`)();

  if (parts.Scheduler === BUILT_IN_SCHEDULER) parts.Scheduler = null;
  if (!parts.schedule && !parts.Scheduler) {
    throw new Error('The script needs a function called schedule or a class called Scheduler.');
  }
  const settings = parts.settings ?? [{label: 'no settings'}];
  if (!Array.isArray(settings) || settings.length < 1 || settings.length > 6) {
    throw new Error('settings must be a list with 1 to 6 entries.');
  }
  settings.forEach((s, i) => {
    if (!s || typeof s !== 'object') throw new Error(`Setting ${i + 1} must be an object.`);
  });
  const labels = settings.map((s, i) => String(s.label ?? `setting ${i + 1}`));
  if (new Set(labels).size !== labels.length) throw new Error('Every setting needs its own label.');
  return {...parts, settings, labels};
}

const OUT_OF_BUDGET = new Error('The evaluation budget is used up.');

function run({script, problem, seed, setting, budget}) {
  const random = makeRandom(seed);
  Math.random = random;

  const algorithm = load(script);
  const {tasks, vms} = problem;
  const allowedVms = tasks.map(t => vms.flatMap((v, j) =>
    !problem.capacityAware || (t.cpuCores <= v.cpuCores && t.ramMb <= v.ramMb &&
      t.storageMb <= v.storageMb && t.bandwidthMbps <= v.bandwidthMbps) ? [j] : []));
  const fits = allowedVms.map(list => {
    const row = new Array(vms.length).fill(false);
    list.forEach(v => { row[v] = true; });
    return row;
  });
  const score = makeScore(problem);

  function check(schedule) {
    if (!Array.isArray(schedule) || schedule.length !== tasks.length) {
      throw new Error(`A schedule must be a list with one VM number for each of the ${tasks.length} tasks.`);
    }
    for (let t = 0; t < schedule.length; t++) {
      const v = schedule[t];
      if (!Number.isInteger(v) || v < 0 || v >= vms.length) {
        throw new Error(`Task ${tasks[t].id} was given VM number ${v}. Use 0 to ${vms.length - 1}.`);
      }
      if (!fits[t][v]) {
        throw new Error(`Task ${tasks[t].id} does not fit VM ${vms[v].id}. Use tools.allowedVms to choose.`);
      }
    }
  }

  let evaluations = 0, best = null, bestFitness = Infinity;
  const tools = Object.freeze({
    random,
    randomInt: n => Math.floor(random() * n),
    allowedVms,
    evaluationsLeft: () => budget - evaluations,
    evaluate(schedule) {
      check(schedule);
      if (evaluations >= budget) throw OUT_OF_BUDGET;
      evaluations++;
      const fitness = score(schedule);
      if (fitness < bestFitness) {
        bestFitness = fitness;
        best = schedule.slice();
      }
      return fitness;
    }
  });

  let result;
  try {
    const chosen = algorithm.settings[setting];
    result = algorithm.schedule
      ? algorithm.schedule({tasks, vms}, tools, chosen)
      : new algorithm.Scheduler(chosen).schedule({tasks, vms}, tools);
  } catch (error) {
    if (error !== OUT_OF_BUDGET) throw error;
    result = best;   // the best schedule found before the budget ran out
  }
  check(result);
  return {schedule: result.slice(), fitness: score(result), evaluations};
}

self.onmessage = ({data}) => {
  try {
    if (data.type === 'load') {
      const {name, labels} = load(data.script);
      self.postMessage({id: data.id, value: {name: name.trim().slice(0, 60), settings: labels}});
    } else {
      self.postMessage({id: data.id, value: run(data)});
    }
  } catch (error) {
    self.postMessage({id: data.id, error: String(error?.message || error)});
  }
};
