import {api, downloadFile} from './backgroundJob.js';
import {validateWorkload} from './WorkloadManager.jsx';
import {openSandbox, runEverySetting, runForComparison} from './your-algorithm/sandbox.js';

/**
 * An experiment file holds everything needed to repeat an experiment: the tasks
 * and VMs, all settings and seeds, the user's own script if there was one, and
 * the numbers it gave.
 */
const FORMAT = 'saco-experiment';
const VERSION = 1;
const TINY = 1e-12;   // rounding in the last digit is not a difference

export const TYPES = {
  single: 'Single run',
  multiseed: 'Multi-seed experiment',
  comparison: 'Fair comparison',
  sensitivity: 'Sensitivity study'
};

const ALGORITHM_NAMES = {SHADE: 'SHADE', FIXED: 'Fixed GA', FITNESS_ADAPTIVE: 'Fitness-adaptive GA'};
const ALGORITHMS = Object.keys(ALGORITHM_NAMES);

export const workloadOf = ({type, request}) => type === 'single' ? request : request.workload;

// Results

const singleNumber = (request, result) => ({
  group: ALGORITHM_NAMES[request.algorithmMode],
  name: `seed ${request.seed}`,
  fitness: result.metrics.compositeFitness,
  makespan: result.metrics.makespan
});

/** Every number an experiment produced, in a fixed order. */
const RESULTS = {
  single: (result, request) => ({numbers: [singleNumber(request, result)]}),

  multiseed: records => ({
    numbers: records.map(r => singleNumber(r.request, r.result)).sort((a, b) =>
      a.group.localeCompare(b.group) || a.name.localeCompare(b.name, 'en', {numeric: true}))
  }),

  comparison: result => ({
    conclusion: result.conclusion,
    numbers: [
      ...result.algorithms.flatMap(a => a.runs.map(r =>
        ({group: a.name, name: `seed ${r.seed}`, fitness: r.fitness, makespan: r.makespan}))),
      ...result.baselines.map(b =>
        ({group: b.name, name: 'its one schedule', fitness: b.fitness, makespan: b.makespan})),
      ...result.tuning.map(t =>
        ({group: `${t.name}, tuning`, name: t.setting, fitness: t.meanFitness}))
    ]
  }),

  sensitivity: result => ({
    conclusion: result.conclusion,
    numbers: result.algorithms.flatMap(a => a.settings.flatMap(s => s.runs.map(r =>
      ({group: a.name, name: `${s.setting}, seed ${r.seed}`, fitness: r.fitness, makespan: r.makespan}))))
  })
};

// Saving

/** Why an experiment cannot be repeated exactly, or null when it can. */
export function whyNotSaved(experiment) {
  if (!experiment) return 'This result is from before experiment files existed. Run it again to save it.';
  if (experiment.type === 'single' && !Number.isInteger(experiment.request.seed)) {
    return 'This run had no random seed, so it cannot be repeated.';
  }
  return null;
}

export async function saveExperimentFile({type, request, algorithm}, result) {
  const file = {
    format: FORMAT,
    version: VERSION,
    type,
    savedAt: new Date().toISOString(),
    environment: await api('/environment'),
    request,
    ...(algorithm ? {algorithm: {name: algorithm.name, script: algorithm.script}} : {}),
    results: RESULTS[type](result, request)
  };
  downloadFile(JSON.stringify(file, null, 1), `saco-${type}-${file.savedAt.slice(0, 10)}.json`,
    'application/json');
}

// Opening

export function readExperimentFile(text) {
  let file;
  try {
    file = JSON.parse(text);
  } catch {
    throw new Error('This is not an experiment file. Choose a .json file made with Save experiment file.');
  }
  if (file?.format !== FORMAT) {
    throw new Error('This is not an experiment file. Choose a .json file made with Save experiment file.');
  }
  if (file.version > VERSION) {
    throw new Error('This file was made with a newer version of the app. Update the app to open it.');
  }
  const numbers = file.results?.numbers;
  if (!TYPES[file.type] || !file.request || !Array.isArray(numbers) || !numbers.length ||
      numbers.some(n => typeof n?.group !== 'string' || !Number.isFinite(n.fitness))) {
    throw new Error('This experiment file is damaged or incomplete.');
  }
  const workload = workloadOf(file);
  const problems = validateWorkload(workload?.tasks, workload?.vms);
  if (problems.length) throw new Error(`The workload in this file is not valid. ${problems[0]}`);
  if (file.type === 'multiseed' && !file.request.seeds?.every?.(Number.isInteger)) {
    throw new Error('This experiment file is damaged or incomplete.');
  }
  return file;
}

// Repeating

const sleep = ms => new Promise(resolve => setTimeout(resolve, ms));
const post = body => ({
  method: 'POST', headers: {'Content-Type': 'application/json'}, body: JSON.stringify(body)
});
const range = (first, count) => Array.from({length: count}, (_, i) => first + i);

/** Repeats the experiment in a file. Call stop() to end it early. */
export function repeatExperiment({type, request, algorithm}, onProgress) {
  let stopped = false, sandbox = null;
  const check = () => {
    if (stopped) throw new Error('The run was stopped.');
  };

  async function runOnce(single) {
    const {jobId} = await api('/optimize', post({...single, mode: 'async'}));
    for (;;) {
      check();
      const {status} = await api(`/jobs/${encodeURIComponent(jobId)}`);
      if (status === 'COMPLETE') return api(`/jobs/${encodeURIComponent(jobId)}/result`);
      if (status !== 'RUNNING') throw new Error('The run failed. See the backend window for the reason.');
      await sleep(150);
    }
  }

  async function runScript(run) {
    if (!algorithm) return null;
    sandbox = openSandbox();
    try {
      return await run(sandbox, (completed, total) => onProgress(completed, total, algorithm.name));
    } catch (e) {
      throw new Error(`${algorithm.name}: ${e.message}`);
    } finally {
      sandbox.close();
      sandbox = null;
    }
  }

  async function runJob(path, body) {
    check();
    const {id} = await api(path, post(body));
    const job = `${path}/${encodeURIComponent(id)}`;
    for (;;) {
      if (stopped) await api(job, {method: 'DELETE'});
      check();
      const status = await api(job);
      if (status.status === 'COMPLETE') return status.result;
      if (status.status !== 'RUNNING') throw new Error(status.error || 'The run was stopped.');
      onProgress(status.completedRuns, status.totalRuns, status.phase);
      await sleep(400);
    }
  }

  const run = {
    single: () => runOnce(request),

    async multiseed() {
      const records = [];
      const total = request.seeds.length * ALGORITHMS.length;
      for (const seed of request.seeds) {
        for (const algorithmMode of ALGORITHMS) {
          const single = {...request.workload, seed, algorithmMode};
          records.push({request: single, result: await runOnce(single)});
          onProgress(records.length, total, 'Running');
        }
      }
      return records;
    },

    async comparison() {
      const custom = await runScript((box, progress) => runForComparison(box, algorithm, request.workload,
        range(request.tuningSeedStart, request.tuningSeeds),
        range(request.testSeedStart, request.testSeeds), progress));
      return runJob('/comparisons', {...request, custom});
    },

    async sensitivity() {
      const custom = await runScript((box, progress) => runEverySetting(box, algorithm, request.workload,
        range(request.seedStart, request.seeds), progress));
      return runJob('/sensitivity', {...request, custom});
    }
  };

  return {
    finished: run[type]().then(result => RESULTS[type](result, request)),
    stop() {
      stopped = true;
      sandbox?.close();
    }
  };
}

// Comparing

const same = (a, b) => (a === undefined && b === undefined) || Math.abs(a - b) <= TINY;

/** Compares the numbers in a file with those of the repeated run. */
export function compareResults(saved, repeated) {
  const now = new Map(repeated.numbers.map(n => [`${n.group}\n${n.name}`, n]));
  const rows = saved.numbers.map(n => {
    const match = now.get(`${n.group}\n${n.name}`);
    return {
      group: n.group, name: n.name, saved: n.fitness, now: match?.fitness,
      identical: !!match && same(n.fitness, match.fitness) && same(n.makespan, match.makespan)
    };
  });
  const groups = [...new Set(rows.map(r => r.group))].map(group => {
    const members = rows.filter(r => r.group === group);
    const mean = key => members.reduce((sum, r) => sum + r[key], 0) / members.length;
    return {
      group, total: members.length, identical: members.filter(r => r.identical).length,
      saved: mean('saved'), now: mean('now')
    };
  });
  const identical = rows.filter(r => r.identical).length;
  return {
    rows, groups, identical, total: rows.length,
    allIdentical: identical === rows.length && repeated.numbers.length === rows.length,
    largest: Math.max(...rows.map(r => Math.abs(r.saved - r.now)).filter(Number.isFinite), 0),
    sameConclusion: saved.conclusion === repeated.conclusion
  };
}
