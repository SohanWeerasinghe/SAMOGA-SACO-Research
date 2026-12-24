import {History, MemoryTable, Population, ScheduleRow, TaskHeader, VmTimes, fmt, letter, percent} from './drawings.jsx';

const NAMES = {SHADE: 'SHADE', FIXED: 'The fixed GA', FITNESS_ADAPTIVE: 'The fitness-adaptive GA'};

const count = (n, word, many = `${word}s`) => `${n === 0 ? 'no' : n} ${n === 1 ? word : many}`;
const sentence = text => text[0].toUpperCase() + text.slice(1);
const bestFirst = schedules => schedules.map((_, i) => i)
  .sort((a, b) => schedules[a].fitness - schedules[b].fitness || a - b);

/** The first child that shows as much as possible: crossover, mutation and success. */
export function mostInstructive(lesson) {
  const value = c => (c.crossed ? 4 : 0) + (c.mutations.some(m => m.from !== m.to) ? 2 : 0) + (c.better ? 1 : 0);
  const values = lesson.children.map(value);
  return values.indexOf(Math.max(...values));
}

function ratesText(lesson, child, rank) {
  if (lesson.algorithm === 'SHADE') return <>
    <p>SHADE has a memory with {lesson.memory.crBefore.length} slots of rates that worked before. For every child it
      picks a random slot and draws a new rate, usually close to the value in it.
      {lesson.generation === 1 && ' At the start every slot holds the same values.'}</p>
    <p>The crossover rate comes from slot {child.crSlot + 1} and becomes <b>{percent(child.cr)}</b>. The mutation rate
      comes from slot {child.mrSlot + 1} and becomes <b>{percent(child.mr)}</b>.</p></>;
  if (lesson.algorithm === 'FIXED') return <p>The fixed GA uses the same rates for every child in every generation:
    crossover <b>{percent(child.cr)}</b>, mutation <b>{percent(child.mr)}</b>.</p>;
  const parent = lesson.population[child.parentA].fitness;
  return <>
    <p>The fitness-adaptive GA looks at how good the parents are. Good parents get low rates, so that they are not
      damaged. Parents that are not better than the average get the highest rates.</p>
    <p>Parent 1 (#{rank(child.parentA)}) has fitness {fmt(parent)} and the average is {fmt(lesson.meanBefore)}, so it
      is {parent < lesson.meanBefore ? 'better than' : 'not better than'} the average. The crossover rate, which
      follows the better of the two parents, is <b>{percent(child.cr)}</b> and the mutation rate
      is <b>{percent(child.mr)}</b>.</p></>;
}

function learningText(lesson) {
  if (lesson.algorithm === 'FIXED')
    return <p>The fixed GA learns nothing. Every generation uses the same two rates, whether they work or not.</p>;
  if (lesson.algorithm === 'FITNESS_ADAPTIVE')
    return <p>The fitness-adaptive GA remembers nothing. In the next generation it compares the parents with the new
      average and sets the rates again.</p>;
  const better = lesson.children.filter(c => c.better).length;
  if (!better) return <p>No child was better than its parent, so SHADE has nothing to learn from and the memory
    stays the same.</p>;
  const slot = lesson.memory.slot;
  return <>
    <p>{better === 1 ? 'One child was' : `${better} children were`} better than the parent. SHADE takes the average of
      the rates that made them. Children that improved more count more, and so do higher rates.</p>
    <p>The result is written into slot {slot + 1}: crossover <b>{percent(lesson.memory.crAfter[slot])}</b>,
      mutation <b>{percent(lesson.memory.mrAfter[slot])}</b>. Later children can draw from it. This is how SHADE adapts
      itself.</p></>;
}

/** The steps of one generation, following one child. */
export function stepsOf(lesson, childIndex, showChild) {
  const {population, children, next} = lesson;
  const child = children[childIndex];
  const a = population[child.parentA], b = population[child.parentB];
  const order = bestFirst(population), nextOrder = bestFirst(next);
  const rank = index => order.indexOf(index) + 1;
  const list = drawn => drawn.map(i => `#${rank(i)}`).join(', ');
  const fromB = child.crossed ? child.fromB.filter(Boolean).length : 0;
  const moved = child.mutations.filter(m => m.from !== m.to);
  const same = child.mutations.length - moved.length;
  const improvement = a.fitness - child.result.fitness;
  const afterMutation = child.afterCrossover.slice();
  for (const m of child.mutations) afterMutation[m.task] = m.to;
  const marks = (items, name) => Object.fromEntries(items.map(m => [m.task, name]));

  return [
    {
      title: 'Start with a population',
      text: <><p>A genetic algorithm works with many schedules at once. Each row is one complete schedule, and each box is
        one task. The letter says which VM runs it.</p>
        <p>The fitness says how good a schedule is. <b>Lower is better.</b> The best one now has {fmt(population[order[0]].fitness)}.
          {lesson.generation === 1 && ' One schedule deals the tasks out in turn. The others start at random.'}</p></>,
      view: <Population lesson={lesson} schedules={population} order={order} label="Population"/>
    },
    {
      title: 'Keep the best',
      text: lesson.kept.length
        ? <p>The best {lesson.kept.length === 1 ? 'schedule goes' : `${lesson.kept.length} schedules go`} straight into
          the next generation, unchanged. A good solution can never get lost this way. The
          other {count(children.length, 'place')} go to new children.</p>
        : <p>This population is too small to reserve a place for the best. All {children.length} places go to new children.</p>,
      view: <Population lesson={lesson} schedules={population} order={order} label="Population"
        highlight={i => lesson.kept.includes(i)} tag={i => lesson.kept.includes(i) && <em className="lesson-tag">Kept</em>}/>
    },
    {
      title: 'Choose two parents',
      text: <><p>We follow child {childIndex + 1} of {children.length}. For each parent, three schedules are drawn at random and
        the best of them wins. Good schedules win more often, but others also get a chance. A schedule can be drawn twice.</p>
        <p>Drawn for parent 1: {list(child.drawnA)}. <b>#{rank(child.parentA)} wins.</b><br/>
          Drawn for parent 2: {list(child.drawnB)}. <b>#{rank(child.parentB)} wins.</b></p></>,
      view: <Population lesson={lesson} schedules={population} order={order} label="Population"
        highlight={i => i === child.parentA || i === child.parentB}
        tag={i => <>
          {i === child.parentA && <em className="lesson-tag">Parent 1</em>}
          {i === child.parentB && <em className="lesson-tag is-b">Parent 2</em>}
          {i !== child.parentA && i !== child.parentB && (child.drawnA.includes(i) || child.drawnB.includes(i))
            && <em className="lesson-tag is-drawn">drawn</em>}</>}/>
    },
    {
      title: 'Set the crossover and mutation rate',
      text: ratesText(lesson, child, rank),
      view: <>
        <div className="lesson-rates">
          <div><span>Crossover rate</span><b>{percent(child.cr)}</b><small>chance that the parents are mixed</small></div>
          <div><span>Mutation rate</span><b>{percent(child.mr)}</b><small>chance for each task to get a random VM</small></div>
        </div>
        {lesson.memory && <MemoryTable memory={lesson.memory} used={{cr: child.crSlot, mr: child.mrSlot}}/>}
      </>
    },
    {
      title: 'Crossover: mix the parents',
      text: child.crossed
        ? <p>The chance was {percent(child.cr)} and this time it happened. Each task takes its VM from parent 1 or parent 2,
          like flipping a coin. Here {count(fromB, 'task')} came from parent 2 and {count(lesson.tasks.length - fromB, 'task')} from parent 1.</p>
        : <p>The chance was {percent(child.cr)} and this time it did not happen. The child starts as a copy of parent 1.</p>,
      view: <div className="lesson-table">
        <TaskHeader lesson={lesson}/>
        <ScheduleRow lesson={lesson} label="Parent 1" vms={a.vms} note={fmt(a.fitness)}
          marks={child.crossed ? Object.fromEntries(child.fromB.map((other, t) => [t, other ? 'is-unused' : ''])) : {}}/>
        <ScheduleRow lesson={lesson} label="Parent 2" vms={b.vms} note={fmt(b.fitness)}
          marks={Object.fromEntries(lesson.tasks.map((_, t) => [t, child.crossed && child.fromB[t] ? '' : 'is-unused']))}/>
        <ScheduleRow lesson={lesson} label="Child" vms={child.afterCrossover} className="is-child is-dealt"/>
      </div>
    },
    {
      title: 'Mutation: change a few tasks at random',
      text: <><p>Every task has a chance of {percent(child.mr)} to get a random VM. This brings in ideas that neither parent has.</p>
        <p>{child.mutations.length === 0 ? 'This time no task was chosen.' : <>
          {moved.length > 0 && <>{moved.map(m => `${lesson.tasks[m.task]} moves from ${letter(m.from)} to ${letter(m.to)}`).join(', ')}. </>}
          {same > 0 && sentence(`${count(same, 'task')} drew the VM ${same === 1 ? 'it' : 'they'} already had.`)}</>}</p></>,
      view: <div className="lesson-table">
        <TaskHeader lesson={lesson}/>
        <ScheduleRow lesson={lesson} label="Before" vms={child.afterCrossover}/>
        <ScheduleRow lesson={lesson} label="Child" vms={afterMutation} className="is-child"
          marks={marks(child.mutations, 'is-changed')}/>
      </div>
    },
    ...(child.repairs.length ? [{
      title: 'Repair: make every task fit',
      text: <p>{sentence(count(child.repairs.length, 'task'))} landed on a VM that is too small
        for {child.repairs.length === 1 ? 'it and moves' : 'them and move'} to a random VM that is large enough.</p>,
      view: <div className="lesson-table">
        <TaskHeader lesson={lesson}/>
        <ScheduleRow lesson={lesson} label="Before" vms={afterMutation}/>
        <ScheduleRow lesson={lesson} label="Child" vms={child.result.vms} className="is-child"
          marks={marks(child.repairs, 'is-changed')}/>
      </div>
    }] : []),
    {
      title: 'Score the child',
      text: <p>The fitness adds up {lesson.terms.length === 6 ? 'six' : 'five'} parts, each multiplied by its weight. Makespan is the time until the last VM is
        ready, divided by the shortest time that is possible in theory. The balance parts are 0 when the load is spread evenly.</p>,
      view: <>
        <VmTimes lesson={lesson} schedules={[{name: 'Parent 1', vms: a.vms}, {name: 'Child', vms: child.result.vms}]}/>
        <div className="table-scroll"><table aria-label="Fitness">
          <thead><tr><th>Part</th><th>Weight</th><th>Parent 1</th><th>Child</th><th>Child, weighted</th></tr></thead>
          <tbody>
            {lesson.terms.map((term, i) => <tr key={term.name}>
              <td>{term.name}</td><td>{term.weight}</td><td>{fmt(a.parts[i])}</td><td>{fmt(child.result.parts[i])}</td>
              <td>{fmt(term.weight * child.result.parts[i])}</td></tr>)}
            <tr><td><strong>Fitness</strong></td><td/><td><strong>{fmt(a.fitness)}</strong></td><td/>
              <td><strong>{fmt(child.result.fitness)}</strong></td></tr>
          </tbody>
        </table></div>
      </>
    },
    {
      title: 'Keep the better one',
      text: child.better
        ? <p>The child has fitness {fmt(child.result.fitness)} and parent 1 has {fmt(a.fitness)}. The child is better
          by {fmt(improvement)}, so <b>the child gets the place</b> in the next generation.</p>
        : <p>The child has fitness {fmt(child.result.fitness)} and parent 1 has {fmt(a.fitness)}. The child is not better,
          so <b>parent 1 keeps the place</b> and the child is thrown away.</p>,
      view: <div className="lesson-table">
        <TaskHeader lesson={lesson} note="Fitness"/>
        {[['Parent 1', a, !child.better], ['Child', child.result, child.better]].map(([label, s, wins]) =>
          <ScheduleRow key={label} lesson={lesson} vms={s.vms} note={fmt(s.fitness)}
            label={<>{label} {wins && <em className="lesson-tag">Stays</em>}</>}
            className={wins ? 'is-highlighted' : 'is-dropped'}/>)}
      </div>
    },
    {
      title: 'Do the same for every child',
      text: <p>All {children.length} children are made in this way. {sentence(
        count(children.filter(c => c.better).length, 'child', 'children'))} beat the parent.
        Click Follow to see the steps of another child.</p>,
      view: <div className="table-scroll"><table aria-label="Children">
        <thead><tr><th>Child</th><th>Parents</th><th>Crossover</th><th>Mutation</th><th>Parent 1</th><th>Child</th><th>Stays</th><th/></tr></thead>
        <tbody>{children.map((c, i) => <tr key={i} className={i === childIndex ? 'is-highlighted' : ''}>
          <td><strong>{i + 1}</strong></td>
          <td>#{rank(c.parentA)} and #{rank(c.parentB)}</td>
          <td>{percent(c.cr)}, {c.crossed ? 'mixed' : 'copied'}</td>
          <td>{percent(c.mr)}, {count(c.mutations.filter(m => m.from !== m.to).length, 'task')} moved</td>
          <td>{fmt(population[c.parentA].fitness)}</td>
          <td>{fmt(c.result.fitness)}</td>
          <td>{c.better ? <strong>Child</strong> : 'Parent 1'}</td>
          <td>{i === childIndex ? <span className="muted">Shown</span>
            : <button className="btn btn-secondary btn-small" aria-label={`Follow child ${i + 1}`}
              onClick={() => showChild(i)}>Follow</button>}</td>
        </tr>)}</tbody>
      </table></div>
    },
    {
      title: 'Learn from it',
      text: learningText(lesson),
      view: lesson.memory ? <MemoryTable memory={lesson.memory} after/>
        : <div className="lesson-rates"><div><span>{NAMES[lesson.algorithm]}</span>
          <b>{lesson.algorithm === 'FIXED' ? 'No learning' : 'No memory'}</b>
          <small>Choose SHADE above to compare</small></div></div>
    },
    {
      title: 'The next generation',
      text: <><p>This is the new population. The average fitness went from {fmt(lesson.meanBefore)} to <b>{fmt(lesson.meanAfter)}</b>.
        The best {lesson.bestAfter < lesson.bestBefore
        ? <>went from {fmt(lesson.bestBefore)} to <b>{fmt(lesson.bestAfter)}</b>.</>
        : <>stayed at <b>{fmt(lesson.bestAfter)}</b>.</>}</p>
        <p>The same steps now start again. A real run repeats them many times.</p></>,
      view: <>
        <Population lesson={lesson} schedules={next} order={nextOrder} label="Next population"
          highlight={i => i === lesson.kept.length + childIndex && child.better}
          tag={i => i < lesson.kept.length ? <em className="lesson-tag">Kept</em>
            : children[i - lesson.kept.length].better && <em className="lesson-tag is-b">New</em>}/>
        <History history={lesson.history}/>
      </>
    }
  ];
}
