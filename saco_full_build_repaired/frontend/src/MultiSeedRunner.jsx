import {withBatchLock} from './batchLock.js';
import SaveExperiment from './SaveExperiment.jsx';
import {useEffect, useMemo, useState} from 'react';
import {getBatches} from './researchStorage.js';
import {
  createBatch,
  executeBatch,
  getBatchResults,
  summarizeAlgorithms
} from './multiSeedEngine.js';

const fmt = value =>
  Number.isFinite(value) ? value.toFixed(4) : '—';

function downloadCSV(records) {
  const columns = [
    'batchId','jobId','algorithm','seed',
    'fitness','makespan','runtimeMs'
  ];

  const rows = records.map(r => [
    r.batchId,
    r.jobId,
    r.request?.algorithmMode,
    r.request?.seed,
    r.result?.metrics?.compositeFitness,
    r.result?.metrics?.makespan,
    r.result?.runtimeMs
  ]);

  const escape = value =>
    `"${String(value ?? '').replaceAll('"','""')}"`;

  const csv = [columns,...rows]
    .map(row => row.map(escape).join(','))
    .join('\r\n');

  const url = URL.createObjectURL(
    new Blob([csv], {type:'text/csv;charset=utf-8'})
  );

  const link = document.createElement('a');
  link.href = url;
  link.download = 'saco-multiseed-results.csv';
  link.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}


function ComparisonChart({stats, metric, label, unit=''}) {
  const values = stats.map(s => ({
    algorithm: s.algorithm,
    value: s[metric]?.mean
  }));
  const finite = values.filter(x => Number.isFinite(x.value));
  const max = Math.max(0, ...finite.map(x => x.value));

  return (
    <div className="multiseed-stat-chart">
      <h4>{label}</h4>
      {values.map(x => (
        <div className="multiseed-chart-row" key={x.algorithm}>
          <span>{x.algorithm}</span>
          <div className="multiseed-chart-track">
            <div style={{
              width: Number.isFinite(x.value) && max > 0
                ? `${Math.max(0, x.value / max * 100)}%`
                : '0%'
            }}/>
          </div>
          <strong>{fmt(x.value)}{unit}</strong>
        </div>
      ))}
      <small>Mean of completed runs. Bar scale is relative to
      the largest displayed mean; lower values may be preferable
      depending on the metric definition.</small>
    </div>
  );
}

export default function MultiSeedRunner({request, disabled=false}) {
  const [seedStart,setSeedStart] = useState(1);
  const [seedCount,setSeedCount] = useState(3);
  const [batches,setBatches] = useState([]);
  const [active,setActive] = useState(null);
  const [records,setRecords] = useState([]);
  const [running,setRunning] = useState(false);
  const [error,setError] = useState('');

  async function refresh() {
    const saved = await getBatches();
    setBatches(saved.sort((a,b) =>
      b.createdAt.localeCompare(a.createdAt)
    ));
  }

  useEffect(() => {
    refresh().catch(e => setError(e.message));
  }, []);

  async function loadBatch(batch) {
    setActive(batch);
    setRecords(await getBatchResults(batch));
  }

  async function runBatch(batch) {
    setRunning(true);
    setError('');
    setActive(batch);

    try {
      const completed = await withBatchLock(batch.id, () =>
        executeBatch(batch, async progress => {
        setActive(progress);
        setRecords(await getBatchResults(progress));
      })
      );

      await loadBatch(completed);
      await refresh();
    } catch (e) {
      setError(e.message);
      await refresh();
    } finally {
      setRunning(false);
    }
  }

  async function start() {
    if (running || disabled) return;

    try {
      const batch = createBatch(
        request,
        Number(seedStart),
        Number(seedCount)
      );

      await runBatch(batch);
    } catch (e) {
      setError(e.message);
    }
  }

  const stats = useMemo(
    () => summarizeAlgorithms(records),
    [records]
  );

  const completedCount =
    active?.tasks.filter(t => t.status === 'COMPLETE').length ?? 0;

  return (
    <>
      <div className="page-intro compact">
        <div className="eyebrow">RESEARCH / MULTI-SEED</div>
        <h1>Multi-seed experiments</h1>
        <p>Compare three algorithms using matched workloads,
        seeds and evaluation budgets.</p>
      </div>

      <section className="panel">
        <div className="panel-heading">
          <div>
            <h3>Experiment configuration</h3>
            <p>Runs are submitted sequentially to the connected backend.</p>
          </div>
        </div>

        <div className="multiseed-input-grid">
          <label>
            Starting seed
            <input type="number" min="0" step="1"
              value={seedStart}
              disabled={running || disabled}
              onChange={e=>setSeedStart(e.target.value)}/>
          </label>

          <label>
            Number of seeds (1–60)
            <input type="number" min="1" max="60" step="1"
              value={seedCount}
              disabled={running || disabled}
              onChange={e=>setSeedCount(e.target.value)}/>
          </label>
        </div>

        <p className="muted">
          {Number(seedCount)*3} total runs ·
          {request.tasks.length} tasks ·
          {request.vms.length} VMs ·
          {request.maxEvaluations} evaluations per run
        </p>

        <button className="btn btn-primary"
          disabled={running || disabled}
          onClick={start}>
          {running ? 'Experiment running…' : 'Start multi-seed experiment'}
        </button>
      </section>

      {error && <div className="toast-error">{error}</div>}

      <section className="panel">
        <div className="panel-heading">
          <div>
            <h3>Saved batches</h3>
            <p>Open completed experiments or resume interrupted batches.</p>
          </div>
        </div>

        <div className="table-scroll">
          <table>
            <thead>
              <tr>
                <th>Created</th>
                <th>Status</th>
                <th>Progress</th>
                <th>Actions</th>
              </tr>
            </thead>
            <tbody>
              {batches.map(batch => (
                <tr key={batch.id}>
                  <td>{new Date(batch.createdAt).toLocaleString()}</td>
                  <td>{batch.status}</td>
                  <td>
                    {batch.tasks.filter(t=>t.status==='COMPLETE').length}
                    /{batch.tasks.length}
                  </td>
                  <td>
                    <button className="btn btn-secondary btn-small"
                      onClick={()=>loadBatch(batch)}
                      disabled={running}>Open</button>
                    {' '}
                    {batch.status!=='COMPLETE' &&
                      <button className="btn btn-secondary btn-small"
                        disabled={running || disabled}
                        onClick={()=>runBatch(batch)}>
                        Resume
                      </button>}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>

      {active && (
        <section className="panel">
          <div className="panel-heading">
            <div>
              <h3>Batch progress</h3>
              <p>{completedCount}/{active.tasks.length} runs completed</p>
            </div>
            <span className="section-meta">{active.status}</span>
          </div>

          <progress
            value={completedCount}
            max={active.tasks.length}
            style={{width:'100%'}}
          />

          <div className="panel-heading">
            <div>
              <h3>Statistical comparison</h3>
              <p>Sample SD (n−1); values from completed runs only.</p>
            </div>
            <div className="result-buttons">
              {active.status === 'COMPLETE' && <SaveExperiment result={records}
                experiment={{type:'multiseed', request:{
                  workload:active.request,
                  seeds:[...new Set(active.tasks.map(t=>t.seed))]
                }}}/>}
              <button className="btn btn-secondary btn-small"
                disabled={!records.length}
                onClick={()=>downloadCSV(records)}>
                Export CSV
              </button>
            </div>
          </div>

          <div className="table-scroll">
            <table>
              <thead>
                <tr>
                  <th>Algorithm</th>
                  <th>n</th>
                  <th>Mean fitness</th>
                  <th>SD fitness</th>
                  <th>Median fitness</th>
                  <th>Min fitness</th>
                  <th>Max fitness</th>
                  <th>Mean makespan</th>
                  <th>SD makespan</th>
                  <th>Median makespan</th>
                  <th>Min makespan</th>
                  <th>Max makespan</th>
                </tr>
              </thead>
              <tbody>
                {stats.map(s => (
                  <tr key={s.algorithm}>
                    <td>{s.algorithm}</td>
                    <td>{s.fitness?.n ?? 0}</td>
                    <td>{fmt(s.fitness?.mean)}</td>
                    <td>{fmt(s.fitness?.standardDeviation)}</td>
                    <td>{fmt(s.fitness?.median)}</td>
                    <td>{fmt(s.fitness?.minimum)}</td>
                    <td>{fmt(s.fitness?.maximum)}</td>
                    <td>{fmt(s.makespan?.mean)}</td>
                    <td>{fmt(s.makespan?.standardDeviation)}</td>
                    <td>{fmt(s.makespan?.median)}</td>
                    <td>{fmt(s.makespan?.minimum)}</td>
                    <td>{fmt(s.makespan?.maximum)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <div className="multiseed-chart-grid">
            <ComparisonChart stats={stats}
              metric="fitness" label="Mean composite fitness"/>
            <ComparisonChart stats={stats}
              metric="makespan" label="Mean makespan" unit=" s"/>
          </div>
        </section>
      )}
    </>
  );
}
