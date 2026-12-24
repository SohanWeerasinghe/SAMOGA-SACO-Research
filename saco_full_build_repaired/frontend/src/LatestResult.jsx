import {algorithmName} from './algorithms.js';
import SacoVisualizationStudio from './SacoVisualizationStudio';
import SaveExperiment from './SaveExperiment.jsx';
import {fmt, Icon, Metric, PageIntro} from './ui.jsx';
import VmTimeline from './VmTimeline.jsx';

const RESOURCES = [
  ['CPU', 'reservedCpuUtilization'], ['RAM', 'reservedRamUtilization'],
  ['Storage', 'reservedStorageUtilization'], ['Bandwidth', 'reservedBandwidthUtilization']
];

const seconds = value => Number.isFinite(value) ? `${fmt(value)} s` : '—';

function summary(submitted, exec) {
  const who = algorithmName(submitted?.algorithmMode);
  const size = `${submitted?.tasks?.length} tasks on ${submitted?.vms?.length} VMs`;
  if (!exec) return `${who} placed ${size}.`;
  if (exec.capacityViolations || exec.rejectedTasks)
    return `${who} placed ${size}, but ${exec.rejectedTasks} tasks could not run and ${
      exec.capacityViolations} capacity limits were broken.`;
  return `${who} placed ${size} without breaking any capacity limit.`;
}

function Resources({exec}) {
  const data = RESOURCES.filter(([, key]) => Number.isFinite(exec?.[key]))
    .map(([name, key]) => ({name, value: exec[key] * 100}));

  return <section className="panel">
    <div className="panel-heading"><div>
      <h3>How much of the VMs was used</h3>
      <p>Average share of all VMs that was reserved during the run</p>
    </div></div>
    {!data.length ? <p className="muted">Not available for this run.</p> :
      <table aria-label="Used share"><tbody>{data.map(({name, value}) => <tr key={name}>
        <td><b>{name}</b></td>
        <td className="share-cell"><div className="share-track"><div style={{width: `${value}%`}}/></div></td>
        <td className="is-number">{fmt(value, 1)}%</td>
      </tr>)}</tbody></table>}
  </section>;
}

function Balance({result, noise, weights}) {
  const {metrics = {}} = result;
  const rows = [
    ...(Number.isFinite(metrics.cpuCv)
      ? [['CPU balance', metrics.cpuCv, '0 means the requested CPU cores are spread evenly']] : []),
    ['RAM balance', metrics.ramCv, '0 means the RAM load is spread evenly'],
    ['Storage balance', metrics.storageCv, '0 means the storage load is spread evenly'],
    ['Bandwidth balance', metrics.bwCv, '0 means the bandwidth load is spread evenly'],
    ['Stability (RSI)', result.rsi,
      `1 means the fitness hardly changes when run times vary${noise ? ` by about ${fmt(noise * 100)}%` : ''}`]
  ];

  return <section className="panel">
    <div className="panel-heading"><div>
      <h3>How well the load is spread</h3>
      <p>{weights?.cpuBalance > 0 ? 'All four balance values are part of the fitness.'
        : 'RAM, storage and bandwidth balance are part of the fitness. CPU balance is only measured.'}</p>
    </div></div>
    <table aria-label="Balance"><tbody>{rows.map(([name, value, hint]) => <tr key={name}>
      <td><b>{name}</b><div className="muted">{hint}</div></td>
      <td className="is-number">{fmt(value, 4)}</td>
    </tr>)}</tbody></table>
  </section>;
}

function TaskTable({rows}) {
  return <section className="panel">
    <div className="panel-heading"><div>
      <h3>Every task <span className="count">{rows.length}</span></h3>
      <p>Where it ran, and how long it waited after it arrived</p>
    </div></div>
    <div className="table-scroll is-long"><table aria-label="Every task">
      <thead><tr><th>Task</th><th>VM</th><th>Status</th><th>Start</th><th>Finish</th><th>Wait</th></tr></thead>
      <tbody>{rows.map(t => <tr key={t.taskId}>
        <td>{t.taskId}</td><td>{t.vmId ?? '—'}</td>
        <td>{t.status === 'COMPLETE' ? 'Finished' : t.status || 'Placed'}</td>
        <td>{seconds(t.startSeconds)}</td><td>{seconds(t.finishSeconds)}</td><td>{seconds(t.waitingSeconds)}</td>
      </tr>)}</tbody>
    </table></div>
  </section>;
}

export default function LatestResult({result, submitted, running, experiments, onExport, onSetUp}) {
  if (!result) return <>
    <PageIntro title="Latest result">
      {running ? 'The algorithm is looking for a good schedule.' : 'The result of a run appears here.'}
    </PageIntro>
    <section className="panel empty-state">
      {running ? <div role="status">
        <h3>{running}</h3>
        <p>You can open other pages in the meantime.</p>
        <progress/>
      </div> : <>
        <h3>No run yet</h3>
        <p>Choose an algorithm and start a run. The example workload is ready to use.</p>
        <button className="btn btn-primary" onClick={onSetUp}>Set up a run</button>
      </>}
    </section>
  </>;

  const exec = result.executionResult;
  const timed = (exec?.tasks || []).filter(t =>
    t.vmId != null && Number.isFinite(t.startSeconds) && Number.isFinite(t.finishSeconds));
  const metrics = result.metrics || {};

  return <>
    <div className="page-heading">
      <PageIntro title="Latest result">{summary(submitted, exec)}</PageIntro>
      <div className="result-buttons">
        <SaveExperiment experiment={submitted && {type: 'single', request: submitted}} result={result}/>
        <button className="btn btn-secondary btn-small" onClick={onExport}>
          <Icon name="download" size={16}/> Export all data (JSON)</button>
      </div>
    </div>

    <div className="metrics-grid">
      <Metric label="Fitness" value={fmt(metrics.compositeFitness, 4)} sub="The score of the schedule. Lower is better."/>
      <Metric label="Makespan" value={seconds(metrics.makespan)}
        sub="All work of the busiest VM, one task after another, without waiting."/>
      <Metric label="Last task finishes" value={timed.length ? seconds(Math.max(...timed.map(t => t.finishSeconds))) : '—'}
        sub="With arrivals and waiting, and with tasks that run side by side."/>
      <Metric label="Fairness" value={fmt(metrics.jfi, 4)} sub="1 means every VM gets the same number of tasks."/>
    </div>

    <section className="panel">
      <div className="panel-heading"><div>
        <h3>What each VM does over time</h3>
        <p>Each bar is one task. Point at a bar to see its times.</p>
      </div></div>
      {timed.length ? <VmTimeline tasks={timed} vms={submitted?.vms || []}/> :
        <p className="muted">This run has no start and finish times.</p>}
    </section>

    <div className="two-col">
      <Resources exec={exec}/>
      <Balance result={result} noise={submitted?.noiseLevel} weights={submitted?.weights}/>
    </div>

    <TaskTable rows={exec?.tasks?.length ? exec.tasks : result.schedule}/>

    <section className="panel">
      <h3>Good to know</h3>
      <ul className="fair-notes">
        <li>This is one run with seed {submitted?.seed ?? '—'}. Use Compare algorithms before you say that
          one algorithm is better than another.</li>
        <li>This is a simulation. A task takes its length (MI) divided by the speed of its VM (MIPS), also when
          tasks run side by side. The used share is what tasks reserve, not a measurement on real machines.</li>
        <li>The algorithm needed {fmt(result.runtimeMs, 0)} ms. The run is saved in this browser
          as {result.jobId}.</li>
      </ul>
      <details><summary>Show the raw answer of the backend</summary>
        <pre className="response-json">{JSON.stringify(result, null, 2)}</pre></details>
    </section>

    <details className="studio-viz-details"><summary>More charts to look at or download</summary>
      <SacoVisualizationStudio result={result} experiments={experiments}/></details>
  </>;
}
