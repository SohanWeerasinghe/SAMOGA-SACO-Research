import {useMemo, useState} from 'react';
import {fmt} from './ui.jsx';

/** Puts tasks that overlap on the same VM in separate lanes. */
export function lanes(tasks) {
  const ends = [];
  const placed = [...tasks].sort((a, b) => a.startSeconds - b.startSeconds).map(task => {
    let lane = ends.findIndex(end => end <= task.startSeconds + 1e-9);
    if (lane < 0) lane = ends.length;
    ends[lane] = task.finishSeconds;
    return {...task, lane};
  });
  return {placed, count: Math.max(1, ends.length)};
}

export default function VmTimeline({tasks, vms}) {
  const [shown, setShown] = useState(null);
  const end = Math.max(...tasks.map(t => t.finishSeconds), 1e-9);
  const rows = useMemo(() => {
    const ids = [...new Set([...vms.map(vm => vm.id), ...tasks.map(t => t.vmId)])];
    return ids.map(id => ({id, ...lanes(tasks.filter(t => t.vmId === id))}));
  }, [tasks, vms]);

  return <figure className="vm-timeline" aria-label="What each VM does over time">
    <div className="vm-rows">{rows.map(row => {
      const height = Math.min(64, Math.max(26, row.count * 6));
      return <div className="vm-row" key={row.id}>
        <span className="vm-name">{row.id}</span>
        <div className="vm-track" style={{height}} role="img"
          aria-label={`${row.id}: ${row.placed.length} tasks`} onMouseLeave={() => setShown(null)}>
          {row.placed.map(t => <i key={t.taskId}
            className={shown?.taskId === t.taskId ? 'is-shown' : ''}
            onMouseEnter={() => setShown(t)}
            style={{
              left: `${t.startSeconds / end * 100}%`,
              width: `max(2px, calc(${(t.finishSeconds - t.startSeconds) / end * 100}% - 2px))`,
              top: `${t.lane / row.count * 100}%`,
              height: `calc(${100 / row.count}% - ${row.count > 12 ? 0 : 1}px)`
            }}/>)}
          {shown?.vmId === row.id && <span
            className={`range-tip vm-tip ${shown.startSeconds > end / 2 ? 'is-left' : ''}`}
            style={shown.startSeconds > end / 2
              ? {right: `${100 - shown.finishSeconds / end * 100}%`}
              : {left: `${shown.startSeconds / end * 100}%`}}>
            <b>{shown.taskId}</b>{fmt(shown.startSeconds)} s to {fmt(shown.finishSeconds)} s
            {shown.waitingSeconds > 0 && `, waited ${fmt(shown.waitingSeconds)} s`}</span>}
        </div>
        <span className="vm-count">{row.placed.length} {row.placed.length === 1 ? 'task' : 'tasks'}</span>
      </div>;
    })}</div>
    <div className="vm-scale"><span>0 s</span><span>{fmt(end / 2)} s</span><span>{fmt(end)} s</span></div>
  </figure>;
}
