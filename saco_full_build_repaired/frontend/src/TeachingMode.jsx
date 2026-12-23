import {useEffect, useState} from 'react';
import {api} from './backgroundJob.js';
import {VmKey} from './teaching/drawings.jsx';
import {EXAMPLE, EXAMPLE_SEED, MAX_TASKS, MAX_VMS, POPULATION} from './teaching/example.js';
import {mostInstructive, stepsOf} from './teaching/steps.jsx';

const ALGORITHMS = [['SHADE', 'SHADE'], ['FIXED', 'Fixed GA'], ['FITNESS_ADAPTIVE', 'Fitness-adaptive GA']];
const SPEEDS = [['14', 'Slow'], ['9', 'Normal'], ['5', 'Fast']];   // seconds per step

export default function TeachingMode({request}) {
  const [algorithm, setAlgorithm] = useState('SHADE');
  const [source, setSource] = useState('example');
  const [seed, setSeed] = useState(EXAMPLE_SEED);
  const [generation, setGeneration] = useState(1);
  const [lesson, setLesson] = useState(null);
  const [error, setError] = useState('');
  const [childIndex, setChildIndex] = useState(0);
  const [step, setStep] = useState(0);
  const [playing, setPlaying] = useState(false);
  const [speed, setSpeed] = useState('9');

  const {tasks, vms} = request;
  const fits = tasks.length <= MAX_TASKS && vms.length <= MAX_VMS;
  const workload = source === 'own' && fits ? request : EXAMPLE;

  useEffect(() => {
    let current = true;
    const {fixedCr, fixedMr, weights, capacityAware, balanceByVmSize} = workload;
    api('/lessons', {
      method: 'POST',
      headers: {'Content-Type': 'application/json'},
      body: JSON.stringify({generation, workload: {
        tasks: workload.tasks, vms: workload.vms, fixedCr, fixedMr, weights, capacityAware, balanceByVmSize,
        algorithmMode: algorithm, populationSize: POPULATION, seed
      }})
    }).then(answer => {
      if (!current) return;
      setLesson(answer);
      setChildIndex(mostInstructive(answer));
      setError('');
    }, problem => {
      if (!current) return;
      setLesson(null);
      setPlaying(false);
      setError(problem.message);
    });
    return () => { current = false; };
  }, [algorithm, workload, seed, generation]);

  const steps = lesson ? stepsOf(lesson, childIndex, index => {
    setChildIndex(index);
    setStep(2);
    setPlaying(false);
  }) : [];
  const last = steps.length - 1;
  const shown = steps[Math.min(step, last)];

  useEffect(() => {
    if (!playing || !lesson) return undefined;
    if (step >= last) {
      setPlaying(false);
      return undefined;
    }
    const timer = setTimeout(() => setStep(step + 1), Number(speed) * 1000);
    return () => clearTimeout(timer);
  }, [playing, step, last, speed, lesson]);

  function move(to) {
    setPlaying(false);
    setStep(Math.max(0, Math.min(last, to)));
  }

  function restart(change) {
    change();
    setStep(0);
    setPlaying(false);
  }

  function play() {
    if (step >= last) setStep(0);
    setPlaying(!playing);
  }

  return <div className="result-stack">
    <div className="page-intro compact">
      <div className="eyebrow">LEARNING / ONE GENERATION</div>
      <h1>Teaching mode</h1>
      <p>Follow one generation of the genetic algorithm step by step. Everything you see comes from a real SAMOGA run.</p>
    </div>

    <section className="panel">
      <div className="lesson-settings">
        <label className="field"><span>Algorithm</span>
          <select value={algorithm} onChange={e => restart(() => setAlgorithm(e.target.value))}>
            {ALGORITHMS.map(([key, name]) => <option key={key} value={key}>{name}</option>)}
          </select></label>
        <label className="field"><span>Workload</span>
          <select value={source === 'own' && fits ? 'own' : 'example'}
            onChange={e => restart(() => { setSource(e.target.value); setGeneration(1); })}>
            <option value="example">Small example, 12 tasks and 4 VMs</option>
            <option value="own" disabled={!fits}>Experiment builder, {tasks.length} tasks and {vms.length} VMs
              {fits ? '' : ' (too large)'}</option>
          </select></label>
        <label className="field"><span>Generation</span>
          <select value={generation} onChange={e => restart(() => setGeneration(Number(e.target.value)))}>
            {Array.from({length: 30}, (_, i) => <option key={i} value={i + 1}>{i + 1}</option>)}
          </select></label>
        <label className="field"><span>Random seed</span>
          <input type="number" min="0" step="1" value={seed} onChange={e => {
            const value = Number(e.target.value);
            if (Number.isSafeInteger(value) && value >= 0) restart(() => setSeed(value));
          }}/></label>
      </div>
      {lesson && <VmKey lesson={lesson}/>}
      {error && <div className="comparison-notice is-warning" role="alert">{error}</div>}
    </section>

    {shown && <section className="panel" aria-label="Lesson">
      <ol className="lesson-steps">{steps.map((s, i) => <li key={s.title}>
        <button className={i === step ? 'is-current' : i < step ? 'is-done' : ''} title={s.title}
          aria-label={`Step ${i + 1}: ${s.title}`} aria-current={i === step ? 'step' : undefined}
          onClick={() => move(i)}>{i + 1}</button></li>)}</ol>

      <div className="lesson-text" aria-live="polite">
        <span className="muted">Generation {lesson.generation}, step {step + 1} of {steps.length}</span>
        <h3>{shown.title}</h3>
        {shown.text}
      </div>

      <div className="script-toolbar lesson-controls">
        <button className="btn btn-secondary" disabled={step === 0} onClick={() => move(step - 1)}>Back</button>
        {step < last
          ? <button className="btn btn-primary" onClick={() => move(step + 1)}>Next step</button>
          : <button className="btn btn-primary" disabled={generation >= lesson.lastGeneration}
            onClick={() => restart(() => setGeneration(generation + 1))}>Next generation</button>}
        <button className="btn btn-secondary" onClick={play}>{playing ? 'Pause' : 'Play'}</button>
        <label className="lesson-speed">Speed <select value={speed} onChange={e => setSpeed(e.target.value)}>
          {SPEEDS.map(([seconds, name]) => <option key={name} value={seconds}>{name}</option>)}
        </select></label>
      </div>

      <div className="lesson-view" key={`${step}-${childIndex}-${generation}`}>{shown.view}</div>
    </section>}

    {lesson && <section className="panel">
      <details className="fair-tuning">
        <summary>About this lesson</summary>
        <ul className="fair-notes">
          <li>The population has {lesson.population.length} schedules so that it fits on the page. A real experiment
            usually has more, but the steps are the same.</li>
          {workload === EXAMPLE && <li>The example starts with seed {EXAMPLE_SEED}, chosen because it shows every step
            well. With other seeds a generation often brings less progress.</li>}
          <li>The run is repeated step by step with the same random numbers. All {lesson.checkedSchedules} schedules up
            to this generation were compared with the SAMOGA engine and are the same.</li>
          <li>The lesson stops at generation {lesson.lastGeneration}. SAMOGA has two more rules that only act later: it
            stops when {lesson.lastGeneration} generations bring no progress, and it moves tasks that stay on a crowded
            VM for more than 50 generations.</li>
        </ul>
      </details>
    </section>}
  </div>;
}
