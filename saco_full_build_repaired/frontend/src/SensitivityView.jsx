import {useEffect, useRef, useState} from 'react';
import {downloadRows, useBackgroundJob} from './backgroundJob.js';
import SaveExperiment from './SaveExperiment.jsx';
import {validateWorkload} from './WorkloadManager.jsx';
import {openSandbox, runEverySetting} from './your-algorithm/sandbox.js';
import {readAlgorithm} from './your-algorithm/storage.js';

const SEED_START = 101;   // the tuning seeds of the fair comparison
const CHANGES = {
  OWN: {label: "Each algorithm's own settings", settings: 18},
  POPULATION: {label: 'Population size, from 10 to 160', settings: 15}
};

const fmt = value => value.toFixed(4);
const fmtP = value => value < 0.001 ? '< 0.001' : value.toFixed(3);

/** Round numbers between the smallest and the largest value. */
function ticksBetween(low, high) {
  const rough = (high - low) / 4;
  const power = 10 ** Math.floor(Math.log10(rough));
  const step = [1, 2, 5, 10].map(m => m * power).find(s => s >= rough);
  const digits = Math.max(0, -Math.floor(Math.log10(step) + 1e-9));
  const ticks = [];
  for (let i = Math.ceil(low / step); i * step <= high; i++) ticks.push((i * step).toFixed(digits));
  return ticks;
}

/** One line per algorithm, from its best to its worst setting, with a dot for each. */
function RangeChart({algorithms}) {
  const [shown, setShown] = useState(null);
  const means = algorithms.flatMap(a => a.settings.map(s => s.meanFitness));
  const smallest = Math.min(...means), largest = Math.max(...means);
  const margin = (largest - smallest) * 0.06 || 0.01;
  const low = smallest - margin, high = largest + margin;
  const at = value => `${(value - low) / (high - low) * 100}%`;

  return <figure className="range-chart" aria-label="Mean fitness with every setting">
    <div className="range-key">
      <span><i className="range-dot is-best"/>Best setting</span>
      <span><i className="range-dot"/>Other settings</span>
    </div>
    {algorithms.map(a => <div className="range-row" key={a.algorithm}>
      <strong>{a.name}</strong>
      <div className="range-track">
        <span className="range-line" style={{
          left: at(a.settings[a.best].meanFitness),
          right: `calc(100% - ${at(a.settings[a.worst].meanFitness)})`
        }}/>
        {a.settings.map((s, i) => {
          const key = a.algorithm + i;
          return <span key={key} className="range-target" tabIndex="0" role="img"
            aria-label={`${a.name}, ${s.setting}: ${fmt(s.meanFitness)}`}
            style={{left: at(s.meanFitness), zIndex: i === a.best || shown === key ? 2 : 1}}
            onMouseEnter={() => setShown(key)} onMouseLeave={() => setShown(null)}
            onFocus={() => setShown(key)} onBlur={() => setShown(null)}>
            <i className={`range-dot ${i === a.best ? 'is-best' : ''}`}/>
            {shown === key && <span className={`range-tip ${
              (s.meanFitness - low) / (high - low) > 0.5 ? 'is-left' : ''}`}>
              <b>{fmt(s.meanFitness)}</b>{s.setting}</span>}
          </span>;
        })}
      </div>
      <span className="range-value">moves {fmt(a.range)}</span>
    </div>)}
    <div className="range-row range-axis" aria-hidden="true">
      <span/>
      <div className="range-track">
        {ticksBetween(low, high).map(t => <span key={t} style={{left: at(Number(t))}}>{t}</span>)}
      </div>
      <span/>
    </div>
    <figcaption className="muted">Mean fitness, lower is better. A short line means the settings
      hardly matter. Point at a dot to see its setting.</figcaption>
  </figure>;
}

function exportCSV(result) {
  const rows = [['algorithm', 'setting', 'seed', 'fitness', 'makespan_seconds']];
  for (const a of result.algorithms)
    for (const s of a.settings)
      for (const run of s.runs) rows.push([a.name, s.setting, run.seed, run.fitness, run.makespan]);
  downloadRows(rows, 'saco-sensitivity.csv');
}

function Results({result, experiment}) {
  return <>
    <section className="panel">
      <div className="panel-heading">
        <div>
          <h3>Result</h3>
          <p>{result.tasks} tasks, {result.vms} VMs, {result.evaluationsPerRun} evaluations
            in every run, {result.seeds.length} seeds per setting.
            {result.change === 'OWN' && ` Population ${result.populationSize}.`}
            {result.balanceByVmSize ? ' Load balanced by VM size.' : ''}</p>
        </div>
        <div className="result-buttons">
          <SaveExperiment experiment={experiment} result={result}/>
          <button className="btn btn-secondary btn-small"
            onClick={() => exportCSV(result)}>Export CSV</button>
        </div>
      </div>

      <div className="comparison-notice is-valid"><b>{result.conclusion}</b></div>
      <RangeChart algorithms={result.algorithms}/>

      <div className="table-scroll">
        <table aria-label="Sensitivity">
          <thead><tr>
            <th>Algorithm</th><th>Best setting</th><th>Worst setting</th>
            <th>Move</th><th>Average loss</th><th>Do the settings matter?</th>
          </tr></thead>
          <tbody>{result.algorithms.map(a => <tr key={a.algorithm}>
            <td><strong>{a.name}</strong></td>
            {[a.best, a.worst].map((index, i) => <td key={i}>{fmt(a.settings[index].meanFitness)}
              <div className="muted">{a.settings[index].setting}</div></td>)}
            <td>{fmt(a.range)}</td>
            <td>{fmt(a.averageLoss)}</td>
            <td><b>{a.settingsMatter ? 'Yes' : 'Not clearly'}</b>
              <div className="muted">p {a.pSettings < 0.001 ? '' : '= '}{fmtP(a.pSettings)}</div></td>
          </tr>)}</tbody>
        </table>
      </div>
      <ul className="fair-notes">
        <li>Move is the gap between the worst and the best setting. Average loss is what you lose on
          average if you pick one of these settings at random instead of the best one.</li>
        <li>The settings matter when a Friedman test over the seeds gives p below 0.05, Holm-corrected
          for {result.algorithms.length} algorithms.</li>
        {result.notes.map(note => <li key={note}>{note}</li>)}
      </ul>
    </section>

    <section className="panel">
      <details className="fair-tuning">
        <summary>All settings</summary>
        <div className="table-scroll">
          <table aria-label="All settings">
            <thead><tr><th>Algorithm</th><th>Setting</th><th>Mean fitness</th><th>SD</th><th></th></tr></thead>
            <tbody>{result.algorithms.flatMap(a => a.settings.map((s, i) =>
              <tr key={a.algorithm + s.setting}>
                <td>{a.name}</td><td>{s.setting}</td><td>{fmt(s.meanFitness)}</td><td>{fmt(s.sdFitness)}</td>
                <td>{a.range > 0 && (i === a.best ? <b>Best</b> : i === a.worst && 'Worst')}</td>
              </tr>))}</tbody>
          </table>
        </div>
      </details>
    </section>
  </>;
}

export default function SensitivityView({request, disabled = false}) {
  const [change, setChange] = useState('OWN');
  const [seeds, setSeeds] = useState(10);
  const [yours] = useState(readAlgorithm);
  const [includeYours, setIncludeYours] = useState(true);
  const [scriptProgress, setScriptProgress] = useState(null);
  const [skipped, setSkipped] = useState(false);
  const [starting, setStarting] = useState(false);
  const job = useBackgroundJob('/sensitivity', 'saco.sensitivity.v1', 'study');
  const {status, error, setError} = job;
  const sandbox = useRef(null);
  const resultRef = useRef(null);

  const running = starting || job.running;
  const locked = running || disabled;
  const withYours = change === 'OWN' && includeYours && !!yours?.name;
  const totalRuns = CHANGES[change].settings * Number(seeds);

  // Leaving the page stops a script that is still running.
  useEffect(() => () => sandbox.current?.close(), []);

  const wasRunning = useRef(false);
  useEffect(() => {
    if (wasRunning.current && status?.status === 'COMPLETE') {
      resultRef.current?.scrollIntoView({block: 'start'});
    }
    wasRunning.current = running;
  }, [running, status]);

  async function runYours() {
    sandbox.current = openSandbox();
    setScriptProgress({completed: 0, total: 1});
    try {
      return await runEverySetting(sandbox.current, yours, request,
        Array.from({length: Number(seeds)}, (_, i) => SEED_START + i),
        (completed, total) => setScriptProgress({completed, total}));
    } catch (e) {
      throw new Error(`${yours.name}: ${e.message}`);
    } finally {
      sandbox.current.close();
      sandbox.current = null;
      setScriptProgress(null);
    }
  }

  async function start() {
    const problems = validateWorkload(request.tasks, request.vms);
    if (problems.length) return setError(problems[0]);
    if (!Number.isInteger(Number(seeds)) || seeds < 5 || seeds > 60) {
      return setError('Seeds per setting must be a whole number from 5 to 60.');
    }
    setError('');
    job.clear();   // an old result must not look like the new one
    setStarting(true);
    try {
      const custom = withYours ? await runYours() : null;
      setSkipped(withYours && !custom);
      const body = {workload: request, change, seedStart: SEED_START, seeds: Number(seeds)};
      await job.start({...body, custom}, totalRuns,
        {type: 'sensitivity', request: body, algorithm: custom && yours});
    } catch (e) {
      setError(e.message);
    } finally {
      setStarting(false);
    }
  }

  function stop() {
    if (sandbox.current) sandbox.current.close();
    else job.stop();
  }

  return <>
    <div className="page-intro compact">
      <div className="eyebrow">RESEARCH / SENSITIVITY</div>
      <h1>Sensitivity view</h1>
      <p>Shows how much the result of each algorithm moves when its settings change. An
        algorithm that hardly moves is easier to use, because a poor setting costs little.</p>
    </div>

    <section className="panel">
      <div className="panel-heading"><div>
        <h3>Current workload</h3>
        <p>{request.tasks.length} tasks · {request.vms.length} VMs</p>
      </div></div>

      <div className="multiseed-input-grid">
        <label>What to change
          <select value={change} disabled={locked} onChange={e => setChange(e.target.value)}>
            {Object.entries(CHANGES).map(([key, {label}]) => <option key={key} value={key}>{label}</option>)}
          </select>
        </label>
        <label>Seeds per setting (5–60)
          <input type="number" min="5" max="60" step="1" value={seeds} disabled={locked}
            onChange={e => setSeeds(e.target.value)}/>
        </label>
      </div>

      {yours?.name && change === 'OWN' && <label className="fair-option">
        <input type="checkbox" checked={includeYours} disabled={locked}
          onChange={e => setIncludeYours(e.target.checked)}/>
        Include your algorithm: {yours.name}
      </label>}

      <p className="muted">
        <span>{totalRuns} runs</span>{withYours && ' plus yours'} · {request.maxEvaluations} evaluations per
        run{change === 'OWN' && ` · population ${request.populationSize}`}.{' '}
        {change === 'OWN'
          ? 'Each algorithm runs with the same 6 settings as in the Fair comparison.'
          : 'Each algorithm runs with populations of 10, 20, 40, 80 and 160. Nothing else changes.'}
      </p>

      <div className="actions">
        <button className="btn btn-primary" disabled={locked} onClick={start}>
          {running ? 'Trying the settings…' : 'Show the sensitivity'}
        </button>
        {(job.running || scriptProgress) &&
          <button className="btn btn-secondary" onClick={stop}>Stop</button>}
      </div>

      {scriptProgress && <div className="fair-progress" role="status">
        <progress value={scriptProgress.completed} max={scriptProgress.total}/>
        <span>{yours.name}: {scriptProgress.completed} of {scriptProgress.total} runs finished</span>
      </div>}
      {job.running && <div className="fair-progress" role="status">
        <progress value={status.completedRuns} max={status.totalRuns}/>
        <span>{status.phase}: {status.completedRuns} of {status.totalRuns} runs finished</span>
      </div>}
      {status?.status === 'STOPPED' && <p role="status">The study was stopped.</p>}
      {skipped && <p className="muted" role="status">{yours.name} was left out, because it has only one setting.
        Give it at least two to include it.</p>}
    </section>

    {(error || status?.status === 'FAILED') &&
      <div className="comparison-notice is-warning" role="alert">
        {error || `The study failed: ${status.error}`}
      </div>}

    <div ref={resultRef} className="result-stack">
      {status?.status === 'COMPLETE' && <Results result={status.result} experiment={job.experiment}/>}
    </div>
  </>;
}
