import {useEffect, useMemo, useState} from 'react';
import {useBackgroundJob} from './backgroundJob.js';
import SaveExperiment from './SaveExperiment.jsx';
import {parseWorkloadCSV, validateWorkload} from './WorkloadManager.jsx';
import {
  CLEAR, GOALS, chanceOfFirst, contestants, examplePrices, rank, resamples, sharesOf, slidersOf,
  weightsFor, winnersAlong
} from './weights.js';
import exampleTasks from './example-workload/tasks.csv?raw';
import exampleVms from './example-workload/vms.csv?raw';

const STORAGE_KEY = 'saco.weights.v1';
const TUNING_SEEDS = 5;
const HINTS = {
  makespan: 'How soon the last VM is ready',
  cost: 'What the busy time of the VMs costs',
  balance: 'How evenly RAM, storage, bandwidth and tasks are spread'
};

const percent = share => `${Number((share * 100).toFixed(1))}%`;
const money = dollars => `$${dollars < 1 ? dollars.toPrecision(3) : dollars.toFixed(2)}`;

function list(names) {
  return names.length < 2 ? names.join('') : `${names.slice(0, -1).join(', ')} and ${names.at(-1)}`;
}

function verdict(ranking, chance) {
  const [first, ...others] = ranking;
  if (chance[first.key] >= CLEAR) return `${first.name} is clearly first with these weights.`;
  const close = others.filter(r => chance[r.key] >= 1 - CLEAR).map(r => r.name);
  return `No clear winner with these weights. ${first.name} has the lowest average fitness, but ${
    list(close)} could also be first.`;
}

function Ranking({ranking, chance, before}) {
  const longest = Math.max(...ranking.map(r => r.fitness));
  const place = Object.fromEntries(ranking.map((r, i) => [r.key, i]));
  // The rows keep their order in the page and only slide to their place.
  const rows = [...ranking].sort((a, b) => before.indexOf(a.key) - before.indexOf(b.key));

  return <figure className="weight-ranking">
    <figcaption className="range-key">{GOALS.map(([goal, name]) =>
      <span key={goal}><i className={`weight-swatch is-${goal}`}/>{name}</span>)}</figcaption>
    <div className="weight-bars" style={{'--rows': rows.length}} aria-hidden="true">
      {rows.map(r => {
        const moved = before.indexOf(r.key) - place[r.key];
        return <div className="weight-bar" key={r.key} style={{'--place': place[r.key]}}>
          <span className="weight-place">{place[r.key] + 1}</span>
          <strong>{r.name}</strong>
          <div className="weight-track">{GOALS.map(([goal, name]) => r.parts[goal] > 0 &&
            <i key={goal} className={`is-${goal}`} title={`${name}: ${r.parts[goal].toFixed(4)}`}
              style={{width: `${r.parts[goal] / longest * 100}%`}}/>)}</div>
          <span>{r.fitness.toFixed(4)}</span>
          <small>{moved > 0 ? `up ${moved}` : moved < 0 ? `down ${-moved}` : ''}</small>
        </div>;
      })}
    </div>

    <div className="table-scroll">
      <table aria-label="Ranking">
        <thead><tr><th>Place</th><th>Algorithm</th><th>Mean fitness</th><th>Chance of being first</th>
          <th>Mean makespan (s)</th><th>Mean cost</th></tr></thead>
        <tbody>{ranking.map((r, i) => <tr key={r.key}>
          <td>{i + 1}</td><td><strong>{r.name}</strong></td><td>{r.fitness.toFixed(4)}</td>
          <td>{Math.round(chance[r.key] * 100)}%</td><td>{r.seconds.toFixed(2)}</td><td>{money(r.dollars)}</td>
        </tr>)}</tbody>
      </table>
    </div>
  </figure>;
}

function Results({result, experiment, shares, changed}) {
  const {workload, cost} = experiment.request;
  const rows = useMemo(() => contestants(result, experiment.weights), [result, experiment]);
  const draws = useMemo(() => resamples(result.testSeeds.length), [result]);
  const ranWith = sharesOf(experiment.sliders);
  const before = rank(rows, ranWith).map(r => r.key);
  const ranking = rank(rows, shares);
  const chance = chanceOfFirst(rows, shares, draws);
  const costs = rows.flatMap(r => r.runs.map(run => run.cost));
  const sameCost = Math.max(...costs) - Math.min(...costs) < 1e-9;

  return <>
    <section className="panel">
      <div className="panel-heading">
        <div>
          <h3>Ranking</h3>
          <p>{result.tasks} tasks, {result.vms} VMs, {result.evaluationsPerRun} evaluations in every
            run, {result.testSeeds.length} seeds.{result.balanceByVmSize ? ' Load balanced by VM size.' : ''}</p>
        </div>
        <div className="result-buttons"><SaveExperiment experiment={experiment} result={result}/></div>
      </div>

      <div className="comparison-notice is-valid" aria-live="polite"><b>{verdict(ranking, chance)}</b></div>
      {changed && <div className="comparison-notice is-warning">
        You are looking at schedules that were made for makespan {percent(ranWith.makespan)}, cost {
          percent(ranWith.cost)} and balance {percent(ranWith.balance)}, scored with your new weights. The genetic
        algorithms would look for other schedules now. Click Run again with these weights to let them.
      </div>}
      {sameCost && <div className="comparison-notice is-warning">
        With these prices every schedule costs the same, because each VM asks the same price for the same amount of
        work. Cost cannot change the ranking then.
      </div>}

      <Ranking ranking={ranking} chance={chance} before={before}/>
      <ul className="fair-notes">
        <li>Lower fitness is better. A bar shows how much each goal adds to the mean fitness.</li>
        <li>Chance of being first: the seeds are drawn again 1,000 times, and this is how often the algorithm has
          the lowest mean. From {CLEAR * 100}% it counts as clear.</li>
        <li>Round-Robin and Min-Min are simple rules. They make the same schedule whatever the weights are.</li>
      </ul>
    </section>

    <section className="panel">
      <div className="panel-heading"><div>
        <h3>When does the first place change?</h3>
        <p>One weight goes from 0% to 100%. The other two keep their proportions.</p>
      </div></div>
      <div className="table-scroll"><table aria-label="First place">
        <thead><tr><th>Weight</th><th>Now</th><th>Lowest mean fitness</th></tr></thead>
        <tbody>{GOALS.map(([goal, name]) => <tr key={goal}>
          <td><strong>{name}</strong></td><td>{percent(shares[goal])}</td>
          <td>{winnersAlong(goal, rows, shares).map(r =>
            `${r.name} ${r.from === r.to ? `at ${r.from}%` : `from ${r.from}% to ${r.to}%`}`).join(', ')}</td>
        </tr>)}</tbody>
      </table></div>
      <ul className="fair-notes">
        <li>This uses the schedules above and only the averages, so small leads can be chance.</li>
        <li>Prices per hour in this run: {workload.vms.map((vm, i) =>
          `${vm.id} $${cost.pricesPerHour[i]}`).join(', ')}.</li>
      </ul>
    </section>
  </>;
}

export default function WeightSliders({request, onApply, disabled = false}) {
  const job = useBackgroundJob('/comparisons', STORAGE_KEY, 'run');
  const {status, experiment, error, setError, running} = job;
  const [sliders, setSliders] = useState(() => experiment?.sliders || slidersOf(request.weights));
  const [prices, setPrices] = useState(() =>
    experiment?.request.cost.pricesPerHour.length === request.vms.length
      ? experiment.request.cost.pricesPerHour : examplePrices(request.vms));
  const [seeds, setSeeds] = useState(10);

  // Other VMs need other prices.
  const speeds = request.vms.map(vm => vm.mips).join();
  const [pricedSpeeds, setPricedSpeeds] = useState(speeds);
  useEffect(() => {
    if (speeds === pricedSpeeds) return;
    setPricedSpeeds(speeds);
    setPrices(examplePrices(request.vms));
  }, [speeds]);

  const shares = sharesOf(sliders);
  const complete = status?.status === 'COMPLETE' && experiment;
  const ranWith = complete && sharesOf(experiment.sliders);
  const changed = complete && GOALS.some(([goal]) => Math.abs(shares[goal] - ranWith[goal]) > 1e-9);
  const busy = running || disabled;
  const totalRuns = 18 * TUNING_SEEDS + 3 * Number(seeds);

  async function start() {
    const problems = validateWorkload(request.tasks, request.vms);
    if (problems.length) {
      setError(problems[0]);
      return;
    }
    setError('');
    const {weights, cost} = weightsFor(shares, request.weights);
    const body = {
      workload: {...request, weights},
      tuningSeedStart: 101, tuningSeeds: TUNING_SEEDS,
      testSeedStart: 1, testSeeds: Number(seeds),
      cost: {weight: cost, pricesPerHour: prices.map(Number)}
    };
    try {
      await job.start(body, totalRuns, {type: 'comparison', request: body, sliders, weights: request.weights});
    } catch (e) {
      setError(e.message);
    }
  }

  return <div className="result-stack">
    <div className="page-intro compact">
      <div className="eyebrow">RESEARCH / WEIGHTS</div>
      <h1>Weight sliders</h1>
      <p>Decide how much makespan, cost and balance matter, and watch the ranking of the algorithms change.</p>
    </div>

    <section className="panel">
      <div className="panel-heading">
        <div>
          <h3>What matters to you?</h3>
          <p>{request.tasks.length} tasks · {request.vms.length} VMs</p>
        </div>
        <button className="btn btn-secondary btn-small" disabled={busy} onClick={() => onApply({
          ...structuredClone(request),
          tasks: parseWorkloadCSV(exampleTasks, 'tasks'),
          vms: parseWorkloadCSV(exampleVms, 'vms')
        })}>Load example workload</button>
      </div>

      <div className="weight-sliders">{GOALS.map(([goal, name]) => <label key={goal}>
        <span><strong>{name}</strong><small>{HINTS[goal]}</small></span>
        <input type="range" min="0" max="100" value={sliders[goal]} aria-label={name}
          aria-valuetext={percent(shares[goal])} className={`is-${goal}`} style={{'--at': `${sliders[goal]}%`}}
          onChange={e => setSliders({...sliders, [goal]: Number(e.target.value)})}/>
        <b>{percent(shares[goal])}</b>
      </label>)}</div>

      <details className="fair-tuning weight-prices">
        <summary>Price of every VM</summary>
        <p className="muted">Dollars per hour while a VM is busy. These are example prices, not those of a provider:
          a VM that is twice as fast costs about 2.5 times as much. Enter your own prices if you have them.</p>
        <div className="weight-price-grid">{request.vms.map((vm, i) => <label className="field" key={vm.id + i}>
          <span>{vm.id}, {vm.mips} MIPS</span>
          <input type="number" min="0" step="any" value={prices[i] ?? ''} disabled={busy}
            onChange={e => setPrices(prices.map((p, j) => j === i ? e.target.value : p))}/>
        </label>)}</div>
      </details>

      <div className="script-toolbar">
        <button className="btn btn-primary" disabled={busy} onClick={start}>
          {running ? 'Running…' : changed ? 'Run again with these weights'
            : complete ? 'Run again' : 'Run the algorithms'}</button>
        {running && <button className="btn btn-secondary" onClick={job.stop}>Stop</button>}
        <button className="btn btn-secondary" disabled={running}
          onClick={() => setSliders(slidersOf(request.weights))}>Reset the weights</button>
        <label className="lesson-speed">Seeds (5–60) <input type="number" min="5" max="60" value={seeds}
          disabled={busy} onChange={e => setSeeds(e.target.value)}/></label>
      </div>
      {running && <div className="fair-progress" role="status">
        <progress value={status.completedRuns} max={status.totalRuns}/>
        <span>{status.phase}: {status.completedRuns} of {status.totalRuns} runs finished</span>
      </div>}
      {status?.status === 'STOPPED' && <p role="status">The run was stopped.</p>}
      {!complete && !running && <p className="muted">Each algorithm first gets its best setting for these weights.
        After that you can move the sliders and see the ranking change at once.</p>}
    </section>

    {(error || status?.status === 'FAILED') && <div className="comparison-notice is-warning" role="alert">
      {error || `The run failed: ${status.error}`}</div>}

    {complete && <Results result={status.result} experiment={experiment} shares={shares} changed={changed}/>}
  </div>;
}
