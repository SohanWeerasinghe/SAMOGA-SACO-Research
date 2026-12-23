import {useEffect, useRef, useState} from 'react';
import {parseWorkloadCSV, validateWorkload} from './WorkloadManager.jsx';
import {openSandbox, runForComparison} from './your-algorithm/sandbox.js';
import {readAlgorithm} from './your-algorithm/storage.js';
import exampleTasks from './example-workload/tasks.csv?raw';
import exampleVms from './example-workload/vms.csv?raw';

const API = import.meta.env.VITE_API_BASE_URL || '/api/v1';
const STORAGE_KEY = 'saco.fair-comparison.v1';
const SETTINGS = 18;    // 6 settings for each of the 3 built-in algorithms
const ALGORITHMS = 3;
const TEST_SEED_START = 1;
const TUNING_SEED_START = 101;

const VERDICTS = {
  CLEAR: 'Clear difference',
  BORDERLINE: 'Borderline',
  NOT_CLEAR: 'No clear difference'
};

const fmt = (value, digits = 4) =>
  Number.isFinite(value) ? value.toFixed(digits) : '—';

const fmtP = value => value < 0.001 ? '< 0.001' : value.toFixed(3);

async function api(path, options) {
  const response = await fetch(`${API}/comparisons${path}`, options);
  const text = await response.text();
  let data = null;
  try { data = text ? JSON.parse(text) : null; } catch { /* not JSON */ }

  if (!response.ok) {
    const error = new Error(
      data?.error || data?.message || `The backend answered with HTTP ${response.status}.`
    );
    error.status = response.status;
    throw error;
  }
  return data;
}

function readSaved() {
  try {
    return JSON.parse(localStorage.getItem(STORAGE_KEY));
  } catch {
    return null;
  }
}

function save(status) {
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(status));
  } catch {
    // The result still shows; it just will not survive a reload.
  }
}

function downloadCSV(result) {
  const rows = [['algorithm', 'setting', 'seed', 'fitness', 'makespan_seconds']];

  for (const a of result.algorithms) {
    for (const run of a.runs) {
      rows.push([a.name, a.setting, run.seed, run.fitness, run.makespan]);
    }
  }
  for (const b of result.baselines) {
    rows.push([b.name, '', '', b.fitness, b.makespan]);
  }

  const csv = rows
    .map(row => row.map(v => `"${String(v).replaceAll('"', '""')}"`).join(','))
    .join('\r\n');
  const url = URL.createObjectURL(new Blob([csv], {type: 'text/csv;charset=utf-8'}));
  const link = document.createElement('a');
  link.href = url;
  link.download = 'saco-fair-comparison.csv';
  link.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

function Results({result}) {
  const rows = [
    ...result.algorithms.map(a => ({...a, fitness: a.meanFitness, makespan: a.meanMakespan})),
    ...result.baselines
  ].sort((a, b) => a.fitness - b.fitness);

  return <>
    <section className="panel">
      <div className="panel-heading">
        <div>
          <h3>Result</h3>
          <p>{result.tasks} tasks, {result.vms} VMs, {result.evaluationsPerRun} evaluations
            in every run. {result.testSeeds.length} test seeds.
            {result.balanceByVmSize ? ' Load balanced by VM size.' : ''}</p>
        </div>
        <button className="btn btn-secondary btn-small"
          onClick={() => downloadCSV(result)}>Export CSV</button>
      </div>

      <div className="comparison-notice is-valid"><b>{result.conclusion}</b></div>

      <div className="table-scroll">
        <table aria-label="Test results">
          <thead><tr>
            <th>Algorithm</th><th>Chosen setting</th><th>Mean fitness</th>
            <th>SD</th><th>Best</th><th>Worst</th><th>Mean makespan (s)</th>
          </tr></thead>
          <tbody>{rows.map(r => <tr key={r.algorithm}>
            <td>{r.name}</td>
            <td>{r.setting || 'Simple rule, nothing to tune'}</td>
            <td>{fmt(r.fitness)}</td>
            <td>{fmt(r.sdFitness)}</td>
            <td>{fmt(r.minFitness)}</td>
            <td>{fmt(r.maxFitness)}</td>
            <td>{fmt(r.makespan, 2)}</td>
          </tr>)}</tbody>
        </table>
      </div>
      <p className="muted">Lower fitness is better. The best algorithm is at the top.</p>

      <ul className="fair-notes">
        {result.notes.map(note => <li key={note}>{note}</li>)}
      </ul>
    </section>

    <section className="panel">
      <div className="panel-heading">
        <div>
          <h3>Is the difference real?</h3>
          <p>A p-value below 0.05 means the difference is unlikely to be chance.
            It counts as clear only when both tests agree.</p>
        </div>
      </div>
      <div className="table-scroll">
        <table aria-label="Significance tests">
          <thead><tr>
            <th>Pair</th><th>Seeds won</th><th>Mean difference</th>
            <th>t-test p</th><th>Wilcoxon p</th><th>Verdict</th>
          </tr></thead>
          <tbody>{result.pairs.map(p => <tr key={p.a + p.b}>
            <td>{p.nameA} vs {p.nameB}</td>
            <td>{p.aBetterSeeds} vs {p.bBetterSeeds}{p.ties > 0 && ` (${p.ties} equal)`}</td>
            <td>{fmt(p.meanDifference)}</td>
            <td>{fmtP(p.pTTest)}</td>
            <td>{fmtP(p.pWilcoxon)}</td>
            <td><b>{VERDICTS[p.verdict]}</b><div>{p.summary}</div></td>
          </tr>)}</tbody>
        </table>
      </div>
      <p className="muted">Both tests compare the algorithms seed by seed. The p-values are
        Holm-corrected because {result.pairs.length} pairs are tested at once.</p>
    </section>

    <section className="panel">
      <details className="fair-tuning">
        <summary>Tuning details: up to 6 settings per algorithm, {result.tuningSeeds.length} seeds each</summary>
        <div className="table-scroll">
          <table aria-label="Tuning">
            <thead><tr>
              <th>Algorithm</th><th>Setting</th><th>Mean fitness</th><th>SD</th><th></th>
            </tr></thead>
            <tbody>{result.tuning.map(t => <tr key={t.algorithm + t.setting}>
              <td>{t.name}</td>
              <td>{t.setting}</td>
              <td>{fmt(t.meanFitness)}</td>
              <td>{fmt(t.sdFitness)}</td>
              <td>{t.chosen && <b>Chosen</b>}</td>
            </tr>)}</tbody>
          </table>
        </div>
      </details>
    </section>
  </>;
}

export default function FairComparison({
  request, onApply, startNow = false, onStarted, disabled = false
}) {
  const [tuningSeeds, setTuningSeeds] = useState(10);
  const [testSeeds, setTestSeeds] = useState(30);
  const [status, setStatus] = useState(readSaved);
  const [starting, setStarting] = useState(false);
  const [yours] = useState(readAlgorithm);
  const [includeYours, setIncludeYours] = useState(true);
  const [scriptProgress, setScriptProgress] = useState(null);
  const sandbox = useRef(null);
  const resultRef = useRef(null);
  const withYours = includeYours && !!yours?.name;
  const [error, setError] = useState('');

  const running = starting || status?.status === 'RUNNING';
  const id = status?.status === 'RUNNING' ? status.id : null;
  const totalRuns = SETTINGS * Number(tuningSeeds) + ALGORITHMS * Number(testSeeds);

  useEffect(() => {
    if (!id) return;
    let active = true, timer;

    async function poll() {
      try {
        const next = await api(`/${encodeURIComponent(id)}`);
        if (!active) return;
        setStatus(next);
        save(next);
        if (next.status === 'RUNNING') timer = setTimeout(poll, 700);
      } catch (e) {
        if (!active) return;
        if (e.status === 404) {
          // The backend was restarted, so this comparison is gone.
          setStatus(null);
          save(null);
          setError('The backend was restarted, so the running comparison was lost. Start it again.');
        } else {
          setError(e.message);
          timer = setTimeout(poll, 3000);
        }
      }
    }

    poll();
    return () => { active = false; clearTimeout(timer); };
  }, [id]);

  // Leaving the page stops a script that is still running.
  useEffect(() => () => sandbox.current?.close(), []);

  // "Compare it" on the Your algorithm page opens this page and starts at once.
  useEffect(() => {
    if (!startNow) return;
    window.scrollTo(0, 0);
    const timer = setTimeout(() => {
      onStarted();
      if (!running) start();
    });
    return () => clearTimeout(timer);
  }, [startNow]);

  // Bring a new result into view when a comparison finishes on this page.
  const wasRunning = useRef(false);
  useEffect(() => {
    if (wasRunning.current && status?.status === 'COMPLETE') {
      resultRef.current?.scrollIntoView({block: 'start'});
    }
    wasRunning.current = running;
  }, [running, status]);

  function loadExample() {
    setError('');
    onApply({
      ...structuredClone(request),
      tasks: parseWorkloadCSV(exampleTasks, 'tasks'),
      vms: parseWorkloadCSV(exampleVms, 'vms')
    });
  }

  async function start() {
    const problems = validateWorkload(request.tasks, request.vms);
    if (problems.length) {
      setError(problems[0]);
      return;
    }
    setError('');
    setStatus(null);   // an old result must not look like the new one
    setStarting(true);
    try {
      const custom = withYours ? await runYours() : null;
      const started = await api('', {
        method: 'POST',
        headers: {'Content-Type': 'application/json'},
        body: JSON.stringify({
          workload: request,
          tuningSeedStart: TUNING_SEED_START,
          tuningSeeds: Number(tuningSeeds),
          testSeedStart: TEST_SEED_START,
          testSeeds: Number(testSeeds),
          custom
        })
      });
      const next = {
        id: started.id, status: 'RUNNING', phase: 'Waiting', completedRuns: 0, totalRuns
      };
      setStatus(next);
      save(next);
    } catch (e) {
      setError(e.message);
    } finally {
      setStarting(false);
    }
  }

  async function runYours() {
    const seeds = (first, count) => Array.from({length: Number(count)}, (_, i) => first + i);
    sandbox.current = openSandbox();
    setScriptProgress({completed: 0, total: 1});
    try {
      return await runForComparison(sandbox.current, yours, request,
        seeds(TUNING_SEED_START, tuningSeeds), seeds(TEST_SEED_START, testSeeds),
        (completed, total) => setScriptProgress({completed, total}));
    } catch (e) {
      throw new Error(`${yours.name}: ${e.message}`);
    } finally {
      sandbox.current.close();
      sandbox.current = null;
      setScriptProgress(null);
    }
  }

  async function stop() {
    if (sandbox.current) {
      sandbox.current.close();
      return;
    }
    try {
      await api(`/${encodeURIComponent(id)}`, {method: 'DELETE'});
    } catch (e) {
      setError(e.message);
    }
  }

  return <>
    <div className="page-intro compact">
      <div className="eyebrow">RESEARCH / FAIR COMPARISON</div>
      <h1>Fair comparison</h1>
      <p>Tunes every algorithm equally, tests them all on the same seeds, and checks
        whether the difference is real or just chance.</p>
    </div>

    <section className="panel">
      <div className="panel-heading">
        <div>
          <h3>Current workload</h3>
          <p>{request.tasks.length} tasks · {request.vms.length} VMs</p>
        </div>
        <button className="btn btn-secondary btn-small"
          disabled={running || disabled} onClick={loadExample}>
          Load example workload
        </button>
      </div>

      <div className="multiseed-input-grid">
        <label>
          Tuning seeds (2–30)
          <input type="number" min="2" max="30" step="1" value={tuningSeeds}
            disabled={running || disabled}
            onChange={e => setTuningSeeds(e.target.value)}/>
        </label>
        <label>
          Test seeds (5–60)
          <input type="number" min="5" max="60" step="1" value={testSeeds}
            disabled={running || disabled}
            onChange={e => setTestSeeds(e.target.value)}/>
        </label>
      </div>

      <label className="fair-option">
        <input type="checkbox" checked={!!request.balanceByVmSize}
          disabled={running || disabled}
          onChange={e => onApply({...request, balanceByVmSize: e.target.checked})}/>
        Balance load by VM size, as in the Alibaba experiments. A VM twice as large
        is then expected to carry twice the load.
      </label>

      {yours?.name && <label className="fair-option">
        <input type="checkbox" checked={includeYours} disabled={running || disabled}
          onChange={e => setIncludeYours(e.target.checked)}/>
        Include your algorithm: {yours.name}
      </label>}

      <p className="muted">
        <span>{totalRuns} runs</span>{withYours && ' plus yours'} · {request.maxEvaluations} evaluations per run ·
        population {request.populationSize}. The workload, weights, budget and population
        come from the Experiment builder.
      </p>

      <div className="actions">
        <button className="btn btn-primary" disabled={running || disabled} onClick={start}>
          {running ? 'Comparison running…' : 'Start fair comparison'}
        </button>
        {(id || scriptProgress) && <button className="btn btn-secondary" onClick={stop}>Stop</button>}
      </div>

      {scriptProgress && <div className="fair-progress" role="status">
        <progress value={scriptProgress.completed} max={scriptProgress.total}/>
        <span>{yours.name}: {scriptProgress.completed} of {scriptProgress.total} runs finished</span>
      </div>}
      {status?.status === 'RUNNING' && <div className="fair-progress" role="status">
        <progress value={status.completedRuns} max={status.totalRuns}/>
        <span>{status.phase}: {status.completedRuns} of {status.totalRuns} runs finished</span>
      </div>}
      {status?.status === 'STOPPED' && <p role="status">The comparison was stopped.</p>}
    </section>

    {(error || status?.status === 'FAILED') &&
      <div className="comparison-notice is-warning" role="alert">
        {error || `The comparison failed: ${status.error}`}
      </div>}

    <div ref={resultRef}>
      {status?.status === 'COMPLETE' && <Results result={status.result}/>}
    </div>
  </>;
}
