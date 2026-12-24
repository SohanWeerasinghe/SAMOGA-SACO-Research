import {useState} from 'react';
import {ALGORITHMS, algorithmName} from './algorithms.js';
import {FORMULAS, formulaOf} from './formulas.js';
import {fmt, Icon, PageIntro} from './ui.jsx';

const WEIGHTS = [
  ['cpu', 'Makespan'], ['cpuBalance', 'CPU balance'], ['ram', 'RAM balance'], ['storage', 'Storage balance'],
  ['bandwidth', 'Bandwidth balance'], ['fairness', 'Task fairness']
];
const TASK_FIELDS = [
  ['cpuCores', 'CPU cores'], ['ramMb', 'RAM (MB)'], ['storageMb', 'Storage (MB)'],
  ['bandwidthMbps', 'Bandwidth (Mbps)'], ['lengthMI', 'Length (MI)'], ['arrivalSeconds', 'Arrives after (s)']
];
const VM_FIELDS = [
  ['mips', 'Speed (MIPS)'], ['cpuCores', 'CPU cores'], ['ramMb', 'RAM (MB)'],
  ['storageMb', 'Storage (MB)'], ['bandwidthMbps', 'Bandwidth (Mbps)']
];

const toNumber = text => text === '' ? null : Number(text);

export const weightsAddUp = request =>
  Math.abs(WEIGHTS.reduce((sum, [key]) => sum + Number(request.weights?.[key] || 0), 0) - 1) < 1e-8;

function Field({label, value, onChange, ...props}) {
  return <label className="field"><span>{label}</span>
    <input type="number" min="0" step="1" value={value ?? ''} {...props}
      onChange={e => onChange(toNumber(e.target.value))}/></label>;
}

function EditTable({title, hint, kind, items, fields, disabled, onChange, onAdd, onRemove}) {
  return <section className="panel">
    <div className="panel-heading">
      <div><h3>{title} <span className="count">{items.length}</span></h3><p>{hint}</p></div>
      <button className="btn btn-secondary btn-small" disabled={disabled} onClick={onAdd}>
        <Icon name="plus" size={15}/> Add {kind}</button>
    </div>
    <div className="table-scroll is-long"><table className="edit-table">
      <thead><tr><th>Name</th>{fields.map(([key, label]) => <th key={key}>{label}</th>)}<th></th></tr></thead>
      <tbody>{items.map((item, i) => <tr key={i}>
        <td><input className="table-id" aria-label={`${kind} ${i} ID`} value={item.id} disabled={disabled}
          onChange={e => onChange(i, 'id', e.target.value)}/></td>
        {fields.map(([key]) => <td key={key}>
          <input type="number" min="0" step="any" aria-label={`${kind} ${i} ${key}`} value={item[key] ?? ''}
            disabled={disabled} onChange={e => onChange(i, key, toNumber(e.target.value))}/></td>)}
        <td><button className="icon-button" title="Remove" aria-label={`Remove ${kind} ${item.id}`}
          disabled={disabled || items.length === 1} onClick={() => onRemove(i)}>
          <Icon name="trash" size={16}/></button></td>
      </tr>)}</tbody>
    </table></div>
  </section>;
}

export default function RunExperiment({request, onUpdate, raw, onRaw, onApplyRaw, onRun, busy}) {
  const [advanced, setAdvanced] = useState(false);
  const valid = weightsAddUp(request);
  const formula = formulaOf(request.weights);
  const total = WEIGHTS.reduce((sum, [key]) => sum + Number(request.weights?.[key] || 0), 0);
  const set = (key, value) => onUpdate(r => { r[key] = value; });

  function change(list, index, key, value) {
    onUpdate(r => {
      r[list][index][key] = value;
      if (list === 'tasks' && key === 'cpuCores') r.tasks[index].cpuRequest = value;
    });
  }

  function add(list, prefix) {
    onUpdate(r => {
      const used = new Set(r[list].map(item => item.id));
      let n = r[list].length;
      while (used.has(prefix + n)) n++;
      r[list].push({...r[list][0], id: prefix + n});
    });
  }

  const table = (list, prefix) => ({
    items: request[list], disabled: busy,
    onChange: (i, key, value) => change(list, i, key, value),
    onAdd: () => add(list, prefix),
    onRemove: i => onUpdate(r => { r[list].splice(i, 1); })
  });

  return <>
    <PageIntro title="Run an experiment">
      Choose an algorithm and start. The other settings already have sensible values, and the pages that
      compare algorithms use them too.
    </PageIntro>

    <div className="builder-layout">
      <div className="builder-main">
        <section className="panel">
          <div className="panel-heading"><div><h3>Algorithm</h3>
            <p>All three are genetic algorithms. They differ in how they set the crossover and mutation rates.</p></div></div>
          <div className="algorithm-options">{ALGORITHMS.map(a => <button key={a.id} disabled={busy}
            aria-pressed={request.algorithmMode === a.id}
            className={`algorithm-option ${request.algorithmMode === a.id ? 'selected' : ''}`}
            onClick={() => set('algorithmMode', a.id)}>
            <b>{a.name}</b><small>{a.hint}</small></button>)}</div>
          <div className="field-grid">
            <Field label="Schedules per generation" value={request.populationSize} min={1} disabled={busy}
              onChange={v => set('populationSize', v)}/>
            <Field label="Most generations" value={request.maxGenerations} min={1} disabled={busy}
              onChange={v => set('maxGenerations', v)}/>
            <Field label="Evaluations per run" value={request.maxEvaluations} disabled={busy}
              onChange={v => set('maxEvaluations', v)}/>
            <Field label="Random seed" value={request.seed} disabled={busy} onChange={v => set('seed', v)}/>
          </div>
          {request.algorithmMode === 'FIXED' && <div className="field-grid two">
            <Field label="Crossover rate" value={request.fixedCr} max={1} step={0.01} disabled={busy}
              onChange={v => set('fixedCr', v)}/>
            <Field label="Mutation rate" value={request.fixedMr} max={1} step={0.01} disabled={busy}
              onChange={v => set('fixedMr', v)}/>
          </div>}
        </section>

        <section className="panel">
          <div className="panel-heading"><div><h3>What makes a schedule good</h3>
            <p>Choose a formula, or set the weights yourself. Together they must be 1.</p></div></div>
          <div className="algorithm-options" role="group" aria-label="Formula">{FORMULAS.map(f =>
            <button key={f.id} disabled={busy} aria-pressed={formula === f}
              className={`algorithm-option ${formula === f ? 'selected' : ''}`}
              onClick={() => set('weights', {...f.weights})}>
              <b>{f.name}</b><small>{f.hint}</small></button>)}</div>
          <div className="weight-list">{WEIGHTS.map(([key, label]) => <div className="weight-row" key={key}>
            <label htmlFor={`weight-${key}`}>{label}</label>
            <div className="weight-track"><div style={{
              width: `${Math.max(0, Math.min(100, (request.weights?.[key] || 0) * 100))}%`}}/></div>
            <input id={`weight-${key}`} type="number" min="0" max="1" step="0.05" disabled={busy}
              value={request.weights?.[key] ?? ''}
              onChange={e => onUpdate(r => { r.weights[key] = Number(e.target.value); })}/>
          </div>)}</div>
          <div className={`weight-total ${valid ? 'valid' : 'invalid'}`} role="status">
            {valid ? 'The weights add up to 1.' : `The weights add up to ${fmt(total, 3)}. They must be 1.`}
          </div>
        </section>

        <EditTable title="Tasks" kind="task" fields={TASK_FIELDS} {...table('tasks', 't')}
          hint="The work to do, and what each task needs while it runs"/>
        <EditTable title="Virtual machines" kind="VM" fields={VM_FIELDS} {...table('vms', 'vm')}
          hint="The machines that do the work, and what each one offers"/>

        <section className="panel">
          <button className="advanced-toggle" aria-expanded={advanced} onClick={() => setAdvanced(!advanced)}>
            <span><Icon name="settings" size={18}/> Edit everything as text (JSON)</span>
            <span>{advanced ? 'Hide' : 'Show'}</span></button>
          {advanced && <div className="advanced-body">
            <p>Your changes count only after you click Apply.</p>
            <textarea aria-label="Experiment JSON" spellCheck={false} value={raw} disabled={busy}
              onChange={e => onRaw(e.target.value)}/>
            <button className="btn btn-secondary" disabled={busy}
              onClick={() => onApplyRaw() && setAdvanced(false)}>Apply</button>
          </div>}
        </section>
      </div>

      <aside className="builder-side"><div className="run-panel">
        <h3>Ready to run</h3>
        {[['Algorithm', algorithmName(request.algorithmMode)], ['Tasks', request.tasks.length],
          ['VMs', request.vms.length], ['Seed', request.seed ?? '—'],
          ['Evaluations', fmt(request.maxEvaluations, 0)],
          ['Formula', formula?.name ?? 'Your own weights'],
          ['Capacity limits', request.capacityAware ? 'Respected' : 'Ignored'],
          ['Balance', request.balanceByVmSize ? 'By VM size' : 'Same load per VM']].map(([name, value]) =>
          <div className="run-detail" key={name}><span>{name}</span><strong>{value}</strong></div>)}
        <button className="btn btn-primary run-button" disabled={busy || !valid} onClick={onRun}>
          <Icon name="play" size={17}/>{busy ? 'Running…' : 'Run'}</button>
      </div></aside>
    </div>
  </>;
}
