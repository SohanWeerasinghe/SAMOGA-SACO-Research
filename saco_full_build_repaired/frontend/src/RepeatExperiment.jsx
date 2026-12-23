import {useEffect, useRef, useState} from 'react';
import {api} from './backgroundJob.js';
import {
  TYPES, compareResults, readExperimentFile, repeatExperiment, workloadOf
} from './experimentFile.js';

const fmt = value => Number.isFinite(value) ? value.toFixed(4) : '—';

function detailsOf(file) {
  const {type, request} = file;
  const workload = workloadOf(file);
  const seeds = {
    single: () => `${request.seed}`,
    multiseed: () => `${request.seeds.length} seeds, from ${request.seeds[0]}`,
    comparison: () => `${request.tuningSeeds} for tuning from ${request.tuningSeedStart}, ` +
      `${request.testSeeds} for testing from ${request.testSeedStart}`,
    sensitivity: () => `${request.seeds} per setting, from ${request.seedStart}`
  }[type]();
  return [
    ['Kind', TYPES[type]],
    ['Saved', new Date(file.savedAt).toLocaleString()],
    ['Workload', `${workload.tasks.length} tasks, ${workload.vms.length} VMs`],
    ['Seeds', seeds],
    ['Each run', `population ${workload.populationSize}, ` + (workload.maxEvaluations
      ? `${workload.maxEvaluations} evaluations` : `${workload.maxGenerations} generations`)],
    ...(request.cost ? [['Cost', `${Math.round(request.cost.weight * 100)}% of the fitness, with a price for every VM`]] : []),
    ...(file.algorithm ? [['Own algorithm', `${file.algorithm.name} (its script is in the file)`]] : []),
    ['Saved numbers', `${file.results.numbers.length}`]
  ];
}

/** Known reasons for different numbers, from what the file says about its computer. */
function reasons(saved, now) {
  const out = [];
  if (saved?.algorithms !== now.algorithms) {
    out.push('The file was made with another version of the algorithms.');
  }
  if (saved?.computer !== now.computer || saved?.java !== now.java) {
    out.push(`The file was made on another kind of computer (${saved?.computer}, Java ${saved?.java}). `
      + `This one is ${now.computer}, Java ${now.java}. The last digit of a calculation can differ `
      + 'between them, and then a few runs take another path.');
  }
  if (!out.length) {
    out.push('The version and the computer are the same as in the file, so the file was probably changed after it was saved.');
  }
  return out;
}

function Outcome({file, repeated, environment}) {
  const check = compareResults(file.results, repeated);
  const different = check.rows.filter(r => !r.identical);

  return <section className="panel">
    <div className="panel-heading"><div>
      <h3>Saved and repeated</h3>
      <p>{TYPES[file.type]}, {check.total} {check.total === 1 ? 'number' : 'numbers'} checked.</p>
    </div></div>

    <div className={`comparison-notice ${check.allIdentical ? 'is-valid' : 'is-warning'}`} role="status">
      <b>{check.allIdentical ? 'Repeated exactly. Every number is the same as in the file.'
        : `${check.identical} of ${check.total} numbers are the same as in the file.`}</b>
      {!check.allIdentical && ` The largest difference in fitness is ${check.largest.toPrecision(2)}.`}
      {file.results.conclusion && !check.allIdentical && (check.sameConclusion
        ? ' The conclusion is the same.' : ' The conclusion is different.')}
    </div>

    {!check.allIdentical && <ul className="fair-notes">
      {reasons(file.environment, environment).map(text => <li key={text}>{text}</li>)}
    </ul>}

    {file.results.conclusion && <p className="repeat-conclusion"><b>Conclusion now:</b> {repeated.conclusion}
      {!check.sameConclusion && <><br/><b>In the file:</b> {file.results.conclusion}</>}</p>}

    <div className="table-scroll"><table aria-label="Saved and repeated">
      <thead><tr><th>Results of</th><th>Mean fitness in the file</th><th>Mean fitness now</th><th>Same</th></tr></thead>
      <tbody>{check.groups.map(g => <tr key={g.group}>
        <td>{g.group}</td><td>{fmt(g.saved)}</td><td>{fmt(g.now)}</td>
        <td>{g.identical} of {g.total}</td>
      </tr>)}</tbody>
    </table></div>

    {different.length > 0 && <details className="fair-tuning">
      <summary>Numbers that differ ({different.length})</summary>
      <div className="table-scroll"><table aria-label="Numbers that differ">
        <thead><tr><th>Results of</th><th>Run</th><th>In the file</th><th>Now</th></tr></thead>
        <tbody>{different.map(r => <tr key={r.group + r.name}>
          <td>{r.group}</td><td>{r.name}</td><td>{r.saved}</td><td>{r.now ?? 'missing'}</td>
        </tr>)}</tbody>
      </table></div>
    </details>}
  </section>;
}

export default function RepeatExperiment({onApply, disabled = false}) {
  const [file, setFile] = useState(null);
  const [fileName, setFileName] = useState('');
  const [progress, setProgress] = useState(null);
  const [outcome, setOutcome] = useState(null);
  const [notice, setNotice] = useState('');
  const [error, setError] = useState('');
  const current = useRef(null);
  const resultRef = useRef(null);

  const running = progress !== null;
  const locked = running || disabled;

  useEffect(() => () => current.current?.stop(), []);
  useEffect(() => {
    if (outcome) resultRef.current?.scrollIntoView({block: 'start'});
  }, [outcome]);

  async function choose(event) {
    const chosen = event.target.files[0];
    event.target.value = '';
    if (!chosen) return;
    setFile(null);
    setOutcome(null);
    setNotice('');
    setError('');
    try {
      setFile(readExperimentFile(await chosen.text()));
      setFileName(chosen.name);
    } catch (e) {
      setError(e.message);
    }
  }

  async function start() {
    setError('');
    setNotice('');
    setOutcome(null);
    setProgress({completed: 0, total: 1, phase: 'Starting'});
    try {
      const environment = await api('/environment');
      current.current = repeatExperiment(file,
        (completed, total, phase) => setProgress({completed, total, phase}));
      setOutcome({environment, repeated: await current.current.finished});
    } catch (e) {
      setError(e.message);
    } finally {
      current.current = null;
      setProgress(null);
    }
  }

  function useWorkload() {
    onApply({...workloadOf(file), mode: 'async'});
    setNotice('Its tasks, VMs and settings are now the current workload on every page.');
  }

  return <>
    <div className="page-intro compact">
      <div className="eyebrow">RESEARCH / REPRODUCIBLE RUNS</div>
      <h1>Repeat an experiment</h1>
      <p>Open an experiment file, run it again on this computer and check whether every number
        comes out the same.</p>
    </div>

    <section className="panel">
      <div className="panel-heading"><div>
        <h3>Experiment file</h3>
        <p>{file ? fileName : 'No file chosen yet.'}</p>
      </div>
        <label className="btn btn-secondary btn-small">
          Choose experiment file
          <input type="file" accept=".json,application/json" hidden disabled={locked} onChange={choose}/>
        </label>
      </div>

      {file ? <div className="table-scroll"><table aria-label="What is in the file"><tbody>
        {detailsOf(file).map(([label, value]) => <tr key={label}>
          <td><strong>{label}</strong></td><td>{value}</td></tr>)}
      </tbody></table></div>
        : <p className="muted">To make one, click Save experiment file next to the result of a single run,
          a multi-seed experiment, a fair comparison or a sensitivity study. The file holds the tasks, VMs,
          settings, seeds and results, and your own script if you used one. If the tasks come from a public
          trace, check the terms of the trace before you share the file.</p>}

      {file?.algorithm && <p className="muted">The script in the file runs in the same sandbox as on the
        Your algorithm page. It cannot reach your files or the network.</p>}

      <div className="actions">
        <button className="btn btn-primary" disabled={locked || !file} onClick={start}>
          {running ? 'Running it again…' : 'Run it again'}
        </button>
        {running && <button className="btn btn-secondary" onClick={() => current.current?.stop()}>Stop</button>}
        {file && !running && <button className="btn btn-secondary" disabled={disabled} onClick={useWorkload}>
          Use its workload and settings</button>}
      </div>
      {notice && <p className="muted" role="status">{notice}</p>}
      {running && <div className="fair-progress" role="status">
        <progress value={progress.completed} max={progress.total}/>
        <span>{progress.phase}: {progress.completed} of {progress.total} runs finished</span>
      </div>}
    </section>

    {error && <div className="comparison-notice is-warning" role="alert">{error}</div>}

    <div ref={resultRef}>
      {outcome && <Outcome file={file} {...outcome}/>}
    </div>
  </>;
}
