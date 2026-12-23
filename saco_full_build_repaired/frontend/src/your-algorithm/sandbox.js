import workerSource from './worker.js?raw';

const RUN_LIMIT_MS = 60000;

const FRAME = `<!DOCTYPE html>
<meta http-equiv="Content-Security-Policy"
  content="default-src 'none'; script-src 'unsafe-inline' 'unsafe-eval' blob:; worker-src blob:">
<script>
let worker;
addEventListener('message', ({data}) => {
  if (data.workerSource) {
    worker = new Worker(URL.createObjectURL(new Blob([data.workerSource], {type: 'text/javascript'})));
    worker.onmessage = e => parent.postMessage(e.data, '*');
    worker.onerror = e => parent.postMessage({failed: e.message || 'The script could not be started.'}, '*');
  } else {
    worker.postMessage(data);
  }
});
</script>`;

/**
 * Runs a user's script in a worker inside a sandboxed frame. The frame has no
 * network access and cannot see this page or its saved data.
 */
export function openSandbox() {
  const frame = document.createElement('iframe');
  frame.setAttribute('sandbox', 'allow-scripts');
  frame.title = 'Script sandbox';
  frame.hidden = true;
  frame.srcdoc = FRAME;

  const ready = new Promise(resolve => {
    frame.onload = () => {
      frame.contentWindow.postMessage({workerSource}, '*');
      resolve();
    };
  });
  document.body.append(frame);

  let nextId = 1, waiting = null, closed = false;

  function settle(action, value) {
    if (!waiting) return;
    const {resolve, reject, timer} = waiting;
    waiting = null;
    clearTimeout(timer);
    (action === 'resolve' ? resolve : reject)(value);
  }

  function onMessage({source, data}) {
    if (source !== frame.contentWindow || !waiting) return;
    if (data.failed) settle('reject', new Error(data.failed));
    else if (data.id !== waiting.id) return;
    else if (data.error) settle('reject', new Error(data.error));
    else settle('resolve', data.value);
  }
  window.addEventListener('message', onMessage);

  function close(reason = 'The script was stopped.') {
    if (closed) return;
    closed = true;
    window.removeEventListener('message', onMessage);
    frame.remove();   // also ends the worker, even in an endless loop
    settle('reject', new Error(reason));
  }

  async function send(message) {
    await ready;
    if (closed) throw new Error('The script was stopped.');
    return new Promise((resolve, reject) => {
      const id = nextId++;
      const timer = setTimeout(
        () => close('The script took longer than 60 seconds for one run.'), RUN_LIMIT_MS);
      waiting = {id, resolve, reject, timer};
      frame.contentWindow.postMessage({...message, id}, '*');
    });
  }

  return {
    load: script => send({type: 'load', script}),
    run: job => send({type: 'run', ...job}),
    close
  };
}

function problemOf(request) {
  return {
    tasks: request.tasks,
    vms: request.vms,
    weights: request.weights,
    capacityAware: !!request.capacityAware,
    balanceByVmSize: !!request.balanceByVmSize
  };
}

/** One run with the first setting, to see whether the script works. */
export async function tryScript(script, request) {
  const sandbox = openSandbox();
  try {
    const info = await sandbox.load(script);
    const started = performance.now();
    const result = await sandbox.run({
      script, problem: problemOf(request), seed: 1, setting: 0, budget: request.maxEvaluations
    });
    return {...info, ...result, milliseconds: performance.now() - started};
  } finally {
    sandbox.close();
  }
}

async function runSeeds(sandbox, script, request, setting, seeds, onRun) {
  const runs = [];
  for (const seed of seeds) {
    const result = await sandbox.run({
      script, problem: problemOf(request), seed, setting, budget: request.maxEvaluations
    });
    runs.push({seed, ...result});
    onRun();
  }
  return runs;
}

/**
 * Tunes and tests a script the same way as the built-in algorithms. Returns the
 * schedules, which the backend scores again.
 */
export async function runForComparison(sandbox, {script, name}, request, tuningSeeds, testSeeds, onProgress) {
  const {settings: labels} = await sandbox.load(script);
  const total = labels.length * tuningSeeds.length + testSeeds.length;
  let completed = 0;
  const onRun = () => onProgress(++completed, total);

  const mean = runs => runs.reduce((sum, r) => sum + r.fitness, 0) / runs.length;
  const settings = [];
  for (let i = 0; i < labels.length; i++) {
    settings.push({
      label: labels[i], runs: await runSeeds(sandbox, script, request, i, tuningSeeds, onRun)
    });
  }
  let chosen = 0;
  settings.forEach((s, i) => {
    if (mean(s.runs) < mean(settings[chosen].runs)) chosen = i;
  });
  const testRuns = await runSeeds(sandbox, script, request, chosen, testSeeds, onRun);
  return {name, settings, chosen, testRuns};
}

/** Runs a script with each of its settings. Null when it has only one. */
export async function runEverySetting(sandbox, {script, name}, request, seeds, onProgress) {
  const {settings: labels} = await sandbox.load(script);
  if (labels.length < 2) return null;
  let completed = 0;
  const onRun = () => onProgress(++completed, labels.length * seeds.length);
  const settings = [];
  for (let i = 0; i < labels.length; i++) {
    settings.push({label: labels[i], runs: await runSeeds(sandbox, script, request, i, seeds, onRun)});
  }
  return {name, settings};
}
