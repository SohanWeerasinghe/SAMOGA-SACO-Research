import SacoVisualizationStudio from './SacoVisualizationStudio';
import MultiSeedRunner from './MultiSeedRunner.jsx';
import FairComparison from './FairComparison.jsx';
import YourAlgorithm from './YourAlgorithm.jsx';
import RepeatExperiment from './RepeatExperiment.jsx';
import TeachingMode from './TeachingMode.jsx';
import WeightSliders from './WeightSliders.jsx';
import SaveExperiment from './SaveExperiment.jsx';
import SensitivityView from './SensitivityView.jsx';
import TraceImport from './TraceImport.jsx';
import WorkloadManager, { validateWorkload } from './WorkloadManager.jsx';
import {
  migrateLegacyStorage,
  getExperiments,
  saveExperiment
} from './researchStorage.js';
import { useEffect, useMemo, useState } from 'react';
import { BarChart, Bar, XAxis, YAxis, Tooltip, ResponsiveContainer, CartesianGrid } from 'recharts';
import './research-studio.css';
import './saco-premium-ui.css';

const API = import.meta.env.VITE_API_BASE_URL || '/api/v1';
const defaultRequest = {
  tasks: [
    { id: 't0', cpuRequest: .3, cpuCores: .3, arrivalSeconds: 0, ramMb: 2048, lengthMI: 5000, storageMb: 500, bandwidthMbps: 10 },
    { id: 't1', cpuRequest: .8, cpuCores: .8, arrivalSeconds: 0, ramMb: 8192, lengthMI: 12000, storageMb: 500, bandwidthMbps: 20 }
  ],
  vms: [
    { id: 'vm0', mips: 2000, cpuCores: 2, ramMb: 32768, storageMb: 1000000, bandwidthMbps: 10000 },
    { id: 'vm1', mips: 4000, cpuCores: 2, ramMb: 4096, storageMb: 1000000, bandwidthMbps: 10000 }
  ],
  seed: 77, maxGenerations: 200, populationSize: 40, algorithmMode: 'SHADE', maxEvaluations: 10000,
  fixedCr: .5, fixedMr: .05,
  weights: { cpu: .4, ram: .2, storage: .15, bandwidth: .15, fairness: .1 },
  capacityAware: true, noiseLevel: .1, measureRsi: true, mode: 'async'
};
const weightKeys = ['cpu', 'ram', 'storage', 'bandwidth', 'fairness'];
const taskFields = [ ['cpuCores','CPU cores'], ['ramMb','RAM (MB)'], ['storageMb','Storage (MB)'], ['bandwidthMbps','Bandwidth (Mbps)'], ['lengthMI','Workload (MI)'], ['arrivalSeconds','Arrival (s)'] ];
const vmFields = [ ['mips','MIPS'], ['cpuCores','CPU cores'], ['ramMb','RAM (MB)'], ['storageMb','Storage (MB)'], ['bandwidthMbps','Bandwidth (Mbps)'] ];
const fmt = (v, d=2) => typeof v === 'number' && Number.isFinite(v) ? v.toLocaleString(undefined,{maximumFractionDigits:d}) : '—';
async function api(path, options) {
  const response = await fetch(API + path, options);
  const raw = await response.text();
  let data;
  try { data = raw ? JSON.parse(raw) : null; } catch { data = null; }
  if (!response.ok) throw new Error(data?.message || data?.error || `HTTP ${response.status}: ${raw.slice(0,240)}`);
  if (!data) throw new Error('The API returned an empty response.');
  return data;
}
function Icon({ name, size=19 }) {
  const paths = {
    overview: <><rect x="3" y="3" width="7" height="7" rx="1"/><rect x="14" y="3" width="7" height="7" rx="1"/><rect x="3" y="14" width="7" height="7" rx="1"/><rect x="14" y="14" width="7" height="7" rx="1"/></>,
    flask: <><path d="M9 3h6M10 3v7L4 20a1 1 0 0 0 1 1h14a1 1 0 0 0 1-1l-6-10V3"/><path d="M7 16h10"/></>,
    chart: <><path d="M4 20V10M10 20V4M16 20v-8M22 20H2"/></>,
    settings: <><circle cx="12" cy="12" r="3"/><path d="M12 2v3m0 14v3M2 12h3m14 0h3M4.9 4.9l2.1 2.1m10 10 2.1 2.1m0-14.2L17 7m-10 10-2.1 2.1"/></>,
    play: <path d="m8 5 11 7-11 7z"/>,
    download: <><path d="M12 3v12m-5-5 5 5 5-5M4 17v4h16v-4"/></>,
    plus: <path d="M12 5v14M5 12h14"/>,
    trash: <><path d="M4 7h16M10 7V4h4v3M6 7l1 14h10l1-14"/></>,
    arrow: <path d="m9 18 6-6-6-6"/>,
    check: <path d="m5 12 4 4L19 6"/>,
    sliders: <path d="M4 7h9m4 0h3M4 17h3m4 0h9M13 7a2 2 0 1 0 4 0 2 2 0 1 0-4 0M7 17a2 2 0 1 0 4 0 2 2 0 1 0-4 0"/>,
    book: <path d="M12 6C10 4 6 4 3 5v14c3-1 7-1 9 1 2-2 6-2 9-1V5c-3-1-7-1-9 1Zm0 0v14"/>,
    layers: <><path d="m12 2 9 5-9 5-9-5 9-5ZM3 12l9 5 9-5M3 17l9 5 9-5"/></>,
  };
  return <svg width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">{paths[name] || paths.layers}</svg>;
}
function Metric({ label, value, sub, accent=false }) {
  return <div className={`metric ${accent?'metric-accent':''}`}><div className="metric-label">{label}</div><div className="metric-value">{value}</div><div className="metric-sub">{sub}</div></div>;
}
function Field({ label, value, onChange, min=0, max, step='any', disabled=false }) {
  return <label className="field"><span>{label}</span><input type="number" value={value ?? ''} min={min} max={max} step={step} disabled={disabled} onChange={e => onChange(e.target.value === '' ? null : Number(e.target.value))}/></label>;
}
function Timeline({ execution }) {
  const rows = execution?.tasks?.filter(t => Number.isFinite(t.startSeconds) && Number.isFinite(t.finishSeconds)) || [];
  if (!rows.length) return <div className="empty-mini">No execution timing data available.</div>;
  const end = Math.max(1, ...rows.map(t => t.finishSeconds));
  return <div className="timeline"><div className="timeline-head"><span>Task / VM</span><span>Execution time (seconds)</span></div>{rows.map((t,i) => <div className="timeline-row" key={`${t.taskId}-${i}`}><div className="timeline-name"><b>{t.taskId}</b><small>{t.vmId || 'Unassigned'}</small></div><div className="timeline-track"><div className="timeline-bar" style={{left:`${Math.max(0,t.startSeconds/end)*100}%`,width:`${Math.max(.7,(t.finishSeconds-t.startSeconds)/end*100)}%`}} title={`${t.startSeconds}s – ${t.finishSeconds}s`}/><span className="timeline-end">{fmt(t.finishSeconds)}s</span></div></div>)}<div className="timeline-scale"><span>0s</span><span>{fmt(end/2)}s</span><span>{fmt(end)}s</span></div></div>;
}
function WorkloadTable({ title, description, items, fields, kind, onUpdate, onAdd, onRemove, disabled }) {
  return <section className="panel"><div className="panel-heading"><div><h3>{title} <span className="count">{items.length}</span></h3><p>{description}</p></div><button className="btn btn-secondary btn-small" disabled={disabled} onClick={onAdd}><Icon name="plus" size={15}/> Add {kind}</button></div><div className="table-scroll"><table className="edit-table"><thead><tr><th>ID</th>{fields.map(([key,label])=><th key={key}>{label}</th>)}<th></th></tr></thead><tbody>{items.map((item,index)=><tr key={index}><td><input className="table-id" aria-label={`${kind} ${index} ID`} value={item.id} disabled={disabled} onChange={e=>onUpdate(index,'id',e.target.value)}/></td>{fields.map(([key])=><td key={key}><input type="number" aria-label={`${kind} ${index} ${key}`} value={item[key] ?? ''} disabled={disabled} min="0" step="any" onChange={e=>onUpdate(index,key,e.target.value === '' ? null : Number(e.target.value))}/></td>)}<td><button className="icon-button" aria-label={`Remove ${kind} ${item.id}`} title="Remove" disabled={disabled || items.length===1} onClick={()=>onRemove(index)}><Icon name="trash" size={16}/></button></td></tr>)}</tbody></table></div></section>;
}
export default function SacoConsole() {
  const [page,setPage] = useState('overview');
  const [startComparison,setStartComparison] = useState(false);
  const [request,setRequest] = useState(defaultRequest);
  const [raw,setRaw] = useState(JSON.stringify(defaultRequest,null,2));
  const [advanced,setAdvanced] = useState(false);
  const [jobId,setJobId] = useState(null);
  const [status,setStatus] = useState('READY');
  const [error,setError] = useState('');
  const [busy,setBusy] = useState(false);
  const [result,setResult] = useState(null);
  const [submitted,setSubmitted] = useState(null);
  const [health,setHealth] = useState('checking');
  const [comparisonIds,setComparisonIds] = useState([]);
  const [batchProgress,setBatchProgress] = useState('');
  const [batchRunning,setBatchRunning] = useState(false);
  const [historyFilter,setHistoryFilter] = useState('ALL');
  const [historyNotice,setHistoryNotice] = useState('');

  const [history,setHistory] = useState(() => {
    try {
      const saved = localStorage.getItem('saco.research.history.v1');
      const parsed = saved ? JSON.parse(saved) : [];
      return Array.isArray(parsed) ? parsed : [];
    } catch {
      return [];
    }
  });
  const weightTotal = weightKeys.reduce((s,k)=>s+Number(request.weights?.[k]||0),0);
  const weightValid = Math.abs(weightTotal-1)<1e-8;
  const update = (fn) => { setRequest(prev => { const next=structuredClone(prev); fn(next); setRaw(JSON.stringify(next,null,2)); return next; }); setError(''); };
  const updateField=(key,val)=>update(r=>{r[key]=val;});
  const updateItem=(kind,index,key,val)=>update(r=>{r[kind][index][key]=val; if(kind==='tasks' && key==='cpuCores') r[kind][index].cpuRequest=val;});
  const addItem=(kind)=>update(r=>{const prefix=kind==='tasks'?'t':'vm';const used=new Set(r[kind].map(x=>x.id));let n=0;while(used.has(prefix+n))n++;r[kind].push({...r[kind][0],id:prefix+n});});
  const removeItem=(kind,index)=>update(r=>{if(r[kind].length>1)r[kind].splice(index,1);});
  useEffect(() => {
    let active = true;

    async function loadHistory() {
      try {
        await migrateLegacyStorage();

        const records = await getExperiments();

        if (active) {
          setHistory(
            records.sort((a,b) =>
              new Date(b.at).getTime() -
              new Date(a.at).getTime()
            )
          );
        }
      } catch (error) {
        console.error('IndexedDB initialization failed:', error);
      }
    }

    loadHistory();
    return () => { active = false; };
  }, []);



  useEffect(()=>{let active=true;api('/health').then(()=>active&&setHealth('online')).catch(()=>active&&setHealth('offline'));return()=>{active=false;};},[]);
  useEffect(()=>{if(!jobId)return;let stopped=false,timer;async function poll(){try{const job=await api(`/jobs/${encodeURIComponent(jobId)}`);if(stopped)return;setStatus(job.status||'RUNNING');if(job.status==='COMPLETE'){const completed=await api(`/jobs/${encodeURIComponent(jobId)}/result`);if(stopped)return;if(!completed.metrics||!Array.isArray(completed.schedule))throw new Error('Result missing metrics or schedule.');setResult(completed);const record={jobId,request:submitted,result:completed,at:new Date().toISOString()};
saveExperiment(record).catch(e=>console.error('Experiment persistence failed:',e));
setHistory(h=>[record,...h.filter(x=>x.jobId!==jobId)]);setBusy(false);setPage('results');return;}if(job.status==='FAILED'||job.status==='NOT_FOUND')throw new Error(`Job ${job.status}. Check backend logs.`);timer=setTimeout(poll,1000);}catch(e){if(stopped)return;setError(e.message);setStatus('ERROR');setBusy(false);}}poll();return()=>{stopped=true;clearTimeout(timer);};},[jobId]);
  async function run(){setError('');try{
      const workloadErrors = validateWorkload(request.tasks, request.vms);
      if (workloadErrors.length) {
        throw new Error(workloadErrors[0]);
      }
    if(!weightValid)throw new Error('Objective weights must add up to 1.000.');if(!request.tasks.length||!request.vms.length)throw new Error('At least one task and VM are required.');if(request.tasks.some(t=>!t.id)||request.vms.some(v=>!v.id))throw new Error('Every task and VM needs an ID.');const payload={...request,mode:'async'};setBusy(true);setResult(null);setJobId(null);setStatus('SUBMITTING');setPage('overview');const data=await api('/optimize',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(payload)});if(!data.jobId)throw new Error('No job ID returned.');setSubmitted(payload);setJobId(data.jobId);setStatus(data.status||'QUEUED');}catch(e){setError(e.message);setStatus('ERROR');setBusy(false);}}
  function applyRaw(){try{const parsed=JSON.parse(raw);if(!parsed||!Array.isArray(parsed.tasks)||!Array.isArray(parsed.vms)||!parsed.weights)throw new Error('JSON must contain tasks, vms and weights.');setRequest(parsed);setRaw(JSON.stringify(parsed,null,2));setError('');setAdvanced(false);}catch(e){setError(`Invalid JSON: ${e.message}`);}}
  function exportResult(){if(!result)return;const record={formatVersion:1,exportedAt:new Date().toISOString(),request:submitted,result};const url=URL.createObjectURL(new Blob([JSON.stringify(record,null,2)],{type:'application/json'}));const a=document.createElement('a');a.href=url;a.download=`saco-${result.jobId}.json`;a.click();setTimeout(()=>URL.revokeObjectURL(url),1000);}
  async function runAllAlgorithms() {
    if (busy || batchRunning) return;

    const workloadErrors = validateWorkload(request.tasks, request.vms);
    if (workloadErrors.length) {
      setError(workloadErrors[0]);
      return;
    }

    const algorithms = ['SHADE','FIXED','FITNESS_ADAPTIVE'];
    const snapshot = structuredClone(request);

    if (!weightValid) {
      setError('Objective weights must total 1.000.');
      return;
    }

    if (!snapshot.tasks?.length || !snapshot.vms?.length) {
      setError('Tasks and VMs are required.');
      return;
    }

    if (!Number.isInteger(Number(snapshot.maxEvaluations)) ||
        Number(snapshot.maxEvaluations) <= 0) {
      setError('A positive evaluation budget is required.');
      return;
    }

    const records = [];

    setBatchRunning(true);
    setBusy(true);
    setError('');
    setComparisonIds([]);
    setPage('comparison');

    try {
      for (let i=0; i<algorithms.length; i++) {
        const algorithm = algorithms[i];
        const payload = {
          ...structuredClone(snapshot),
          algorithmMode:algorithm,
          mode:'async'
        };

        setBatchProgress(
          `Running ${i+1}/3: ${algorithm}`
        );

        const submittedJob = await api('/optimize', {
          method:'POST',
          headers:{'Content-Type':'application/json'},
          body:JSON.stringify(payload)
        });

        if (!submittedJob.jobId) {
          throw new Error(`${algorithm}: No job ID returned.`);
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
            throw new Error(`${algorithm}: Job ${job.status}.`);
          }

          await new Promise(resolve=>setTimeout(resolve,1000));
        }

        if (!completed) {
          throw new Error(
            `${algorithm}: Timed out waiting for result. Job ${currentJobId}`
          );
        }

        if (!completed.metrics ||
            !Array.isArray(completed.schedule)) {
          throw new Error(`${algorithm}: Invalid result structure.`);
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
          `Completed ${i+1}/3: ${algorithm}`
        );
      }

      setComparisonIds(records.map(r=>r.jobId));
      setResult(records[records.length-1].result);
      setSubmitted(records[records.length-1].request);
      setStatus('COMPLETE');
      setBatchProgress('All three algorithms completed successfully.');
      setPage('comparison');

    } catch (err) {
      setError(
        `Batch stopped after ${records.length}/3 completed runs. ${err.message}`
      );
      setBatchProgress(
        `Batch interrupted: ${records.length}/3 completed`
      );
      setComparisonIds(records.map(r=>r.jobId));
    } finally {
      setBusy(false);
      setBatchRunning(false);
    }
  }

  function openHistory(record) {
    if (busy) return;
    setResult(record.result);
    setSubmitted(record.request);
    setStatus('COMPLETE');
    setJobId(null);
    setError('');
    setPage('results');
  }

  function downloadRecords(records, filename) {
    const blob = new Blob(
      [JSON.stringify({formatVersion:1, exportedAt:new Date().toISOString(), records},null,2)],
      {type:'application/json'}
    );
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = filename;
    link.click();
    setTimeout(()=>URL.revokeObjectURL(url),1000);
  }

  function comparisonKey(record) {
    const r = record.request || {};
    return JSON.stringify({
      tasks:r.tasks,
      vms:r.vms,
      seed:r.seed,
      populationSize:r.populationSize,
      maxGenerations:r.maxGenerations,
      maxEvaluations:r.maxEvaluations,
      weights:r.weights,
      capacityAware:r.capacityAware,
      balanceByVmSize:!!r.balanceByVmSize,
      noiseLevel:r.noiseLevel,
      measureRsi:r.measureRsi
    });
  }

  const selectedRuns = history.filter(h=>comparisonIds.includes(h.jobId));
  const comparable = selectedRuns.length >= 2 &&
    selectedRuns.every(h=>comparisonKey(h)===comparisonKey(selectedRuns[0]));
  const filteredHistory = history.filter(h=>
    historyFilter==='ALL' || h.request?.algorithmMode===historyFilter
  );

  function applyWorkload(next, destination) {
    if (busy) return;
    const updated = structuredClone(next);
    setRequest(updated);
    setRaw(JSON.stringify(updated,null,2));
    setError('');
    if (destination) setPage(destination);
  }

  const exec=result?.executionResult;
  const resourceData=useMemo(()=>exec?[{name:'CPU',value:exec.reservedCpuUtilization},{name:'RAM',value:exec.reservedRamUtilization},{name:'Storage',value:exec.reservedStorageUtilization},{name:'Bandwidth',value:exec.reservedBandwidthUtilization}].filter(d=>Number.isFinite(d.value)).map(d=>({...d,value:Math.round(d.value*10000)/100})):[],[exec]);
  const nav=[['overview','Overview','overview'],['builder','Experiment builder','flask'],['results','Results & analysis','chart'],['history','Experiment history','chart'],['comparison','Comparison lab','chart'],['workloads','Workload manager','layers'],['traces','Trace import','download'],['multiseed','Multi-seed experiments','chart'],['algorithm','Your algorithm','plus'],['fair','Fair comparison','check'],['sensitivity','Sensitivity view','settings'],['weights','Weight sliders','sliders'],['repeat','Repeat an experiment','play'],['teaching','Teaching mode','book']];
  return <div className="studio">
    <a className="studio-skip" href="#saco-main">Skip to main content</a>
    <aside className="sidebar"><div className="brand"><div className="brand-mark"><Icon name="layers" size={24}/></div><div><strong>SACO<span> / Studio</span></strong><small>RESEARCH WORKSPACE</small></div></div><div className="nav-label">WORKSPACE</div><nav aria-label="Main navigation">{nav.map(([key,label,icon])=><button key={key} className={`nav-item ${page===key?'active':''}`} aria-current={page===key?'page':undefined} onClick={()=>setPage(key)}><Icon name={icon}/>{label}{page===key&&<Icon name="arrow" size={15}/>}</button>)}</nav><div className="sidebar-bottom"><div className="sidebar-status"><span className={`live-dot ${health==='online'?'is-online':''}`}/><div><strong>{health==='online'?'Engine connected':health==='offline'?'Engine offline':'Checking engine'}</strong><small>Spring Boot · Research API</small></div></div><div className="sidebar-foot">SAMOGA–SACO · Research environment<br/>Synthetic sample data by default</div></div></aside>
    <div className="main-area"><header className="topbar"><div className="breadcrumb">Workspace <Icon name="arrow" size={14}/> <b>{nav.find(n=>n[0]===page)?.[1]}</b></div><div className="topbar-right"><span className="environment">LOCAL ENVIRONMENT</span><span className={`status-pill ${busy?'running':result?'complete':''}`}><span className="live-dot"/>{busy?status:result?'Latest run complete':'Ready to run'}</span></div></header>
    <main className="content" id="saco-main" tabIndex="-1">
      {result && <details className="studio-viz-details"><summary>Execution visualizations · 7 interactive diagrams</summary><SacoVisualizationStudio result={result} experiments={history.map(h=>({ ...h.result, algorithmMode:h.request?.algorithmMode }))}/></details>}
      {page==='overview'&&<><div className="page-intro"><div className="eyebrow">RESEARCH WORKSPACE / OVERVIEW</div><h1>Scheduling intelligence, <em>made measurable.</em></h1><p>Design reproducible experiments, execute the SAMOGA optimizer and inspect validated scheduling outcomes.</p><div className="actions"><button className="btn btn-primary" onClick={()=>setPage('builder')}><Icon name="plus" size={17}/> New experiment</button>{result&&<button className="btn btn-secondary" onClick={()=>setPage('results')}>View latest results <Icon name="arrow" size={16}/></button>}</div></div><div className="section-title"><div><h2>Research snapshot</h2><p>{result?'Metrics from your latest completed API result.':'Run an experiment to populate the research metrics.'}</p></div><span className="section-meta">{result?result.jobId:'AWAITING FIRST RUN'}</span></div><div className="metrics-grid"><Metric label="Makespan" value={fmt(result?.metrics?.makespan)+' '+(result?'s':'')} sub="Simulated completion time" accent/><Metric label="Composite fitness" value={fmt(result?.metrics?.compositeFitness,4)} sub="Optimizer objective"/><Metric label="Completed tasks" value={fmt(exec?.completedTasks,0)} sub={exec?`${fmt(exec.rejectedTasks,0)} rejected`:'Execution validation pending'}/><Metric label="Capacity violations" value={fmt(exec?.capacityViolations,0)} sub="Four-resource reservations"/></div><div className="two-col"><section className="panel feature-panel"><div className="panel-heading"><div><div className="eyebrow">QUICK START</div><h3>Configure your next experiment</h3><p>Choose an optimization strategy, set your budget and model the workload.</p></div></div><div className="feature-steps"><div><span>01</span><p>Define tasks and virtual machines</p></div><div><span>02</span><p>Configure algorithm and objective weights</p></div><div><span>03</span><p>Run and inspect verified results</p></div></div><button className="btn btn-primary" onClick={()=>setPage('builder')}>Open experiment builder <Icon name="arrow" size={16}/></button></section><section className="panel"><div className="panel-heading"><div><h3>Latest execution</h3><p>Real task reservation timeline</p></div></div>{exec?<Timeline execution={exec}/>:<div className="empty-state"><div className="empty-symbol"><Icon name="chart" size={27}/></div><h3>No execution data yet</h3><p>Your first completed experiment will appear here.</p></div>}</section></div>{history.length>0&&<section className="panel"><div className="panel-heading"><div><h3>Recent runs</h3><p>Completed runs saved in this browser profile</p></div></div><div className="table-scroll"><table><thead><tr><th>Job ID</th><th>Algorithm</th><th>Makespan</th><th>Fitness</th><th>Status</th></tr></thead><tbody>{history.map(h=><tr key={h.jobId}><td className="mono">{h.jobId}</td><td>{h.request?.algorithmMode}</td><td>{fmt(h.result.metrics?.makespan)} s</td><td>{fmt(h.result.metrics?.compositeFitness,4)}</td><td><span className="success-text">Complete</span></td></tr>)}</tbody></table></div></section>}</>}
      {page==='builder'&&<><div className="page-intro compact"><div className="eyebrow">EXPERIMENTS / CONFIGURATION</div><h1>Experiment builder</h1><p>Build reproducible scheduling experiments with visual controls. Advanced JSON is optional.</p></div><div className="builder-layout"><div className="builder-main"><section className="panel"><div className="panel-heading"><div><h3>Optimization strategy</h3><p>Select the algorithm and configure its execution budget.</p></div><span className="panel-number">01 / 03</span></div><div className="algorithm-options">{[['SHADE','Success-history adaptive'],['FIXED','Fixed parameters'],['FITNESS_ADAPTIVE','Fitness adaptive']].map(([id,desc])=><button key={id} disabled={busy} className={`algorithm-option ${request.algorithmMode===id?'selected':''}`} onClick={()=>updateField('algorithmMode',id)}><span className="option-check">{request.algorithmMode===id&&<Icon name="check" size={13}/>}</span><b>{id}</b><small>{desc}</small></button>)}</div><div className="field-grid"><Field label="Population size" value={request.populationSize} onChange={v=>updateField('populationSize',v)} min={1} step={1} disabled={busy}/><Field label="Max generations" value={request.maxGenerations} onChange={v=>updateField('maxGenerations',v)} min={1} step={1} disabled={busy}/><Field label="Evaluation budget" value={request.maxEvaluations} onChange={v=>updateField('maxEvaluations',v)} step={1} disabled={busy}/><Field label="Random seed" value={request.seed} onChange={v=>updateField('seed',v)} step={1} disabled={busy}/></div><div className="field-grid two"><Field label="Fixed crossover rate (Cr)" value={request.fixedCr} onChange={v=>updateField('fixedCr',v)} max={1} step={.01} disabled={busy}/><Field label="Fixed mutation rate (Mr)" value={request.fixedMr} onChange={v=>updateField('fixedMr',v)} max={1} step={.01} disabled={busy}/></div></section><section className="panel"><div className="panel-heading"><div><h3>Objective weights</h3><p>Weights define the optimizer objective; their sum must equal 1.</p></div><span className="panel-number">02 / 03</span></div><div className="weight-list">{weightKeys.map(k=><div className="weight-row" key={k}><label htmlFor={`weight-${k}`}>{k==='cpu'?'CPU':k.charAt(0).toUpperCase()+k.slice(1)}</label><div className="weight-track"><div style={{width:`${Math.max(0,Math.min(100,(request.weights?.[k]||0)*100))}%`}}/></div><input id={`weight-${k}`} type="number" min="0" max="1" step="0.05" disabled={busy} value={request.weights?.[k]??''} onChange={e=>update(r=>{r.weights[k]=Number(e.target.value);})}/></div>)}</div><div className={`weight-total ${weightValid?'valid':'invalid'}`}><span>{weightValid?'✓ Weights validated':'! Weights must total 1.000'}</span><strong>{fmt(weightTotal,3)} / 1.000</strong></div></section><WorkloadTable title="Tasks" description="Resource demands and workload characteristics" items={request.tasks} fields={taskFields} kind="task" onUpdate={(i,k,v)=>updateItem('tasks',i,k,v)} onAdd={()=>addItem('tasks')} onRemove={i=>removeItem('tasks',i)} disabled={busy}/><WorkloadTable title="Virtual machines" description="Available compute capacity and VM performance" items={request.vms} fields={vmFields} kind="VM" onUpdate={(i,k,v)=>updateItem('vms',i,k,v)} onAdd={()=>addItem('vms')} onRemove={i=>removeItem('vms',i)} disabled={busy}/><section className="panel"><button className="advanced-toggle" onClick={()=>setAdvanced(v=>!v)}><span><Icon name="settings" size={18}/> Advanced JSON editor</span><span>{advanced?'Hide':'Show'}</span></button>{advanced&&<div className="advanced-body"><p>Changes in this editor are applied only after you click Apply JSON.</p><textarea aria-label="Experiment JSON" spellCheck={false} value={raw} disabled={busy} onChange={e=>setRaw(e.target.value)}/><button className="btn btn-secondary" disabled={busy} onClick={applyRaw}>Apply JSON</button></div>}</section></div><aside className="builder-side"><div className="run-panel"><div className="eyebrow">03 / 03 · EXECUTION</div><h3>Ready to run?</h3><p>Review your experiment before submitting it to the research engine.</p><div className="run-detail"><span>Algorithm</span><strong>{request.algorithmMode}</strong></div><div className="run-detail"><span>Tasks / VMs</span><strong>{request.tasks.length} / {request.vms.length}</strong></div><div className="run-detail"><span>Seed</span><strong>{request.seed??'—'}</strong></div><div className="run-detail"><span>Budget</span><strong>{fmt(request.maxEvaluations,0)} evaluations</strong></div><div className="run-detail"><span>Capacity-aware</span><strong>{request.capacityAware?'Enabled':'Disabled'}</strong></div><button className="btn btn-primary run-button" disabled={busy||!weightValid} onClick={run}><Icon name="play" size={17}/>{busy?'Experiment running…':'Run experiment'}</button><small className="run-note">Results are computed by the connected API, not generated in the UI.</small></div></aside></div></>}
      {page==='results'&&<><div className="page-intro compact"><div className="eyebrow">RESEARCH / RESULTS</div><h1>Results & analysis</h1><p>Scheduling outcomes, capacity validation and execution details from the actual optimizer response.</p></div>{!result?<div className="panel empty-state"><div className="empty-symbol"><Icon name="chart" size={30}/></div><h3>No completed experiment</h3><p>Run an experiment to populate this dashboard with measured results.</p><button className="btn btn-primary" onClick={()=>setPage('builder')}>Configure experiment</button></div>:<><div className="result-heading"><div><span className="success-text">● COMPLETED</span><h2 className="mono">{result.jobId}</h2><p>{submitted?.algorithmMode} · Seed {submitted?.seed} · {submitted?.tasks?.length} tasks · {submitted?.vms?.length} VMs</p></div><div className="result-buttons"><SaveExperiment experiment={submitted&&{type:'single',request:submitted}} result={result}/><button className="btn btn-secondary" onClick={exportResult}><Icon name="download" size={17}/> Export full JSON</button></div></div><div className="metrics-grid"><Metric label="Makespan" value={`${fmt(result.metrics?.makespan)} s`} sub="Simulated completion time" accent/><Metric label="Composite fitness" value={fmt(result.metrics?.compositeFitness,4)} sub="Optimizer objective"/><Metric label="Jain fairness index" value={fmt(result.metrics?.jfi,4)} sub="Task-count fairness"/><Metric label="Scheduler runtime" value={`${fmt(result.runtimeMs,0)} ms`} sub="Reported API runtime"/></div><div className="two-col"><section className="panel"><div className="panel-heading"><div><h3>Execution timeline</h3><p>Task start and finish times from reservation validation</p></div></div><Timeline execution={exec}/></section><section className="panel"><div className="panel-heading"><div><h3>Reserved resource utilization</h3><p>Simulated capacity reservations · not hardware telemetry</p></div></div>{resourceData.length?<div className="chart-wrap"><ResponsiveContainer width="100%" height={230}><BarChart data={resourceData} margin={{top:10,right:12,bottom:4,left:-22}}><CartesianGrid stroke="#243044" strokeDasharray="3 5" vertical={false}/><XAxis dataKey="name" tick={{fill:'#9ba9bd',fontSize:11}} axisLine={false} tickLine={false}/><YAxis tick={{fill:'#9ba9bd',fontSize:11}} axisLine={false} tickLine={false} unit="%"/><Tooltip contentStyle={{background:'#111b2a',border:'1px solid #31405a',borderRadius:10,color:'#eef4ff'}} formatter={v=>`${v}%`}/><Bar dataKey="value" fill="#53d5b5" radius={[5,5,0,0]} maxBarSize={44}/></BarChart></ResponsiveContainer></div>:<div className="empty-mini">No reservation utilization values available.</div>}</section></div><section className="panel"><div className="panel-heading"><div><h3>Task assignments & validation</h3><p>Per-task execution status and scheduling decisions</p></div><span className="section-meta">{exec?`${fmt(exec.completedTasks,0)} COMPLETED · ${fmt(exec.capacityViolations,0)} VIOLATIONS`:'NO EXECUTION DATA'}</span></div><div className="table-scroll"><table><thead><tr><th>Task</th><th>Assigned VM</th><th>Status</th><th>Start</th><th>Finish</th><th>Wait</th></tr></thead><tbody>{(exec?.tasks?.length?exec.tasks:result.schedule).map((t,i)=><tr key={i}><td className="mono">{t.taskId}</td><td className="mono">{t.vmId??'—'}</td><td><span className="success-text">{t.status||'Assigned'}</span></td><td>{fmt(t.startSeconds)}{Number.isFinite(t.startSeconds)?'s':''}</td><td>{fmt(t.finishSeconds)}{Number.isFinite(t.finishSeconds)?'s':''}</td><td>{fmt(t.waitingSeconds)}{Number.isFinite(t.waitingSeconds)?'s':''}</td></tr>)}</tbody></table></div></section><div className="metrics-grid secondary-metrics"><Metric label="RAM demand CV" value={fmt(result.metrics?.ramCv,4)} sub="Assigned-demand balance"/><Metric label="Storage demand CV" value={fmt(result.metrics?.storageCv,4)} sub="Assigned-demand balance"/><Metric label="Bandwidth demand CV" value={fmt(result.metrics?.bwCv,4)} sub="Assigned-demand balance"/><Metric label="RSI" value={fmt(result.rsi,4)} sub="Configured runtime perturbations"/></div><section className="panel"><h3>Research interpretation notes</h3><p className="muted">{result.durationAssumption||'No duration model description supplied.'}</p><p className="muted">These metrics describe one completed run. No algorithm superiority, live cluster utilization, or convergence history is inferred.</p><details><summary>Inspect full API response</summary><pre className="response-json">{JSON.stringify(result,null,2)}</pre></details></section></>}</>}
      {page==='history'&&<>
        <div className="page-intro compact">
          <div className="eyebrow">RESEARCH / EXPERIMENT ARCHIVE</div>
          <h1>Experiment history</h1>
          <p>Completed runs saved in this browser. Open results, export records, or select runs for comparison.</p>
        </div>
        <section className="panel">
          <div className="panel-heading">
            <div><h3>Saved experiments <span className="count">{history.length}</span></h3>
              <p>Browser-local storage. Export important records for backup.</p></div>
            <button className="btn btn-secondary btn-small"
              disabled={!history.length}
              onClick={()=>downloadRecords(history,'saco-experiment-history.json')}>
              Export history JSON
            </button>
          </div>
          <div className="history-toolbar">
            <label>Algorithm
              <select value={historyFilter} onChange={e=>setHistoryFilter(e.target.value)}>
                {['ALL','SHADE','FIXED','FITNESS_ADAPTIVE'].map(a=>
                  <option key={a} value={a}>{a}</option>)}
              </select>
            </label>
            <button className="btn btn-primary btn-small"
              disabled={comparisonIds.length<2}
              onClick={()=>setPage('comparison')}>
              Compare selected ({comparisonIds.length})
            </button>
          </div>
          {!filteredHistory.length?
            <div className="empty-state"><h3>No matching saved runs</h3>
              <p>Complete an experiment to add it to your history.</p></div>:
            <div className="table-scroll">
              <table>
                <thead><tr><th>Compare</th><th>Completed</th><th>Algorithm</th>
                  <th>Seed</th><th>Makespan</th><th>Fitness</th><th>Result</th></tr></thead>
                <tbody>{filteredHistory.map((h,i)=>
                  <tr key={h.jobId||i}>
                    <td><input type="checkbox"
                      aria-label={`Select ${h.jobId} for comparison`}
                      checked={comparisonIds.includes(h.jobId)}
                      onChange={e=>setComparisonIds(ids=>e.target.checked?
                        [...new Set([...ids,h.jobId])]:
                        ids.filter(id=>id!==h.jobId))}/></td>
                    <td>{h.at?new Date(h.at).toLocaleString():'—'}</td>
                    <td>{h.request?.algorithmMode||'—'}</td>
                    <td>{h.request?.seed??'—'}</td>
                    <td>{fmt(h.result?.metrics?.makespan)} s</td>
                    <td>{fmt(h.result?.metrics?.compositeFitness,4)}</td>
                    <td><button className="btn btn-secondary btn-small"
                      onClick={()=>openHistory(h)} disabled={busy}>Open</button></td>
                  </tr>)}</tbody>
              </table>
            </div>}
        </section>
      </>}

      {page==='comparison'&&<>
        <div className="page-intro compact">
          <div className="eyebrow">RESEARCH / ALGORITHM COMPARISON</div>
          <h1>Comparison lab</h1>
          <p>Compare measured optimizer results. Matching experimental conditions are required for a fair comparison.</p>
        </div>
        <section className="panel">
          <div className="panel-heading">
            <div><h3>Selected runs <span className="count">{selectedRuns.length}</span></h3>
              <p>Select two or more runs from experiment history.</p></div>
            <button className="btn btn-secondary btn-small"
              onClick={()=>setPage('history')}>Select experiments</button>
          </div>
          <div className="history-toolbar">
            <button
              className="btn btn-primary"
              disabled={busy || batchRunning}
              onClick={runAllAlgorithms}>
              {batchRunning?'Running algorithms…':'Run All 3 Algorithms'}
            </button>
            <span className="muted">
              {batchProgress || 'Uses the current Experiment Builder configuration.'}
            </span>
          </div>
          {selectedRuns.length<2?
            <div className="empty-state">
              <h3>Choose at least two experiments</h3>
              <p>Run each algorithm with the same workload, seed, weights and evaluation budget.</p>
              <button className="btn btn-primary" onClick={()=>setPage('history')}>
                Open history
              </button>
            </div>:
            <>
              <div className={`comparison-notice ${comparable?'is-valid':'is-warning'}`}>
                {comparable?
                  'Matched configuration fields. Results can be compared for this workload and seed.':
                  'Configuration mismatch detected. These runs are shown for inspection only; do not interpret differences as algorithm superiority.'}
              </div>
              <div className="table-scroll">
                <table>
                  <thead><tr><th>Algorithm</th><th>Seed</th><th>Budget</th>
                    <th>Makespan (s)</th><th>Fitness</th><th>Fairness</th>
                    <th>Runtime (ms)</th></tr></thead>
                  <tbody>{selectedRuns.map((h,i)=>
                    <tr key={h.jobId||i}>
                      <td>{h.request?.algorithmMode||'—'}</td>
                      <td>{h.request?.seed??'—'}</td>
                      <td>{h.request?.maxEvaluations??'—'}</td>
                      <td>{fmt(h.result?.metrics?.makespan,4)}</td>
                      <td>{fmt(h.result?.metrics?.compositeFitness,6)}</td>
                      <td>{fmt(h.result?.metrics?.jfi,4)}</td>
                      <td>{fmt(h.result?.runtimeMs,2)}</td>
                    </tr>)}</tbody>
                </table>
              </div>
              <div className="history-toolbar">
                <button className="btn btn-secondary btn-small"
                  onClick={()=>downloadRecords(selectedRuns,'saco-algorithm-comparison.json')}>
                  Export comparison JSON
                </button>
              </div>
              <p className="muted">
                This table contains individual measured runs, not statistical significance
                tests. Repeated seeds and appropriate statistical analysis are needed
                before drawing general conclusions.
              </p>
            </>}
        </section>
      </>}

      {page==='multiseed'&&<MultiSeedRunner request={request} disabled={busy || batchRunning}/>}
      {page==='algorithm'&&<YourAlgorithm request={request} onCompare={()=>{setStartComparison(true);setPage('fair');}} disabled={busy || batchRunning}/>}
      {page==='fair'&&<FairComparison startNow={startComparison} onStarted={()=>setStartComparison(false)} request={request} onApply={applyWorkload} disabled={busy || batchRunning}/>}
      {page==='traces'&&<TraceImport request={request} onApply={applyWorkload} onCompare={()=>{setStartComparison(true);setPage('fair');}} disabled={busy || batchRunning}/>}
      {page==='sensitivity'&&<SensitivityView request={request} disabled={busy || batchRunning}/>}
      {page==='weights'&&<WeightSliders request={request} onApply={applyWorkload} disabled={busy || batchRunning}/>}
      {page==='repeat'&&<RepeatExperiment onApply={applyWorkload} disabled={busy || batchRunning}/>}
      {page==='teaching'&&<TeachingMode request={request}/>}
{page==='workloads'&&
        <WorkloadManager
          request={request}
          onApply={applyWorkload}
          disabled={busy}
        />}

      {error&&<div className="toast-error" role="alert"><b>Action needs attention</b><span>{error}</span><button onClick={()=>setError('')} aria-label="Dismiss error">×</button></div>}
    </main></div>
  </div>;
}
