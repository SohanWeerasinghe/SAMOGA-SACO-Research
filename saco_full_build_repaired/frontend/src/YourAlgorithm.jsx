import {useState} from 'react';
import {validateWorkload} from './WorkloadManager.jsx';
import {tryScript} from './your-algorithm/sandbox.js';
import {readAlgorithm, saveAlgorithm} from './your-algorithm/storage.js';
import hillClimbing from './your-algorithm/examples/hill-climbing.js?raw';
import longestFirst from './your-algorithm/examples/longest-first.js?raw';
import randomSearch from './your-algorithm/examples/random-search.js?raw';

const EXAMPLES = {
  'Longest task first (simple rule)': longestFirst,
  'Hill climbing (with settings)': hillClimbing,
  'Random search (as a class)': randomSearch
};
const MAX_FILE_BYTES = 200000;

export default function YourAlgorithm({request, onCompare, disabled = false}) {
  const [saved, setSaved] = useState(() => readAlgorithm() || {script: longestFirst, name: ''});
  const [checking, setChecking] = useState(false);
  const [checked, setChecked] = useState(null);
  const [error, setError] = useState('');

  function store(next) {
    setSaved(next);
    if (!saveAlgorithm(next)) setError('Browser storage is full, so the script was not saved.');
  }

  function edit(script) {
    setChecked(null);
    setError('');
    store({script, name: ''});
  }

  async function upload(event) {
    const file = event.target.files?.[0];
    event.target.value = '';
    if (!file) return;
    if (file.size > MAX_FILE_BYTES) {
      setError('The file is too large. Scripts can be up to 200 KB.');
      return;
    }
    edit(await file.text());
  }

  function download() {
    const url = URL.createObjectURL(new Blob([saved.script], {type: 'text/javascript'}));
    const link = document.createElement('a');
    link.href = url;
    link.download = 'my-algorithm.js';
    link.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  }

  async function check() {
    setChecked(null);
    setError('');
    const problems = validateWorkload(request.tasks, request.vms);
    if (problems.length) {
      setError(problems[0]);
      return;
    }
    if (!(request.maxEvaluations > 0)) {
      setError('Set a positive evaluation budget in the Experiment builder first.');
      return;
    }
    setChecking(true);
    try {
      const result = await tryScript(saved.script, request);
      const name = result.name || 'Your algorithm';
      setChecked({...result, name});
      store({script: saved.script, name});
    } catch (e) {
      setError(e.message);
    } finally {
      setChecking(false);
    }
  }

  const locked = checking || disabled;

  return <>
    <div className="page-intro compact">
      <div className="eyebrow">RESEARCH / YOUR ALGORITHM</div>
      <h1>Your algorithm</h1>
      <p>Write or upload a short JavaScript scheduler, then compare it with SHADE, the
        other GAs, Round-Robin and Min-Min on the same data.</p>
    </div>

    <section className="panel">
      <div className="panel-heading">
        <div>
          <h3>Script</h3>
          <p>It runs in a sandbox in this browser, with no access to the network or your files.</p>
        </div>
      </div>

      <div className="history-toolbar script-toolbar">
        <label>Start from an example
          <select value="" disabled={locked} onChange={e => edit(EXAMPLES[e.target.value])}>
            <option value="" disabled>Choose…</option>
            {Object.keys(EXAMPLES).map(label => <option key={label}>{label}</option>)}
          </select>
        </label>
        <label className="btn btn-secondary btn-small">
          Upload script
          <input type="file" accept=".js,.mjs,text/javascript" hidden
            disabled={locked} onChange={upload}/>
        </label>
        <button className="btn btn-secondary btn-small" onClick={download}>Download script</button>
      </div>

      <textarea className="script-editor" aria-label="Algorithm script" spellCheck="false"
        value={saved.script} disabled={locked} onChange={e => edit(e.target.value)}/>

      <div className="actions script-actions">
        <button className="btn btn-primary" disabled={locked} onClick={check}>
          {checking ? 'Checking…' : 'Check script'}
        </button>
        <button className="btn btn-secondary" disabled={locked || !saved.name} onClick={onCompare}>
          Compare it
        </button>
      </div>

      {error && <div className="comparison-notice is-warning" role="alert">{error}</div>}
      {saved.name && <p className="muted">Compare it opens the Fair comparison page and starts the
        comparison there. The result appears on that page.</p>}
      {checked && <div className="comparison-notice is-valid" role="status">
        <b>{checked.name} works.</b> One run on the current workload ({request.tasks.length} tasks,{' '}
        {request.vms.length} VMs) scored {checked.fitness.toFixed(4)}, used{' '}
        {checked.evaluations} of {request.maxEvaluations} evaluations and took{' '}
        {(checked.milliseconds / 1000).toFixed(2)} s. Lower scores are better.
      </div>}
    </section>

    <section className="panel">
      <div className="panel-heading"><div><h3>How to write one</h3>
        <p>Write a function <code>schedule(problem, tools, setting)</code> that returns one VM
          number for every task. VM numbers start at 0.</p></div></div>
      <div className="table-scroll"><table aria-label="Script reference"><tbody>
        <tr><td><code>problem.tasks</code></td><td>List of tasks: id, cpuCores, ramMb, storageMb,
          bandwidthMbps, lengthMI</td></tr>
        <tr><td><code>problem.vms</code></td><td>List of VMs: id, mips, cpuCores, ramMb, storageMb,
          bandwidthMbps</td></tr>
        <tr><td><code>tools.allowedVms[t]</code></td><td>The VM numbers that task t fits on</td></tr>
        <tr><td><code>tools.evaluate(schedule)</code></td><td>Score of a schedule, lower is better.
          Each call uses one evaluation of the budget. When it runs out, the best schedule so far is used.</td></tr>
        <tr><td><code>tools.evaluationsLeft()</code></td><td>Evaluations still available</td></tr>
        <tr><td><code>tools.random()</code>, <code>tools.randomInt(n)</code></td><td>Random numbers
          that repeat for the same seed</td></tr>
        <tr><td><code>const settings = [...]</code></td><td>Optional. Up to 6 settings to tune, each
          an object with a label. The current one is passed as setting.</td></tr>
        <tr><td><code>class Scheduler</code></td><td>Optional. Use a class instead: the setting goes to
          the constructor, and it needs a method schedule(problem, tools).</td></tr>
      </tbody></table></div>
    </section>
  </>;
}
