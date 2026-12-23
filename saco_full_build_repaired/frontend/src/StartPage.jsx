import {algorithmName} from './algorithms.js';
import {isExample} from './exampleWorkload.js';
import {fmt, PageIntro} from './ui.jsx';

function Choice({title, text, action, onClick, disabled}) {
  return <section className="panel start-choice">
    <h2>{title}</h2>
    <p>{text}</p>
    <button className="btn btn-primary" onClick={onClick} disabled={disabled}>{action}</button>
  </section>;
}

export default function StartPage({hosted, request, result, submitted, busy, onRun, onExample, onOpen}) {
  const {tasks: {length: tasks}, vms: {length: vms}} = request;
  const example = isExample(request);

  return <>
    <PageIntro title="What do you want to do?">
      SACO shares cloud tasks among virtual machines (VMs) and shows how well each algorithm does it.
    </PageIntro>

    {hosted && <div className="comparison-notice is-valid">
      This online version runs on a small shared server, so big experiments are refused and a comparison takes a
      few minutes. For more, <a href="https://github.com/SohanWeerasinghe/SAMOGA-SACO-Research#quick-start"
        target="_blank" rel="noreferrer">run SACO on your own computer</a>.
    </div>}

    <div className="start-choices">
      <Choice title="Learn how it works" action="Start the lesson" onClick={() => onOpen('teaching')}
        text="Follow a genetic algorithm step by step on a small example."/>
      <Choice title="Try one run" action={busy ? 'Running…' : 'Run it now'} onClick={onRun} disabled={busy}
        text={`Let ${algorithmName(request.algorithmMode)} place ${tasks} tasks on ${vms} VMs, and see what every VM does.`}/>
      <Choice title="Compare algorithms" action="Set up a comparison" onClick={() => onOpen('fair')}
        text="Give every algorithm the same chance, and check whether the difference is real or just luck."/>
    </div>

    <section className="panel start-row">
      <div>
        <h2>Your data</h2>
        <p>Loaded now: {example ? 'the example workload' : 'your workload'}, {tasks} tasks and {vms} VMs.</p>
      </div>
      <div className="result-buttons">
        {!example && <button className="btn btn-secondary" disabled={busy} onClick={onExample}>
          Load the example</button>}
        <button className="btn btn-secondary" onClick={() => onOpen('workloads')}>Use a CSV file</button>
        <button className="btn btn-secondary" onClick={() => onOpen('traces')}>Use a real trace</button>
      </div>
    </section>

    {result && <section className="panel start-row">
      <div>
        <h2>Your last run</h2>
        <p>{algorithmName(submitted?.algorithmMode)}, {submitted?.tasks?.length} tasks
          and {submitted?.vms?.length} VMs. Fitness {fmt(result.metrics?.compositeFitness, 4)},
          lower is better.</p>
      </div>
      <button className="btn btn-secondary" onClick={() => onOpen('results')}>Open the result</button>
    </section>}
  </>;
}
