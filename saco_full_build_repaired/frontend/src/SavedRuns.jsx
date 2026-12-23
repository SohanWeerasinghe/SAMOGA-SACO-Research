import {useState} from 'react';
import {ALGORITHMS, algorithmName} from './algorithms.js';
import {fmt, PageIntro} from './ui.jsx';

export default function SavedRuns({history, selected, onSelect, onOpen, onCompare, onExport, disabled}) {
  const [filter, setFilter] = useState('ALL');
  const shown = history.filter(h => filter === 'ALL' || h.request?.algorithmMode === filter);

  return <>
    <PageIntro title="Saved runs">
      Every finished run is kept in this browser. Open one again, or tick two or more to compare them.
    </PageIntro>

    <section className="panel">
      <div className="panel-heading">
        <div><h3>Runs <span className="count">{history.length}</span></h3>
          <p>Clearing the browser data deletes them, so export what you want to keep.</p></div>
        <button className="btn btn-secondary btn-small" disabled={!history.length}
          onClick={onExport}>Export all runs (JSON)</button>
      </div>

      <div className="history-toolbar">
        <label>Algorithm
          <select value={filter} onChange={e => setFilter(e.target.value)}>
            <option value="ALL">All</option>
            {ALGORITHMS.map(a => <option key={a.id} value={a.id}>{a.name}</option>)}
          </select>
        </label>
        <button className="btn btn-primary btn-small" disabled={selected.length < 2} onClick={onCompare}>
          Compare selected ({selected.length})
        </button>
      </div>

      {!shown.length ? <div className="empty-state">
        <h3>{history.length ? 'No runs of this algorithm' : 'No runs yet'}</h3>
        <p>A run appears here as soon as it has finished.</p>
      </div> : <div className="table-scroll is-long"><table aria-label="Saved runs">
        <thead><tr><th>Compare</th><th>Finished</th><th>Algorithm</th><th>Tasks</th><th>VMs</th>
          <th>Seed</th><th>Makespan</th><th>Fitness</th><th></th></tr></thead>
        <tbody>{shown.map(h => <tr key={h.jobId}>
          <td><input type="checkbox" aria-label={`Select ${h.jobId} for comparison`}
            checked={selected.includes(h.jobId)}
            onChange={e => onSelect(e.target.checked
              ? [...selected, h.jobId] : selected.filter(id => id !== h.jobId))}/></td>
          <td>{h.at ? new Date(h.at).toLocaleString() : '—'}</td>
          <td>{algorithmName(h.request?.algorithmMode)}</td>
          <td>{h.request?.tasks?.length ?? '—'}</td>
          <td>{h.request?.vms?.length ?? '—'}</td>
          <td>{h.request?.seed ?? '—'}</td>
          <td>{fmt(h.result?.metrics?.makespan)} s</td>
          <td>{fmt(h.result?.metrics?.compositeFitness, 4)}</td>
          <td><button className="btn btn-secondary btn-small" disabled={disabled}
            onClick={() => onOpen(h)}>Open</button></td>
        </tr>)}</tbody>
      </table></div>}
    </section>
  </>;
}
