import { useState } from 'react';

const STORAGE_KEY = 'saco.research.datasets.v1';

const TASK_FIELDS = [
  'cpuCores', 'ramMb', 'storageMb',
  'bandwidthMbps', 'lengthMI', 'arrivalSeconds'
];

const VM_FIELDS = [
  'mips', 'cpuCores', 'ramMb',
  'storageMb', 'bandwidthMbps'
];

function readDatasets() {
  try {
    const value = JSON.parse(localStorage.getItem(STORAGE_KEY) || '[]');
    return Array.isArray(value) ? value : [];
  } catch {
    return [];
  }
}

// Adds a workload to the saved datasets. Returns the new list, or null when
// the browser has no space left.
export function addDataset({name, description, source, tasks, vms}) {
  const next = [{
    id: globalThis.crypto?.randomUUID?.() || `dataset-${Date.now()}`,
    name, description, source,
    savedAt: new Date().toISOString(),
    tasks: structuredClone(tasks),
    vms: structuredClone(vms)
  }, ...readDatasets()];
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(next));
    return next;
  } catch {
    return null;
  }
}

function parseCSV(text) {
  const rows = [];
  let row = [], field = '', quoted = false;

  text = text.replace(/^\uFEFF/, '');

  for (let i = 0; i < text.length; i++) {
    const c = text[i];

    if (quoted) {
      if (c === '"' && text[i + 1] === '"') {
        field += '"';
        i++;
      } else if (c === '"') {
        quoted = false;
      } else {
        field += c;
      }
    } else if (c === '"') {
      if (field !== '') throw new Error('Invalid CSV quoting.');
      quoted = true;
    } else if (c === ',') {
      row.push(field.trim());
      field = '';
    } else if (c === '\n' || c === '\r') {
      if (c === '\r' && text[i + 1] === '\n') i++;
      row.push(field.trim());
      if (row.some(x => x !== '')) rows.push(row);
      row = [];
      field = '';
    } else {
      field += c;
    }
  }

  if (quoted) throw new Error('Unclosed CSV quoted field.');

  row.push(field.trim());
  if (row.some(x => x !== '')) rows.push(row);

  return rows;
}

export function parseWorkloadCSV(text, kind) {
  const rows = parseCSV(text);
  if (rows.length < 2) throw new Error('CSV needs headers and data rows.');

  const headers = rows[0];
  const required = kind === 'tasks' ? TASK_FIELDS : VM_FIELDS;

  if (new Set(headers).size !== headers.length) {
    throw new Error('Duplicate CSV column headers.');
  }

  const missing = ['id', ...required].filter(h => !headers.includes(h));
  if (missing.length) {
    throw new Error('Missing columns: ' + missing.join(', '));
  }

  const numeric = new Set([
    ...TASK_FIELDS, ...VM_FIELDS,
    'cpuRequest', 'priority'
  ]);

  return rows.slice(1).map((cells, index) => {
    if (cells.length !== headers.length) {
      throw new Error(`CSV row ${index + 2}: incorrect column count.`);
    }

    const item = {};

    headers.forEach((header, column) => {
      const value = cells[column];

      if (numeric.has(header)) {
        if (value === '' || !Number.isFinite(Number(value))) {
          throw new Error(
            `CSV row ${index + 2}: invalid ${header}.`
          );
        }
        item[header] = Number(value);
      } else {
        item[header] = value;
      }
    });

    if (kind === 'tasks' && !headers.includes('cpuRequest')) {
      item.cpuRequest = item.cpuCores;
    }

    return item;
  });
}

export function validateWorkload(tasks, vms) {
  const errors = [];

  for (const [kind, items, fields] of [
    ['Task', tasks, TASK_FIELDS],
    ['VM', vms, VM_FIELDS]
  ]) {
    if (!Array.isArray(items) || !items.length) {
      errors.push(`${kind}: at least one record required.`);
      continue;
    }

    const ids = new Set();

    items.forEach((item, index) => {
      const label = `${kind} row ${index + 1}`;
      const id = String(item?.id ?? '').trim();

      if (!id) errors.push(`${label}: missing ID.`);
      else if (ids.has(id)) errors.push(`${label}: duplicate ID ${id}.`);
      ids.add(id);

      fields.forEach(field => {
        const value = item?.[field];

        if (value === null || value === '' ||
            !Number.isFinite(Number(value)) ||
            typeof value !== 'number') {
          errors.push(`${label}: invalid ${field}.`);
        } else if (
          (field === 'arrivalSeconds' && value < 0) ||
          (field !== 'arrivalSeconds' && value <= 0)
        ) {
          errors.push(`${label}: ${field} must be ${
            field === 'arrivalSeconds' ? 'nonnegative' : 'positive'
          }.`);
        }
      });
    });
  }

  if (Array.isArray(tasks) && Array.isArray(vms)) {
    tasks.forEach(task => {
      if (!task?.id) return;

      const fits = vms.some(vm =>
        Number(vm.cpuCores) >= Number(task.cpuCores) &&
        Number(vm.ramMb) >= Number(task.ramMb) &&
        Number(vm.storageMb) >= Number(task.storageMb) &&
        Number(vm.bandwidthMbps) >= Number(task.bandwidthMbps)
      );

      if (!fits) {
        errors.push(
          `Task ${task.id}: no VM satisfies all four resource demands.`
        );
      }
    });
  }

  return errors;
}

export default function WorkloadManager({
  request, onApply, disabled
}) {
  const [datasets, setDatasets] = useState(readDatasets);
  const [name, setName] = useState('');
  const [description, setDescription] = useState('');
  const [source, setSource] = useState('');
  const [notice, setNotice] = useState('');

  const errors = validateWorkload(request.tasks, request.vms);

  function persist(next) {
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(next));
      setDatasets(next);
      return true;
    } catch {
      setNotice('Browser storage failed. Export or free storage space.');
      return false;
    }
  }

  function saveDataset() {
    if (!name.trim()) {
      setNotice('Enter a dataset name.');
      return;
    }

    if (errors.length) {
      setNotice('Fix workload validation errors before saving.');
      return;
    }

    const next = addDataset({
      name: name.trim(),
      description: description.trim(),
      source: source.trim(),
      tasks: request.tasks,
      vms: request.vms
    });

    if (next) {
      setDatasets(next);
      setNotice(`Saved dataset: ${name.trim()}`);
      setName('');
    } else {
      setNotice('Browser storage failed. Export or free storage space.');
    }
  }

  async function importCSV(event, kind) {
    const file = event.target.files?.[0];
    event.target.value = '';
    if (!file) return;

    try {
      const items = parseWorkloadCSV(await file.text(), kind);
      const next = {
        ...structuredClone(request),
        [kind]: items
      };

      const problems = validateWorkload(next.tasks, next.vms);
      if (problems.length) {
        setNotice(
          `Import rejected: ${problems.slice(0, 4).join(' | ')}`
        );
        return;
      }

      onApply(next);
      setNotice(`Imported ${items.length} ${kind} from ${file.name}.`);
    } catch (error) {
      setNotice(`CSV import failed: ${error.message}`);
    }
  }

  function loadDataset(dataset) {
    const next = {
      ...structuredClone(request),
      tasks: structuredClone(dataset.tasks),
      vms: structuredClone(dataset.vms)
    };

    const problems = validateWorkload(next.tasks, next.vms);
    if (problems.length) {
      setNotice('Saved dataset failed validation: ' + problems[0]);
      return;
    }

    onApply(next);
    setNotice(`Loaded ${dataset.name} into Experiment Builder.`);
  }

  function removeDataset(id) {
    if (!window.confirm('Delete this browser-local dataset?')) return;
    if (persist(datasets.filter(d => d.id !== id))) {
      setNotice('Dataset deleted.');
    }
  }

  return <div className="workload-manager">
    <div className="page-intro compact">
      <div className="eyebrow">RESEARCH / DATASETS</div>
      <h1>Workload manager</h1>
      <p>Import, validate, save and reuse task/VM workloads.
        All datasets are stored locally in this browser.</p>
    </div>

    <section className="panel">
      <div className="panel-heading">
        <div>
          <h3>Current workload</h3>
          <p>{request.tasks.length} tasks · {request.vms.length} VMs</p>
        </div>
      </div>

      <div className="workload-actions">
        <label className="btn btn-secondary">
          Import task CSV
          <input type="file" accept=".csv,text/csv"
            disabled={disabled}
            onChange={e => importCSV(e, 'tasks')}/>
        </label>

        <label className="btn btn-secondary">
          Import VM CSV
          <input type="file" accept=".csv,text/csv"
            disabled={disabled}
            onChange={e => importCSV(e, 'vms')}/>
        </label>
      </div>

      <p className="muted">
        Task columns: id, cpuCores, ramMb, storageMb,
        bandwidthMbps, lengthMI, arrivalSeconds.
        VM columns: id, mips, cpuCores, ramMb,
        storageMb, bandwidthMbps.
      </p>

      <div className={`comparison-notice ${
        errors.length ? 'is-warning' : 'is-valid'
      }`}>
        {errors.length
          ? `${errors.length} validation issue(s) found.`
          : 'Workload validation passed.'}
      </div>

      {errors.length > 0 && <ul className="workload-errors">
        {errors.slice(0, 20).map((e, i) => <li key={i}>{e}</li>)}
      </ul>}

      <button className="btn btn-secondary"
        disabled={disabled}
        onClick={() => onApply(request, 'builder')}>
        Edit tasks and VMs in Experiment Builder
      </button>
    </section>

    <section className="panel">
      <div className="panel-heading">
        <div><h3>Save reusable dataset</h3>
          <p>Save the currently configured tasks and VMs.</p></div>
      </div>

      <div className="workload-fields">
        <label>Dataset name
          <input value={name} disabled={disabled}
            onChange={e => setName(e.target.value)}
            placeholder="Alibaba pilot workload A"/>
        </label>

        <label>Source / provenance
          <input value={source} disabled={disabled}
            onChange={e => setSource(e.target.value)}
            placeholder="Synthetic / imported CSV / research trace"/>
        </label>

        <label>Description
          <textarea value={description} disabled={disabled}
            onChange={e => setDescription(e.target.value)}
            placeholder="Units, transformations and dataset notes"/>
        </label>
      </div>

      <button className="btn btn-primary"
        disabled={disabled || errors.length > 0}
        onClick={saveDataset}>Save dataset</button>
    </section>

    <section className="panel">
      <div className="panel-heading">
        <div><h3>Saved datasets <span className="count">
          {datasets.length}</span></h3>
          <p>Reusable workloads in this browser profile.</p></div>
      </div>

      {!datasets.length
        ? <div className="empty-state">
            <h3>No datasets saved yet</h3>
            <p>Import a CSV or save your current workload.</p>
          </div>
        : <div className="table-scroll"><table>
            <thead><tr>
              <th>Name</th><th>Source</th><th>Tasks</th>
              <th>VMs</th><th>Saved</th><th>Actions</th>
            </tr></thead>
            <tbody>{datasets.map(d => <tr key={d.id}>
              <td><strong>{d.name}</strong>
                <div className="muted">{d.description}</div></td>
              <td>{d.source || 'Not specified'}</td>
              <td>{d.tasks.length}</td>
              <td>{d.vms.length}</td>
              <td>{new Date(d.savedAt).toLocaleString()}</td>
              <td>
                <button className="btn btn-secondary btn-small"
                  disabled={disabled}
                  onClick={() => loadDataset(d)}>Load</button>
                {' '}
                <button className="btn btn-secondary btn-small"
                  disabled={disabled}
                  onClick={() => removeDataset(d.id)}>Delete</button>
              </td>
            </tr>)}</tbody>
          </table></div>}
    </section>

    {notice && <div className="comparison-notice is-warning"
      role="status">{notice}</div>}
  </div>;
}
