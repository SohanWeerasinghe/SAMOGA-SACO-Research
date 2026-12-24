import {useEffect, useState} from 'react';
import {ALGORITHMS, algorithmName} from './algorithms.js';
import {api} from './backgroundJob.js';
import CompareAlgorithms from './CompareAlgorithms.jsx';
import {exampleWorkload} from './exampleWorkload.js';
import {FORMULAS} from './formulas.js';
import LatestResult from './LatestResult.jsx';
import RepeatExperiment from './RepeatExperiment.jsx';
import {getExperiments, migrateLegacyStorage, saveExperiment} from './researchStorage.js';
import RunExperiment, {weightsAddUp} from './RunExperiment.jsx';
import SavedRuns from './SavedRuns.jsx';
import SensitivityView from './SensitivityView.jsx';
import StartPage from './StartPage.jsx';
import TeachingMode from './TeachingMode.jsx';
import {useTheme} from './theme.js';
import TraceImport from './TraceImport.jsx';
import {Icon} from './ui.jsx';
import WeightSliders from './WeightSliders.jsx';
import WorkloadManager, {validateWorkload} from './WorkloadManager.jsx';
import YourAlgorithm from './YourAlgorithm.jsx';
import './theme.css';
import './research-studio.css';
import './saco-premium-ui.css';

const MENU = [
  ['', [['start', 'Start here', 'home']]],
  ['Learn', [['teaching', 'Teaching mode', 'book']]],
  ['Set up', [['workloads', 'Workload', 'layers'], ['traces', 'Trace import', 'download'],
    ['algorithm', 'Your algorithm', 'code']]],
  ['Run', [['run', 'Run an experiment', 'play'], ['compare', 'Compare algorithms', 'chart'],
    ['sensitivity', 'Sensitivity view', 'spread'], ['weights', 'Weight sliders', 'sliders']]],
  ['Results', [['results', 'Latest result', 'result'], ['history', 'Saved runs', 'clock'],
    ['repeat', 'Repeat an experiment', 'repeat']]]
];

const WEIGHTS_ERROR = 'The weights must add up to 1. You can change them in Run an experiment.';

/** The settings of the dissertation experiments. */
const startRequest = () => ({
  ...exampleWorkload(),
  seed: 77, maxGenerations: 650, populationSize: 20, algorithmMode: 'SHADE', maxEvaluations: 10000,
  earlyStop: false, fixedCr: 0.5, fixedMr: 0.05,
  weights: {...FORMULAS[0].weights},
  capacityAware: true, balanceByVmSize: true, noiseLevel: 0.1, measureRsi: true, mode: 'async'
});

const asText = value => JSON.stringify(value, null, 2);

function download(content, filename) {
  const url = URL.createObjectURL(new Blob([asText(content)], {type: 'application/json'}));
  const link = document.createElement('a');
  link.href = url;
  link.download = filename;
  link.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

export default function SacoConsole() {
  const [theme, setTheme] = useTheme();
  const [page, setPage] = useState('start');
  const [kind, setKind] = useState('fair');
  const [startComparison, setStartComparison] = useState(false);
  const [request, setRequest] = useState(startRequest);
  const [raw, setRaw] = useState(() => asText(request));
  const [jobId, setJobId] = useState(null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [result, setResult] = useState(null);
  const [submitted, setSubmitted] = useState(null);
  const [health, setHealth] = useState('checking');
  const [hosted, setHosted] = useState(false);
  const [comparisonIds, setComparisonIds] = useState([]);
  const [batchProgress, setBatchProgress] = useState('');
  const [batchRunning, setBatchRunning] = useState(false);
  const [history, setHistory] = useState([]);

  const current = MENU.flatMap(([, items]) => items).find(([key]) => key === page);

  function open(next) {
    if (next === 'fair') setKind('fair');
    setPage(next === 'fair' ? 'compare' : next);
    window.scrollTo(0, 0);
  }

  function compareNow() {
    setStartComparison(true);
    open('fair');
  }

  function applyWorkload(next, destination) {
    if (busy) return;
    const updated = structuredClone(next);
    setRequest(updated);
    setRaw(asText(updated));
    setError('');
    if (destination) open(destination);
  }

  function update(change) {
    const next = structuredClone(request);
    change(next);
    applyWorkload(next);
  }

  useEffect(() => {
    let active = true;

    async function loadHistory() {
      try {
        await migrateLegacyStorage();
        const records = await getExperiments();
        if (active) setHistory(records.sort((a, b) => new Date(b.at) - new Date(a.at)));
      } catch (e) {
        console.error('The saved runs could not be read:', e);
      }
    }

    loadHistory();
    return () => { active = false; };
  }, []);

  useEffect(() => {
    let active = true;
    api('/health').then(info => {
      if (!active) return;
      setHealth('online');
      setHosted(info?.online === 'true');
    }).catch(() => active && setHealth('offline'));
    return () => { active = false; };
  }, []);

  useEffect(() => {
    if (!jobId) return undefined;
    let stopped = false, timer;

    async function poll() {
      try {
        const path = `/jobs/${encodeURIComponent(jobId)}`;
        const job = await api(path);
        if (stopped) return;

        if (job.status === 'COMPLETE') {
          const completed = await api(`${path}/result`);
          if (stopped) return;
          if (!completed.metrics || !Array.isArray(completed.schedule))
            throw new Error('The result is incomplete.');
          const record = {jobId, request: submitted, result: completed, at: new Date().toISOString()};
          saveExperiment(record).catch(e => console.error('The run could not be saved:', e));
          setResult(completed);
          setHistory(h => [record, ...h.filter(x => x.jobId !== jobId)]);
          setBusy(false);
          return;
        }
        if (job.status === 'FAILED' || job.status === 'NOT_FOUND')
          throw new Error('The run failed. The window where you started the app shows why.');
        timer = setTimeout(poll, 500);
      } catch (e) {
        if (stopped) return;
        setError(e.message);
        setBusy(false);
      }
    }

    poll();
    return () => { stopped = true; clearTimeout(timer); };
  }, [jobId]);

  async function run() {
    const problem = validateWorkload(request.tasks, request.vms)[0]
      || (!weightsAddUp(request) && WEIGHTS_ERROR);
    if (problem) {
      setError(problem);
      return;
    }

    const payload = {...request, mode: 'async'};
    setError('');
    setBusy(true);
    setResult(null);
    setJobId(null);
    setSubmitted(payload);
    open('results');

    try {
      const job = await api('/optimize', {
        method: 'POST', headers: {'Content-Type': 'application/json'}, body: JSON.stringify(payload)
      });
      if (!job?.jobId) throw new Error('The backend did not start the run.');
      setJobId(job.jobId);
    } catch (e) {
      setError(e.message);
      setBusy(false);
      open('run');
    }
  }

  function applyRaw() {
    try {
      const parsed = JSON.parse(raw);
      if (!Array.isArray(parsed?.tasks) || !Array.isArray(parsed.vms) || !parsed.weights)
        throw new Error('it must contain tasks, vms and weights.');
      applyWorkload(parsed);
      return true;
    } catch (e) {
      setError(`This text cannot be used: ${e.message}`);
      return false;
    }
  }

  async function runAllAlgorithms() {
    if (busy || batchRunning) return;

    const workloadErrors = validateWorkload(request.tasks, request.vms);
    if (workloadErrors.length) {
      setError(workloadErrors[0]);
      return;
    }

    const snapshot = structuredClone(request);

    if (!weightsAddUp(request)) {
      setError(WEIGHTS_ERROR);
      return;
    }

    if (!snapshot.tasks?.length || !snapshot.vms?.length) {
      setError('At least one task and one VM are needed.');
      return;
    }

    if (!Number.isInteger(Number(snapshot.maxEvaluations)) ||
        Number(snapshot.maxEvaluations) <= 0) {
      setError('The number of evaluations must be a whole number above 0.');
      return;
    }

    const records = [];

    setBatchRunning(true);
    setBusy(true);
    setError('');
    setComparisonIds([]);

    try {
      for (let i=0; i<ALGORITHMS.length; i++) {
        const {id, name: algorithm} = ALGORITHMS[i];
        const payload = {
          ...structuredClone(snapshot),
          algorithmMode:id,
          mode:'async'
        };

        setBatchProgress(
          `Running ${algorithm}, ${i+1} of 3`
        );

        const submittedJob = await api('/optimize', {
          method:'POST',
          headers:{'Content-Type':'application/json'},
          body:JSON.stringify(payload)
        });

        if (!submittedJob.jobId) {
          throw new Error(`${algorithm}: the backend did not start the run.`);
        }

        const currentJobId = submittedJob.jobId;
        const startedAt = Date.now();
        let completed = null;

        while (Date.now()-startedAt < 300000) {
          const job = await api(
            `/jobs/${encodeURIComponent(currentJobId)}`
          );

          if (job.status === 'COMPLETE') {
            completed = await api(
              `/jobs/${encodeURIComponent(currentJobId)}/result`
            );
            break;
          }

          if (job.status === 'FAILED' ||
              job.status === 'NOT_FOUND') {
            throw new Error(`${algorithm}: the run failed. The window where you started the app shows why.`);
          }

          await new Promise(resolve=>setTimeout(resolve,1000));
        }

        if (!completed) {
          throw new Error(
            `${algorithm}: no result after 5 minutes.`
          );
        }

        if (!completed.metrics ||
            !Array.isArray(completed.schedule)) {
          throw new Error(`${algorithm}: the result is incomplete.`);
        }

        const record = {
          jobId:currentJobId,
          request:payload,
          result:completed,
          at:new Date().toISOString()
        };

        records.push(record);

        // Save each completed run immediately.
        await saveExperiment(record);

        setHistory(previous =>
          [record,...previous.filter(h=>h.jobId!==currentJobId)]
        );

        setBatchProgress(
          `${algorithm} is ready, ${i+1} of 3`
        );
      }

      setComparisonIds(records.map(r=>r.jobId));
      setResult(records[records.length-1].result);
      setSubmitted(records[records.length-1].request);
      setBatchProgress('All three are ready.');

    } catch (err) {
      setError(
        `Stopped after ${records.length} of 3 runs. ${err.message}`
      );
      setBatchProgress(
        `${records.length} of 3 runs finished`
      );
      setComparisonIds(records.map(r=>r.jobId));
    } finally {
      setBusy(false);
      setBatchRunning(false);
    }
  }

  function openRun(record) {
    if (busy) return;
    setResult(record.result);
    setSubmitted(record.request);
    setJobId(null);
    setError('');
    open('results');
  }

  const exportRuns = (records, filename) =>
    download({formatVersion: 1, exportedAt: new Date().toISOString(), records}, filename);

  const locked = busy || batchRunning;
  const workload = {request, onApply: applyWorkload, disabled: locked};

  return <div className="studio">
    <a className="studio-skip" href="#saco-main">Skip to main content</a>
    <aside className="sidebar">
      <div className="brand">
        <div className="brand-mark"><Icon name="layers" size={24}/></div>
        <div><strong>SACO</strong><small>Cloud scheduling lab</small></div>
      </div>
      <nav aria-label="Main navigation">{MENU.map(([group, items]) =>
        <div className="nav-group" key={group} role={group ? 'group' : undefined} aria-label={group || undefined}>
          {group && <div className="nav-label" aria-hidden="true">{group}</div>}
          {items.map(([key, label, icon]) => <button key={key}
            className={`nav-item ${page === key ? 'active' : ''}`}
            aria-current={page === key ? 'page' : undefined} onClick={() => open(key)}>
            <Icon name={icon}/>{label}</button>)}
        </div>)}</nav>
      <div className="sidebar-status">
        <span className={`live-dot ${health === 'online' ? 'is-online' : ''}`}/>
        <div><strong>{{online: 'Backend connected', offline: 'Backend not reachable',
          checking: 'Looking for the backend'}[health]}</strong>
          <small>{health === 'offline' ? 'Start the app again' : 'Runs the algorithms'}</small></div>
      </div>
    </aside>

    <div className="main-area">
      <header className="topbar">
        <b>{current[1]}</b>
        <div className="topbar-right">
          <button className="topbar-link" title="Open the Workload page" onClick={() => open('workloads')}>
            Workload: {request.tasks.length} tasks, {request.vms.length} VMs</button>
          {(locked || result) && <button className={`status-pill ${locked ? 'running' : 'complete'}`}
            onClick={() => batchRunning ? (setKind('once'), open('compare')) : open('results')}>
            <span className="live-dot"/>{locked ? 'Running' : 'Result ready'}</button>}
          <button className="theme-switch" onClick={() => setTheme(theme === 'dark' ? 'light' : 'dark')}>
            <Icon name={theme === 'dark' ? 'sun' : 'moon'} size={17}/>
            {theme === 'dark' ? 'Light mode' : 'Dark mode'}</button>
        </div>
      </header>

      <main className="content" id="saco-main" tabIndex="-1">
        {page === 'start' && <StartPage hosted={hosted} request={request} result={result} submitted={submitted} busy={locked}
          onRun={run} onExample={() => applyWorkload({...request, ...exampleWorkload()})} onOpen={open}/>}
        {page === 'teaching' && <TeachingMode request={request}/>}
        {page === 'workloads' && <WorkloadManager {...workload}/>}
        {page === 'traces' && <TraceImport {...workload} onCompare={compareNow}/>}
        {page === 'algorithm' && <YourAlgorithm request={request} onCompare={compareNow} disabled={locked}/>}
        {page === 'run' && <RunExperiment request={request} onUpdate={update} raw={raw} onRaw={setRaw}
          onApplyRaw={applyRaw} onRun={run} busy={locked}/>}
        {page === 'compare' && <CompareAlgorithms kind={kind} onKind={setKind}
          fair={{...workload, startNow: startComparison, onStarted: () => setStartComparison(false)}}
          seeds={{request, disabled: locked}}
          once={{
            runs: history.filter(h => comparisonIds.includes(h.jobId)),
            running: batchRunning, progress: batchProgress, disabled: locked,
            onRun: runAllAlgorithms, onChoose: () => open('history'),
            onExport: () => exportRuns(history.filter(h => comparisonIds.includes(h.jobId)),
              'saco-algorithm-comparison.json')
          }}/>}
        {page === 'sensitivity' && <SensitivityView request={request} disabled={locked}/>}
        {page === 'weights' && <WeightSliders {...workload}/>}
        {page === 'results' && <LatestResult result={result} submitted={submitted}
          running={busy && !batchRunning && `${algorithmName(submitted?.algorithmMode)} is placing ${
            submitted?.tasks.length} tasks on ${submitted?.vms.length} VMs`}
          experiments={history.map(h => ({...h.result, algorithmMode: h.request?.algorithmMode}))}
          onExport={() => download({formatVersion: 1, exportedAt: new Date().toISOString(),
            request: submitted, result}, `saco-${result.jobId}.json`)}
          onSetUp={() => open('run')}/>}
        {page === 'history' && <SavedRuns history={history} selected={comparisonIds} onSelect={setComparisonIds}
          onOpen={openRun} disabled={locked}
          onCompare={() => { setBatchProgress(''); setKind('once'); open('compare'); }}
          onExport={() => exportRuns(history, 'saco-experiment-history.json')}/>}
        {page === 'repeat' && <RepeatExperiment {...workload}/>}

        {error && <div className="toast-error" role="alert"><span>{error}</span>
          <button onClick={() => setError('')} aria-label="Dismiss error">×</button></div>}
      </main>
    </div>
  </div>;
}
