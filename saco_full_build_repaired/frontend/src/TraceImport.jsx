import {useEffect, useRef, useState} from 'react';
import {addDataset} from './WorkloadManager.jsx';
import {EXPERIMENT_VMS, RESOURCES, TRACES} from './trace-import/traces.js';

const show = value => value.toLocaleString(undefined, {maximumFractionDigits: value < 10 ? 2 : 0});
const plural = (count, word) => `${count.toLocaleString()} ${word}${count === 1 ? '' : 's'}`;

const Origin = ({of}) =>
  <span className={`trace-origin ${of === 'generated' ? 'is-generated' : ''}`}>{of}</span>;

function spread(tasks, field) {
  const values = tasks.map(t => t[field]).sort((a, b) => a - b);
  return [values[0], values[values.length >> 1], values[values.length - 1]];
}

function describe({kind, files, settings, result}) {
  const {resources} = TRACES[kind];
  const from = origin => RESOURCES.filter(([key]) => resources[key][0] === origin).map(r => r[1]).join(', ');
  return [
    `Files: ${files.map(f => f.name).join(', ')}`,
    `${plural(result.tasks.length, 'task')} sampled from ${result.usable.toLocaleString()} usable tasks, sample seed ${settings.sampleSeed}`,
    settings.maxHours ? `Tasks longer than ${plural(settings.maxHours, 'hour')} left out` : '',
    `From the trace: ${from('from trace')}`,
    from('generated') ? `Generated with seed ${settings.resourceSeed}: ${from('generated')}` : ''
  ].filter(Boolean).join('. ') + '.';
}

function Result({imported, onCompare, disabled}) {
  const [notice, setNotice] = useState('');
  const {kind, result, vms} = imported;
  const trace = TRACES[kind];

  function save() {
    const name = `${trace.name}, ${plural(result.tasks.length, 'task')}`;
    const saved = addDataset({
      name, description: describe(imported), source: trace.page, tasks: result.tasks, vms
    });
    setNotice(saved ? `Saved in the Workload manager as "${name}".`
      : 'The browser has no space left for this dataset. Delete a saved dataset first.');
  }

  function download() {
    const fields = ['id', 'cpuCores', 'ramMb', 'storageMb', 'bandwidthMbps', 'lengthMI', 'arrivalSeconds'];
    const text = [fields, ...result.tasks.map(t => fields.map(f => t[f]))].map(r => r.join(',')).join('\n');
    const url = URL.createObjectURL(new Blob([text + '\n'], {type: 'text/csv'}));
    const link = document.createElement('a');
    link.href = url;
    link.download = `${kind}-tasks.csv`;
    link.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  }

  const leftOut = [
    [result.other, 'not finished, incomplete, or another kind of row'],
    [result.tooLong, 'longer than your limit'],
    [result.tooLarge, 'too large for every VM']
  ].filter(([count]) => count > 0);

  return <section className="panel" aria-label="Imported workload">
    <div className="panel-heading"><div>
      <h3>Imported workload</h3>
      <p>{trace.name} · {plural(result.tasks.length, 'task')} · {plural(vms.length, 'VM')}</p>
    </div></div>

    <div className="comparison-notice is-valid" role="status">
      <b>The import worked.</b> These tasks and VMs are now the current workload on every page.
      {result.tasks.length < imported.settings.count &&
        ` The trace had only ${plural(result.tasks.length, 'usable task')}, fewer than you asked for.`}
    </div>

    <div className="table-scroll"><table aria-label="Resources of the imported tasks">
      <thead><tr><th>Resource</th><th>Source</th><th>Smallest</th><th>Middle</th><th>Largest</th></tr></thead>
      <tbody>
        {RESOURCES.map(([key, label, field, unit]) => {
          const [origin, note] = trace.resources[key];
          return <tr key={key}>
            <td><strong>{label}</strong></td>
            <td><Origin of={origin}/>
              <div className="muted">{note}.</div></td>
            {spread(result.tasks, field).map((value, i) => <td key={i}>{show(value)} {unit}</td>)}
          </tr>;
        })}
        <tr>
          <td><strong>Length</strong></td>
          <td><Origin of="from trace"/>
            <div className="muted">Requested cores × run time in the trace, at 1,000 MIPS per core.</div></td>
          {spread(result.tasks, 'lengthMI').map((value, i) => <td key={i}>{show(value)} MI</td>)}
        </tr>
      </tbody>
    </table></div>

    <ul className="fair-notes">
      <li>{plural(result.rows, 'row')} read, {plural(result.usable, 'usable task')},
        {' '}{result.tasks.length.toLocaleString()} picked at random with sample seed {imported.settings.sampleSeed}.</li>
      {leftOut.map(([count, reason]) => <li key={reason}>{plural(count, 'row')} left out: {reason}.</li>)}
      <li>All tasks are ready at the start, as in the Alibaba experiments. Arrival times are not used.</li>
    </ul>

    <div className="actions">
      <button className="btn btn-primary" disabled={disabled} onClick={onCompare}>Compare the algorithms on it</button>
      <button className="btn btn-secondary" onClick={save}>Save as dataset</button>
      <button className="btn btn-secondary" onClick={download}>Download tasks (CSV)</button>
    </div>
    {notice && <p className="muted" role="status">{notice}</p>}
  </section>;
}

export default function TraceImport({request, onApply, onCompare, disabled}) {
  const [files, setFiles] = useState([]);
  const [kind, setKind] = useState(null);
  const [count, setCount] = useState('1000');
  const [sampleSeed, setSampleSeed] = useState('2026');
  const [resourceSeed, setResourceSeed] = useState('2026');
  const [maxHours, setMaxHours] = useState('');
  const [fleet, setFleet] = useState('experiment');
  const [sameSettings, setSameSettings] = useState(true);
  const [progress, setProgress] = useState(null);
  const [error, setError] = useState('');
  const [imported, setImported] = useState(null);
  const worker = useRef(null);
  const resultRef = useRef(null);

  const stopWorker = () => {
    worker.current?.terminate();
    worker.current = null;
  };
  useEffect(() => stopWorker, []);
  useEffect(() => {
    if (imported) resultRef.current?.scrollIntoView({behavior: 'smooth', block: 'start'});
  }, [imported]);

  function ask(message, onAnswer) {
    stopWorker();
    const next = new Worker(new URL('./trace-import/worker.js', import.meta.url), {type: 'module'});
    worker.current = next;
    const fail = text => {
      stopWorker();
      setProgress(null);
      setError(text);
    };
    next.onmessage = ({data}) => {
      if (data.type === 'error') fail(data.message);
      else if (data.type === 'progress') setProgress(data.progress);
      else {
        stopWorker();
        onAnswer(data);
      }
    };
    next.onerror = () => fail('The file could not be read. Try again, or use a newer browser.');
    next.postMessage(message);
  }

  function choose(event) {
    const chosen = [...event.target.files];
    event.target.value = '';
    if (!chosen.length) return;
    setFiles(chosen);
    setKind(null);
    setImported(null);
    setError('');
    ask({type: 'detect', files: chosen}, answer => {
      setKind(answer.kind);
      setMaxHours(String(TRACES[answer.kind].maxHours ?? ''));
    });
  }

  function start() {
    const wholeNumber = (text, min, max) => {
      const value = Number(text);
      return text.trim() !== '' && Number.isInteger(value) && value >= min && value <= max;
    };
    if (!wholeNumber(count, 1, 1000)) return setError('Number of tasks must be a whole number from 1 to 1,000.');
    if (!wholeNumber(sampleSeed, 0, Number.MAX_SAFE_INTEGER) ||
        !wholeNumber(resourceSeed, 0, Number.MAX_SAFE_INTEGER)) {
      return setError('Seeds must be whole numbers, 0 or larger.');
    }
    if (maxHours.trim() && !(Number(maxHours) > 0)) return setError('The longest task must be more than 0 hours.');

    const vms = structuredClone(fleet === 'experiment' ? EXPERIMENT_VMS : request.vms);
    const settings = {
      count: Number(count), sampleSeed: Number(sampleSeed), resourceSeed: Number(resourceSeed),
      maxHours: Number(maxHours) || null
    };
    setError('');
    setImported(null);
    setProgress(0);
    ask({type: 'read', kind, files, options: {...settings, vms}}, ({result}) => {
      setProgress(null);
      onApply({
        ...request, tasks: result.tasks, vms,
        ...(sameSettings ? {populationSize: 20, maxEvaluations: 10000, balanceByVmSize: true} : {})
      });
      setImported({kind, files, settings, result, vms});
    });
  }

  function stop() {
    stopWorker();
    setProgress(null);
  }

  const running = progress !== null;
  const locked = running || disabled;
  const number = (label, value, set, props) => <label>{label}
    <input type="number" value={value} disabled={locked} onChange={e => set(e.target.value)} {...props}/></label>;

  return <>
    <div className="page-intro compact">
      <div className="eyebrow">RESEARCH / REAL TRACES</div>
      <h1>Trace import</h1>
      <p>Turn a public trace from a real data centre into a workload with CPU, RAM, storage and
        bandwidth. The file is read in this browser and is not uploaded anywhere.</p>
    </div>

    <section className="panel">
      <div className="panel-heading"><div><h3>Supported traces</h3>
        <p>Download one from its official page. You do not need to unpack it. For Google you can choose several files together.</p></div></div>
      <div className="table-scroll"><table aria-label="Supported traces">
        <thead><tr><th>Trace</th><th>File to choose</th><th>One task is</th>
          {RESOURCES.map(([key, label]) => <th key={key}>{label}</th>)}</tr></thead>
        <tbody>{Object.entries(TRACES).map(([key, trace]) => <tr key={key}>
          <td><a href={trace.page} target="_blank" rel="noreferrer">{trace.name}</a></td>
          <td>{trace.file}</td>
          <td>{trace.task}</td>
          {RESOURCES.map(([resource]) => <td key={resource}>
            <Origin of={trace.resources[resource][0]}/>
          </td>)}
        </tr>)}</tbody>
      </table></div>
      <p className="muted">From trace means the amount requested in the trace. Generated means the trace
        does not record it, so it is drawn from the same model as in the Alibaba experiments. Say so when
        you report results.</p>
    </section>

    <section className="panel">
      <div className="panel-heading"><div><h3>Import a trace</h3>
        <p>{!files.length ? 'No file chosen yet.' : <>
          {files.length === 1 ? files[0].name : `${files.length} files`}
          {kind && <> · recognised as <b>{TRACES[kind].name}</b></>}</>}</p></div>
        <label className="btn btn-secondary btn-small">
          Choose trace file
          <input type="file" multiple hidden disabled={locked} onChange={choose}/>
        </label>
      </div>

      <div className="multiseed-input-grid">
        {number('Number of tasks (1–1,000)', count, setCount, {min: 1, max: 1000, step: 1})}
        {number('Sample seed', sampleSeed, setSampleSeed, {min: 0, step: 1})}
        {number('Seed for generated values', resourceSeed, setResourceSeed, {min: 0, step: 1})}
        {number('Longest task in hours (empty for no limit)', maxHours, setMaxHours, {min: 0, step: 'any'})}
        <label>VMs
          <select value={fleet} disabled={locked} onChange={e => setFleet(e.target.value)}>
            <option value="experiment">10 VMs, as in the experiments</option>
            <option value="current">{plural(request.vms.length, 'VM')} in use now</option>
          </select>
        </label>
      </div>

      <label className="fair-option">
        <input type="checkbox" checked={sameSettings} disabled={locked}
          onChange={e => setSameSettings(e.target.checked)}/>
        Also use the run settings of the Alibaba experiments: population 20, 10,000 evaluations,
        load balanced by VM size.
      </label>

      <div className="actions">
        <button className="btn btn-primary" disabled={locked || !kind} onClick={start}>
          {running ? 'Reading the trace…' : 'Import trace'}
        </button>
        {running && <button className="btn btn-secondary" onClick={stop}>Stop</button>}
      </div>
      {running && <div className="fair-progress" role="status">
        <progress value={progress} max="1"/>
        <span>{Math.round(progress * 100)}% of the file read</span>
      </div>}
    </section>

    {error && <div className="comparison-notice is-warning" role="alert">{error}</div>}

    <div ref={resultRef}>
      {imported && <Result imported={imported} onCompare={onCompare} disabled={disabled}/>}
    </div>
  </>;
}
