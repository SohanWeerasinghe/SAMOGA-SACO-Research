import {algorithmName} from './algorithms.js';
import {fmt} from './ui.jsx';

/** The settings that must be equal before two runs can be compared. */
function conditions({request: r = {}}) {
  return JSON.stringify([r.tasks, r.vms, r.seed, r.populationSize, r.maxGenerations, r.maxEvaluations,
    r.weights, r.capacityAware, !!r.balanceByVmSize, r.earlyStop !== false, r.noiseLevel, r.measureRsi]);
}

export default function OneRunEach({runs: chosen, running, progress, disabled, onRun, onChoose, onExport}) {
  const runs = [...chosen].sort((a, b) =>
    a.result?.metrics?.compositeFitness - b.result?.metrics?.compositeFitness);
  const same = runs.every(r => conditions(r) === conditions(runs[0]));

  return <section className="panel">
    <div className="panel-heading">
      <div><h3>One run each</h3>
        <p>Runs the three genetic algorithms once, with the settings from Run an experiment.</p></div>
      <button className="btn btn-secondary btn-small" onClick={onChoose}>Choose saved runs</button>
    </div>

    <div className="actions">
      <button className="btn btn-primary" disabled={disabled} onClick={onRun}>
        {running ? 'Running…' : 'Run all three'}</button>
      {progress && <span className="muted" role="status">{progress}</span>}
    </div>

    {runs.length > 1 && <>
      <div className={`comparison-notice ${same ? 'is-valid' : 'is-warning'}`}>
        {same ? 'All runs used the same workload, seed and settings.'
          : 'These runs used different workloads, seeds or settings, so do not read the differences as one algorithm being better.'}
      </div>
      <div className="table-scroll"><table aria-label="One run each">
        <thead><tr><th>Algorithm</th><th>Seed</th><th>Evaluations</th><th>Makespan (s)</th>
          <th>Fitness</th><th>Fairness</th><th>Time needed (ms)</th></tr></thead>
        <tbody>{runs.map(h => <tr key={h.jobId}>
          <td>{algorithmName(h.request?.algorithmMode)}</td>
          <td>{h.request?.seed ?? '—'}</td>
          <td>{h.request?.maxEvaluations ?? '—'}</td>
          <td>{fmt(h.result?.metrics?.makespan, 4)}</td>
          <td>{fmt(h.result?.metrics?.compositeFitness, 6)}</td>
          <td>{fmt(h.result?.metrics?.jfi, 4)}</td>
          <td>{fmt(h.result?.runtimeMs, 0)}</td>
        </tr>)}</tbody>
      </table></div>
      <p className="muted">Lower fitness is better, and the best run is at the top. One run each can be luck, so use the Fair comparison
        before you draw a conclusion.</p>
      <button className="btn btn-secondary btn-small" onClick={onExport}>Export these runs (JSON)</button>
    </>}
  </section>;
}
