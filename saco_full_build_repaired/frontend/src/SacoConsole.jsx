import { useEffect, useState } from "react";

const API = import.meta.env.VITE_API_BASE_URL || "/api/v1";
const initialRequest = {
  tasks: [
    { id: "t0", cpuRequest: 0.3, cpuCores: 0.3, arrivalSeconds: 0, ramMb: 2048, lengthMI: 5000, storageMb: 500, bandwidthMbps: 10 },
    { id: "t1", cpuRequest: 0.8, cpuCores: 0.8, arrivalSeconds: 0, ramMb: 8192, lengthMI: 12000, storageMb: 500, bandwidthMbps: 20 }
  ],
  vms: [
    { id: "vm0", mips: 2000, cpuCores: 2, ramMb: 32768, storageMb: 1000000, bandwidthMbps: 10000 },
    { id: "vm1", mips: 4000, cpuCores: 2, ramMb: 4096, storageMb: 1000000, bandwidthMbps: 10000 }
  ],
  seed: 77, maxGenerations: 200, populationSize: 40,
  capacityAware: true, noiseLevel: 0.1, measureRsi: true, mode: "async"
};

async function readApi(path, options) {
  const response = await fetch(API + path, options);
  const body = await response.text();
  if (!response.ok) throw new Error(`Request failed (${response.status}): ${body.slice(0, 300)}`);
  if (!body) throw new Error("The API returned an empty response.");
  return JSON.parse(body);
}

function number(value, digits = 4) {
  if (typeof value !== "number" || !Number.isFinite(value)) return "Not measured";
  return value.toFixed(digits);
}

export default function SacoConsole() {
  const [input, setInput] = useState(JSON.stringify(initialRequest, null, 2));
  const [jobId, setJobId] = useState(null);
  const [status, setStatus] = useState("Ready");
  const [error, setError] = useState("");
  const [result, setResult] = useState(null);
  const [submitted, setSubmitted] = useState(null);
  const [busy, setBusy] = useState(false);

  async function submit() {
    setError("");
    try {
      const request = JSON.parse(input);
      if (!Array.isArray(request.tasks) || !request.tasks.length ||
          !Array.isArray(request.vms) || !request.vms.length) {
        throw new Error("Provide non-empty tasks and vms arrays.");
      }
      request.mode = "async";
      setBusy(true);
      setResult(null);
      setJobId(null);
      setStatus("Submitting");
      const response = await readApi("/optimize", {
        method: "POST", headers: { "Content-Type": "application/json" },
        body: JSON.stringify(request)
      });
      if (!response.jobId) throw new Error("The API did not return a job ID.");
      setSubmitted(request);
      setJobId(response.jobId);
      setStatus(response.status || "QUEUED");
    } catch (failure) {
      setError(failure.message);
      setStatus("Submission failed");
      setBusy(false);
    }
  }

  useEffect(() => {
    if (!jobId) return;
    let stopped = false;
    let timer;
    async function poll() {
      try {
        const job = await readApi(`/jobs/${encodeURIComponent(jobId)}`);
        if (stopped) return;
        setStatus(job.status);
        if (job.status === "COMPLETE") {
          const completed = await readApi(`/jobs/${encodeURIComponent(jobId)}/result`);
          if (stopped) return;
          if (!completed.metrics || !Array.isArray(completed.schedule)) {
            throw new Error("Completed result is missing metrics or a schedule.");
          }
          setResult(completed);
          setBusy(false);
          return;
        }
        if (job.status === "FAILED" || job.status === "NOT_FOUND") {
          throw new Error(`Job ${job.status}. Check backend logs or restart the experiment.`);
        }
        timer = setTimeout(poll, 1000);
      } catch (failure) {
        if (stopped) return;
        setError(failure.message);
        setStatus("Tracking interrupted");
        setBusy(false);
      }
    }
    poll();
    return () => { stopped = true; clearTimeout(timer); };
  }, [jobId]);

  function download() {
    const record = { formatVersion: 1, exportedAt: new Date().toISOString(), request: submitted, result };
    const url = URL.createObjectURL(new Blob([JSON.stringify(record, null, 2)], { type: "application/json" }));
    const link = document.createElement("a");
    link.href = url;
    link.download = `saco-${result.jobId}.json`;
    link.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  }

  const metrics = result?.metrics;
  const cards = [
    ["Composite fitness", number(metrics?.compositeFitness)],
    ["Makespan (seconds)", number(metrics?.makespan)],
    ["RAM demand CV", number(metrics?.ramCv)],
    ["Storage demand CV", number(metrics?.storageCv)],
    ["Bandwidth demand CV", number(metrics?.bwCv)],
    ["Task-count Jain index", number(metrics?.jfi)],
    ["RSI", number(result?.rsi)],
    ["Scheduler time (ms)", number(result?.runtimeMs, 0)]
  ];

  return <main>
    <header><h1>SACO</h1><p>SAMOGA scheduling and evaluation console</p></header>
    <section>
      <h2>Configure an experiment</h2>
      <p>The initial workload is a synthetic example. Edit the JSON to supply your own tasks and VMs. CPU is specified in cores; RAM in MB; arrivals in seconds. Capacity-aware mode rejects impossible workloads and validates reservations automatically. The seed and workload are included in exported records.</p>
      <textarea aria-label="Experiment JSON" value={input} disabled={busy} onChange={event => setInput(event.target.value)} />
      <button disabled={busy} onClick={submit}>{busy ? "Experiment running…" : "Run SAMOGA"}</button>
      <p role="status">Status: {status}{jobId ? ` · ${jobId}` : ""}</p>
      {error && <p role="alert" className="error">{error}</p>}
    </section>
    <section>
      <h2>Completed optimization results</h2>
      <p>Results below come from the optimization API. Resource CVs measure assigned-demand balance, not execution-time utilization or capacity feasibility. RSI describes the configured runtime perturbations; no deployment threshold is assumed.</p>
      {!result ? <p>No completed result. No demonstration values are shown.</p> : <>
        <div className="cards">{cards.map(([label, value]) => <article key={label}><span>{label}</span><strong>{value}</strong></article>)}</div>
        {submitted?.capacityAware && <>
          <h3>Eligible VMs from declared CPU/RAM</h3>
          <table><thead><tr><th>Task</th><th>Eligible VMs</th></tr></thead><tbody>{submitted.tasks.map(task=><tr key={task.id}><td>{task.id}</td><td>{submitted.vms.filter(vm=>task.cpuCores<=vm.cpuCores && task.ramMb<=vm.ramMb).map(vm=>vm.id).join(", ") || "None"}</td></tr>)}</tbody></table>
        </>}
        <h3>Task assignments</h3>
        <table><thead><tr><th>Task</th><th>VM</th><th>VM index</th></tr></thead><tbody>{result.schedule.map((binding, index) => <tr key={index}><td>{binding.taskId}</td><td>{binding.vmId}</td><td>{binding.vmIndex}</td></tr>)}</tbody></table>
        {result.executionResult && <>
          <h3>Execution reservation validation</h3>
          <p>{result.durationAssumption}</p>
          <div className="cards">{[
            ["Completed", result.executionResult.completedTasks],
            ["Rejected", result.executionResult.rejectedTasks],
            ["Completion time (s)", result.executionResult.lastCompletionSeconds],
            ["Mean wait (s)", result.executionResult.meanWaitingSeconds],
            ["p95 wait (s)", result.executionResult.p95WaitingSeconds],
            ["Maximum wait (s)", result.executionResult.maxWaitingSeconds],
            ["Reserved CPU fraction", result.executionResult.reservedCpuUtilization],
            ["Reserved RAM fraction", result.executionResult.reservedRamUtilization]
          ].map(([label,value])=><article key={label}><span>{label}</span><strong>{number(value)}</strong></article>)}</div>
          <table><thead><tr><th>Task</th><th>VM</th><th>Status / reason</th><th>Start (s)</th><th>Finish (s)</th><th>Wait (s)</th></tr></thead><tbody>{result.executionResult.tasks.map(task=><tr key={task.taskId}><td>{task.taskId}</td><td>{task.vmId || "—"}</td><td>{task.status}: {task.reason}</td><td>{number(task.startSeconds)}</td><td>{number(task.finishSeconds)}</td><td>{number(task.waitingSeconds)}</td></tr>)}</tbody></table>
        </>}
        <button onClick={download}>Export request and result JSON</button>
        <details><summary>Complete API response</summary><pre>{JSON.stringify(result, null, 2)}</pre></details>
      </>}
    </section>
    <section><h2>Available interfaces</h2><p>Cluster telemetry and Kubernetes placement remain separate prototype interfaces. No live utilization, baseline comparison or convergence history is inferred from this optimization result.</p><code>POST /api/v1/optimize · GET /api/v1/jobs/&#123;id&#125; · GET /api/v1/jobs/&#123;id&#125;/result</code></section>
    <style>{`body{margin:0;background:#08090e;color:#e2e8f0;font-family:system-ui}main{max-width:1100px;margin:auto;padding:28px}h1{color:#3dd6f5}section{background:#141820;border:1px solid #293344;border-radius:12px;padding:24px;margin:20px 0}p{line-height:1.6;color:#b1bdcf}textarea{width:100%;height:360px;box-sizing:border-box;background:#0f1117;color:#e2e8f0;padding:16px;border:1px solid #46516a;border-radius:8px;font-family:monospace}button{background:#3dd6f5;color:#08090e;border:0;border-radius:6px;padding:12px 18px;margin:14px 0;cursor:pointer}button:disabled{opacity:.5;cursor:wait}.error{color:#f87171}.cards{display:flex;flex-wrap:wrap;gap:12px}article{background:#0f1117;padding:16px;min-width:160px;border-radius:8px}article span{display:block;color:#b1bdcf}strong{display:block;font-size:24px;margin-top:8px}table{width:100%;border-collapse:collapse}th,td{text-align:left;padding:10px;border-bottom:1px solid #293344}pre,code{white-space:pre-wrap;overflow-wrap:anywhere}details{margin-top:12px}`}</style>
  </main>;
}
