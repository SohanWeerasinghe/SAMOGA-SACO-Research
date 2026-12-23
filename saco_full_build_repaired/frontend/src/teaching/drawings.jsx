export const letter = vm => String.fromCharCode(65 + vm);
export const fmt = value => value.toFixed(4);
export const percent = value => `${Math.round(value * 1000) / 10}%`;

/** One schedule: a box per task with the letter of its VM. `marks` gives a class per task. */
export function ScheduleRow({lesson, vms, label, note, marks = {}, className = ''}) {
  return <div className={`lesson-row ${className}`}>
    <span className="lesson-label">{label}</span>
    <div className="lesson-genes">{vms.map((vm, t) =>
      <span key={t} className={`lesson-gene vm-${vm} ${marks[t] || ''}`} style={{'--t': t}}
        title={`${lesson.tasks[t]} runs on ${lesson.vms[vm]}`}>{letter(vm)}</span>)}</div>
    <span className="lesson-note">{note}</span>
  </div>;
}

export function TaskHeader({lesson, note = ''}) {
  return <div className="lesson-row is-header" aria-hidden="true">
    <span className="lesson-label">Task</span>
    <div className="lesson-genes">{lesson.tasks.map((name, t) =>
      <span key={name + t} title={name}>{t + 1}</span>)}</div>
    <span className="lesson-note">{note}</span>
  </div>;
}

/** All schedules of a population, best first. `tag` returns the badges of a schedule. */
export function Population({lesson, schedules, order, tag = () => null, highlight = () => false, label}) {
  return <div className="lesson-table" role="group" aria-label={label}>
    <TaskHeader lesson={lesson} note="Fitness"/>
    {order.map((index, rank) => <ScheduleRow key={index} lesson={lesson} vms={schedules[index].vms}
      label={<>#{rank + 1} {tag(index)}</>} note={fmt(schedules[index].fitness)}
      className={highlight(index) ? 'is-highlighted' : ''}/>)}
  </div>;
}

export function VmKey({lesson}) {
  return <div className="lesson-key">{lesson.vms.map((name, v) =>
    <span key={name + v}><i className={`lesson-gene vm-${v}`}>{letter(v)}</i>{name}</span>)}</div>;
}

/** The time every VM needs for its tasks, for two schedules. */
export function VmTimes({lesson, schedules}) {
  const times = schedules.map(({vms}) => lesson.vms.map((_, v) =>
    vms.reduce((sum, vm, t) => sum + (vm === v ? lesson.seconds[t][v] : 0), 0)));
  const longest = Math.max(...times.flat());
  return <div className="lesson-times">{schedules.map(({name}, i) => {
    const makespan = Math.max(...times[i]);
    return <figure key={name} aria-label={`Time of every VM, ${name}`}>
      <figcaption><b>{name}</b> ready after {makespan.toFixed(1)} s</figcaption>
      {times[i].map((seconds, v) => <div className="lesson-time" key={v}>
        <span>{letter(v)}</span>
        <div><i className={seconds === makespan ? 'is-longest' : ''}
          style={{width: `${seconds / longest * 100}%`}}/></div>
        <span>{seconds.toFixed(1)} s</span>
      </div>)}
    </figure>;
  })}</div>;
}

/** The SHADE memory: one column per slot. */
export function MemoryTable({memory, after = false, used = {}}) {
  const cr = after ? memory.crAfter : memory.crBefore;
  const mr = after ? memory.mrAfter : memory.mrBefore;
  const mark = (row, i) => (after ? memory.slot === i : used[row] === i) ? 'is-used' : '';
  return <div className="table-scroll"><table className="lesson-memory" aria-label="SHADE memory">
    <thead><tr><th>Slot</th>{cr.map((_, i) => <th key={i}>{i + 1}</th>)}</tr></thead>
    <tbody>
      <tr><td>Crossover rate</td>{cr.map((v, i) => <td key={i} className={mark('cr', i)}>{v.toFixed(2)}</td>)}</tr>
      <tr><td>Mutation rate</td>{mr.map((v, i) => <td key={i} className={mark('mr', i)}>{v.toFixed(3)}</td>)}</tr>
    </tbody>
  </table></div>;
}

/** Best fitness from the start to this generation. */
export function History({history}) {
  const width = 640, height = 120, top = 12, bottom = 22, left = 52, right = 60;
  const high = Math.max(...history), low = Math.min(...history), span = high - low || 1;
  const x = i => left + i * (width - left - right) / Math.max(1, history.length - 1);
  const y = f => top + (high - f) / span * (height - top - bottom);
  const last = history.length - 1;
  return <figure className="lesson-history" aria-label="Best fitness so far">
    <figcaption>Best fitness so far, lower is better</figcaption>
    <svg viewBox={`0 0 ${width} ${height}`} role="img"
      aria-label={`From ${fmt(history[0])} at the start to ${fmt(history[last])} after generation ${last}`}>
      <line x1={left} x2={width - right} y1={height - bottom + 4} y2={height - bottom + 4}/>
      <polyline points={history.map((f, i) => `${x(i)},${y(f)}`).join(' ')}/>
      {history.map((f, i) => <circle key={i} cx={x(i)} cy={y(f)} r={i === last ? 5 : 3}>
        <title>{i ? `Generation ${i}` : 'Start'}: {fmt(f)}</title></circle>)}
      <text x={left - 8} y={y(history[0]) + 4} textAnchor="end">{fmt(history[0])}</text>
      <text x={x(last) + 10} y={y(history[last]) + 4}>{fmt(history[last])}</text>
      <text x={left} y={height - 3} textAnchor="middle">Start</text>
      <text x={x(last)} y={height - 3} textAnchor="middle">Generation {last}</text>
    </svg>
  </figure>;
}
