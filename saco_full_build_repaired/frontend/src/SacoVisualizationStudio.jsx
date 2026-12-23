import React, { useMemo, useState } from 'react';
import {algorithmName} from './algorithms.js';
import './saco-visualization-studio.css';

const PALETTE = ['#4f7cff', '#18a999', '#ef9b34', '#a579ef', '#ef6d7a', '#27a6ce'];
const ALGOS = ['SHADE', 'FIXED', 'FITNESS_ADAPTIVE'];
const finite = v => typeof v === 'number' && Number.isFinite(v);
const num = v => { const n = Number(v); return Number.isFinite(n) && v !== '' && v != null ? n : null; };
const fmt = (v, digits=3) => finite(v) ? v.toFixed(digits).replace(/\.?0+$/, '') : 'N/A';
const array = v => Array.isArray(v) ? v : [];
const metric = (r, k) => num(r?.metrics?.[k] ?? r?.[k]);
const status = r => String(r?.status ?? '').toUpperCase();
// The names are set in theme.css for dark mode, the values here are the light ones.
const COLORS = {
  paper: 'var(--chart-paper, #ffffff)', ink: 'var(--chart-ink, #334155)', note: 'var(--chart-note, #52617a)',
  line: 'var(--chart-line, #cbd5e1)', axis: 'var(--chart-axis, #94a3b8)', track: 'var(--chart-track, #e2e8f0)',
  box: 'var(--chart-box, #edf2ff)'
};
const ON_COLOR = '#0b1422';
/** A downloaded chart is always light, so it fits in a report. */
const withLightColors = svg => svg.replace(/var\(--chart-[a-z]+, (#[0-9a-f]+)\)/g, '$1');
function exportSvg(id, name) {
  const el = document.getElementById(id);
  if (!el) return;
  const copy = el.cloneNode(true);
  copy.setAttribute('xmlns', 'http://www.w3.org/2000/svg');
  const blob = new Blob([withLightColors(new XMLSerializer().serializeToString(copy))], { type: 'image/svg+xml;charset=utf-8' });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a'); a.href=url; a.download=name; a.click();
  setTimeout(()=>URL.revokeObjectURL(url), 1000);
}
function Panel({title, detail, children, svgId}) {
  return <section className="sv-panel"><header><div><h3>{title}</h3>{detail && <p>{detail}</p>}</div>{svgId && <button type="button" onClick={()=>exportSvg(svgId, `${svgId}.svg`)}>Export SVG</button>}</header>{children}</section>;
}
function Empty({children}) { return <p className="sv-empty">{children}</p>; }
function Axis({x0=120, x1=850, y=50, max=1, ticks=5}) {
  return <g>{Array.from({length:ticks+1},(_,i)=>{const x=x0+(x1-x0)*i/ticks;return <g key={i}><line x1={x} y1={y} x2={x} y2={y+15} stroke={COLORS.axis}/><text x={x} y={y-9} textAnchor="middle" fontSize="12" fill={COLORS.note}>{fmt(max*i/ticks,1)}</text></g>})}</g>;
}
function Gantt({result}) {
  const tasks=array(result?.executionResult?.tasks).filter(t=>finite(num(t.startSeconds)) && finite(num(t.finishSeconds)) && t.vmId != null);
  const groups=[...new Set(tasks.map(t=>String(t.vmId)))].sort();
  const max=Math.max(1,...tasks.map(t=>num(t.finishSeconds)||0));
  const h=85+groups.length*54;
  return <Panel title="Gantt chart" detail="Start and finish of every task" svgId={tasks.length?'saco-gantt':null}>
    {!tasks.length?<Empty>This run has no start and finish times.</Empty>:<div className="sv-scroll"><svg id="saco-gantt" viewBox={`0 0 920 ${h}`} role="img" aria-label="Task execution Gantt chart"><rect width="920" height={h} fill={COLORS.paper}/><Axis x0={130} x1={870} y={38} max={max}/>{groups.map((vm,i)=><g key={vm}><text x="115" y={77+i*54} textAnchor="end" fontSize="14" fill={COLORS.ink}>{vm}</text><line x1="130" y1={87+i*54} x2="870" y2={87+i*54} stroke={COLORS.track}/>{tasks.filter(t=>String(t.vmId)===vm).map((t,j)=>{const x=130+740*(num(t.startSeconds)||0)/max,w=Math.max(2,740*((num(t.finishSeconds)||0)-(num(t.startSeconds)||0))/max);return <g key={`${t.taskId}-${j}`}><rect x={x} y={60+i*54} width={w} height="27" rx="4" fill={PALETTE[i%PALETTE.length]}/><title>{`${t.taskId}: ${t.startSeconds}s → ${t.finishSeconds}s`}</title>{w>36&&<text x={x+6} y={78+i*54} fontSize="11" fill={ON_COLOR}>{String(t.taskId).slice(0,16)}</text>}</g>})}</g>)}<text x="500" y={h-10} textAnchor="middle" fontSize="12" fill={COLORS.note}>Seconds</text></svg></div>}
  </Panel>;
}
function Assignment({result}) {
  const schedule=array(result?.schedule);
  const groups=Object.entries(schedule.reduce((acc,t)=>{const vm=String(t.vmId??`VM ${t.vmIndex??'unknown'}`);(acc[vm]??=[]).push(String(t.taskId));return acc;},{}));
  const h=Math.max(100,groups.reduce((n,[,ts])=>n+Math.max(65,ts.length*29+25),30));
  return <Panel title="Tasks of each VM" detail="Which tasks the algorithm gave to which VM" svgId={groups.length?'saco-assignment':null}>
    {!groups.length?<Empty>This run has no schedule.</Empty>:<div className="sv-scroll"><svg id="saco-assignment" viewBox={`0 0 920 ${h}`} role="img" aria-label="Task VM assignments"><rect width="920" height={h} fill={COLORS.paper}/>{(()=>{let y=12;return groups.map(([vm,ts],i)=>{const start=y;const hh=Math.max(65,ts.length*29+25);y+=hh;return <g key={vm}><rect x="20" y={start+8} width="165" height={hh-20} rx="8" fill={PALETTE[i%PALETTE.length]}/><text x="100" y={start+hh/2+4} textAnchor="middle" fontSize="15" fill={ON_COLOR}>{vm}</text>{ts.map((task,j)=><g key={`${task}-${j}`}><path d={`M 185 ${start+hh/2} L 315 ${start+23+j*29}`} stroke={COLORS.axis} strokeWidth="1.5"/><rect x="315" y={start+9+j*29} width="255" height="25" rx="5" fill={COLORS.box} stroke={COLORS.line}/><text x="326" y={start+26+j*29} fill={COLORS.ink} fontSize="13">{task.slice(0,35)}</text></g>)}</g>})})()}</svg></div>}
  </Panel>;
}
function Utilization({result}) {
  const r=result?.executionResult;
  const fields=[['CPU','reservedCpuUtilization'],['RAM','reservedRamUtilization'],['Storage','reservedStorageUtilization'],['Bandwidth','reservedBandwidthUtilization']];
  const values=fields.map(([label,key])=>({label,value:num(r?.[key])}));
  return <Panel title="Use of the four resources" detail="Average share that was reserved during the run" svgId={values.some(v=>v.value!==null)?'saco-utilization':null}>
    {!values.some(v=>v.value!==null)?<Empty>Not available for this run.</Empty>:<svg id="saco-utilization" viewBox="0 0 920 245" role="img" aria-label="Reserved resource utilization"><rect width="920" height="245" fill={COLORS.paper}/>{values.map((v,i)=><g key={v.label}><text x="20" y={43+i*53} fontSize="15" fill={COLORS.ink}>{v.label}</text><rect x="130" y={24+i*53} width="650" height="26" rx="5" fill={COLORS.track}/><rect x="130" y={24+i*53} width={650*Math.max(0,Math.min(1,v.value??0))} height="26" rx="5" fill={PALETTE[i]}/><text x="800" y={43+i*53} fontSize="14" fill={COLORS.ink}>{v.value===null?'N/A':`${fmt(v.value*100,2)}%`}</text></g>)}<text x="130" y="237" fontSize="12" fill={COLORS.note}>0% to 100% of reserved capacity</text></svg>}
  </Panel>;
}
function Events({result}) {
  const events=array(result?.executionResult?.events).filter(e=>num(e.timeSeconds)!==null);
  const max=Math.max(1,...events.map(e=>num(e.timeSeconds)||0));
  const h=Math.max(110,60+events.length*31);
  return <Panel title="Events" detail="When every task arrives, starts and finishes" svgId={events.length?'saco-events':null}>
    {!events.length?<Empty>This run has no events.</Empty>:<div className="sv-scroll"><svg id="saco-events" viewBox={`0 0 920 ${h}`} role="img" aria-label="Scheduling event timeline"><rect width="920" height={h} fill={COLORS.paper}/><line x1="115" x2="840" y1="20" y2="20" stroke={COLORS.axis}/>{events.map((e,i)=>{const x=115+725*(num(e.timeSeconds)||0)/max,y=48+i*31;return <g key={i}><text x="12" y={y+5} fontSize="12" fill={COLORS.note}>{fmt(num(e.timeSeconds),2)}s</text><line x1="115" x2={x} y1={y} y2={y} stroke={COLORS.line}/><circle cx={x} cy={y} r="6" fill={PALETTE[['ARRIVAL','START','FINISH'].indexOf(e.type)]||COLORS.note}/><text x={Math.min(x+12,710)} y={y+5} fontSize="12" fill={COLORS.ink}>{`${e.type||'EVENT'} · ${e.taskId??''} ${e.vmId??''}`.slice(0,44)}</text></g>})}</svg></div>}
  </Panel>;
}
function Comparison({experiments}) {
  const records=array(experiments).flatMap(e=>{if(Array.isArray(e?.results))return e.results; if(e?.result)return [e.result];return [e];}).map(r=>({algorithm:String(r?.algorithmMode??r?.algorithm??r?.request?.algorithmMode??r?.result?.algorithmMode??'').toUpperCase(),fitness:metric(r,'compositeFitness')??num(r?.fitness),makespan:metric(r,'makespan')})).filter(r=>ALGOS.includes(r.algorithm));
  const groups=ALGOS.map(a=>({algorithm:a,rows:records.filter(r=>r.algorithm===a)}));
  const [choice,setChoice]=useState('fitness');
  const averages=groups.map(g=>{const values=g.rows.map(r=>r[choice]).filter(finite);return {algorithm:g.algorithm,n:values.length,value:values.length?values.reduce((a,b)=>a+b,0)/values.length:null};});
  const max=Math.max(0.001,...averages.map(x=>x.value||0));
  return <Panel title="Algorithm comparison" detail="Means of all saved runs. Only useful if they used the same workload and settings" svgId={averages.some(x=>x.n)?'saco-comparison':null}>
    <label className="sv-select">Metric <select value={choice} onChange={e=>setChoice(e.target.value)}><option value="fitness">Fitness</option><option value="makespan">Makespan (s)</option></select></label>
    {!averages.some(x=>x.n)?<Empty>No saved runs yet.</Empty>:<svg id="saco-comparison" viewBox="0 0 920 260" role="img" aria-label="Algorithm comparison"><rect width="920" height="260" fill={COLORS.paper}/>{averages.map((a,i)=><g key={a.algorithm}><text x="15" y={54+i*68} fontSize="14" fill={COLORS.ink}>{algorithmName(a.algorithm)}</text><rect x="210" y={32+i*68} width={a.value===null?0:580*a.value/max} height="34" rx="5" fill={PALETTE[i]}/><text x="805" y={54+i*68} fontSize="13" fill={COLORS.ink}>{a.value===null?'N/A':`${fmt(a.value,4)} (n=${a.n})`}</text></g>)}</svg>}
  </Panel>;
}
function Convergence({result,experiments}) {
  const candidates=[result?.convergenceHistory,result?.fitnessHistory,result?.convergence,result?.history,...array(experiments).map(e=>e?.convergenceHistory)];
  const raw=candidates.find(Array.isArray)||[];
  const points=raw.map((p,i)=>({x:num(p?.iteration??p?.generation??p?.evaluation??i),y:num(typeof p==='number'?p:p?.bestFitness??p?.fitness??p?.best)})).filter(p=>p.x!==null&&p.y!==null);
  if(!points.length)return <Panel title="Fitness convergence" detail="Best fitness in every generation"><Empty>The backend does not send the fitness of every generation, so there is nothing to draw. Teaching mode shows it for a small run.</Empty></Panel>;
  const x0=Math.min(...points.map(p=>p.x)),x1=Math.max(x0+1,...points.map(p=>p.x));
  const y0=Math.min(...points.map(p=>p.y)),y1=Math.max(y0+0.00001,...points.map(p=>p.y));
  const path=points.map((p,i)=>`${i?'L':'M'} ${80+770*(p.x-x0)/(x1-x0)} ${220-170*(p.y-y0)/(y1-y0)}`).join(' ');
  return <Panel title="Fitness convergence" detail="Iteration-level data supplied by optimizer" svgId="saco-convergence"><svg id="saco-convergence" viewBox="0 0 920 270" role="img" aria-label="Fitness convergence"><rect width="920" height="270" fill={COLORS.paper}/><line x1="80" y1="220" x2="850" y2="220" stroke={COLORS.note}/><line x1="80" y1="40" x2="80" y2="220" stroke={COLORS.note}/><path d={path} fill="none" stroke="#4f7cff" strokeWidth="3"/><text x="465" y="258" fontSize="12" textAnchor="middle" fill={COLORS.note}>Iteration / generation / evaluation</text><text x="85" y="28" fontSize="12" fill={COLORS.note}>Fitness {fmt(y0,3)}–{fmt(y1,3)}</text></svg></Panel>;
}
function Architecture(){return <Panel title="How SACO is built" detail="From this page to the algorithm and back" svgId="saco-architecture"><div className="sv-scroll"><svg id="saco-architecture" viewBox="0 0 920 250" role="img" aria-label="SACO system architecture"><rect width="920" height="250" fill={COLORS.paper}/>{[['This page',25,'#4f7cff'],['Backend',265,'#18a999'],['SAMOGA algorithm',505,'#a579ef'],['Capacity check',745,'#ef9b34']].map(([label,x,color],i)=><g key={label}><rect x={x} y="62" width="150" height="78" rx="9" fill={color}/><text x={x+75} y="108" textAnchor="middle" fontSize="13" fill={ON_COLOR}>{label}</text>{i<3&&<g><line x1={x+153} y1="101" x2={x+231} y2="101" stroke={COLORS.note} strokeWidth="2"/><path d={`M ${x+224} 96 L ${x+232} 101 L ${x+224} 106`} fill="none" stroke={COLORS.note} strokeWidth="2"/></g>}</g>)}<text x="460" y="194" textAnchor="middle" fontSize="14" fill={COLORS.note}>Back come the schedule, the scores and the times of every task</text><text x="460" y="224" textAnchor="middle" fontSize="12" fill={COLORS.note}>Your runs are saved in this browser</text></svg></div></Panel>}
export default function SacoVisualizationStudio({result=null, experiments=[]}) {
  const [active,setActive]=useState('all');
  const charts=useMemo(()=>[
    ['gantt','Gantt',<Gantt result={result}/>],['assignment','Assignments',<Assignment result={result}/>],['resources','Resources',<Utilization result={result}/>],['events','Events',<Events result={result}/>],['comparison','Comparison',<Comparison experiments={experiments}/>],['convergence','Convergence',<Convergence result={result} experiments={experiments}/>],['architecture','How it is built',<Architecture/>]
  ],[result,experiments]);
  return <div className="saco-visualization-studio"><div className="sv-title"><h2>More charts</h2><p>Every chart is drawn from the data of your runs. Export SVG saves a chart for a report.</p></div><div className="sv-tabs" role="group" aria-label="Visualization filter"><button type="button" className={active==='all'?'selected':''} onClick={()=>setActive('all')}>All charts</button>{charts.map(([key,label])=><button key={key} type="button" className={active===key?'selected':''} onClick={()=>setActive(key)}>{label}</button>)}</div><div className="sv-panels">{charts.filter(([key])=>active==='all'||active===key).map(([key,,node])=><React.Fragment key={key}>{node}</React.Fragment>)}</div></div>;
}
