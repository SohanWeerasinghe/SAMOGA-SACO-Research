"""
Diagnostic Python GA comparison using the canonical five-term objective.
This is not the Java SAMOGA engine: selection, aging and random streams differ.
Input: legacy task_events CSV schema (columns 5, 7, 9, 10, 11), not Google v3.
Bandwidth and execution lengths are derived proxies, not observed trace values.
Use the Java engine for thesis experiments; this script checks metric behavior.
"""
import numpy as np, csv, os, time, random, math, argparse, sys
from datetime import datetime



# ─── CLI ──────────────────────────────────────────────────────────────────────
ap = argparse.ArgumentParser()
ap.add_argument("--trace",  default=os.path.expanduser("~/trace_correct.csv"))
ap.add_argument("--tasks",  type=int, default=50000)
ap.add_argument("--vms",    type=int, default=200)
ap.add_argument("--gen",    type=int, default=500)
ap.add_argument("--pop",    type=int, default=100)
ap.add_argument("--out",    default="comparison_results")
ap.add_argument("--seed", type=int, default=42)
ap.add_argument("--noise-seed", type=int, default=2024)
args = ap.parse_args()
if args.tasks <= 0 or args.vms <= 0 or args.pop < 2 or args.gen < 0:
    ap.error("tasks/vms must be positive, pop >= 2, gen >= 0")
random.seed(args.seed); np.random.seed(args.seed)

N, M = args.tasks, args.vms
os.makedirs(args.out, exist_ok=True)
print(f"\n{'='*60}")
print(f"  SAMOGA vs Baselines  |  Tasks={N:,}  VMs={M}")
print(f"{'='*60}\n")

# ─── Load trace CSV ───────────────────────────────────────────────────────────
print(f"Loading trace: {args.trace}")
task_mips, task_ram, task_len, task_storage, task_bw = [], [], [], [], []

def number(parts, col, default=0.01):
    try:
        value = float(parts[col])
        return value if math.isfinite(value) else default
    except (ValueError, IndexError):
        return default

with open(os.path.expanduser(args.trace), newline="") as f:
    for parts in csv.reader(f):
        if len(task_mips) >= N: break
        if len(parts) < 11 or parts[5].strip() != "0": continue
        cpu = max(0.001, min(1.0, number(parts, 9)))
        mem = max(0.001, min(1.0, number(parts, 10)))
        disk = max(0.001, min(1.0, number(parts, 11)))
        try: sc = max(0, min(3, int(parts[7])))
        except (ValueError, IndexError): sc = 0
        task_mips.append(cpu * 3000.0)
        task_ram.append(mem * 128000.0)
        task_storage.append(disk * 2000000.0)
        task_bw.append([0.01, 0.05, 0.15, 0.30][sc] * 10000.0)
        task_len.append(max(100, int(cpu * 100000)))

N = len(task_mips)
if N == 0: ap.error("No valid SUBMIT events found in legacy task_events CSV")
task_mips = np.array(task_mips)
task_ram = np.array(task_ram)
task_storage = np.array(task_storage)
task_bw = np.array(task_bw)
task_len = np.array(task_len, dtype=float)
print(f"Loaded {N:,} tasks\n")

# ─── VM fleet ─────────────────────────────────────────────────────────────────
rng = np.random.default_rng(99)
r = rng.random(M)
vm_mips = np.where(r<0.5, 1000.0, np.where(r<0.8, 2000.0, 4000.0))

# ─── Objective evaluator ──────────────────────────────────────────────────────
def evaluate(chrom, execution_scales=None):
    vf = np.zeros(M)
    lengths = task_len if execution_scales is None else task_len * execution_scales
    np.add.at(vf, chrom, lengths / vm_mips[chrom])
    mk = float(vf.max())
    ref = float(task_len.sum() / vm_mips.sum()) # fixed clean reference
    def demand_cv(demand):
        load = np.bincount(chrom, weights=demand, minlength=M)
        return float(load.std()/load.mean()) if load.mean() > 0 else 0.0
    cv_ram, cv_storage, cv_bw = map(demand_cv, (task_ram, task_storage, task_bw))
    tpv = np.bincount(chrom, minlength=M).astype(float)
    jfi = float(tpv.sum()**2 / (M*(tpv**2).sum())) if (tpv**2).sum() else 1.0
    fitness = (.40 * (mk/max(ref,1e-9)) + .20*cv_ram + .15*cv_storage
               + .15*cv_bw + .10*(1-jfi))
    return {'fitness': fitness, 'makespan': mk, 'ram_cv': cv_ram,
            'storage_cv': cv_storage, 'bw_cv': cv_bw, 'jfi': jfi,
            'tasks_per_vm_mean': float(tpv.mean()), 'tasks_per_vm_std': float(tpv.std())}

def calc_rsi(chrom, trials=30):
    # Reset for each algorithm: use common duration-noise draws for comparison.
    noise_rng = np.random.default_rng(args.noise_seed)
    fits = [evaluate(chrom, 1 + noise_rng.uniform(-.10, .10, N))['fitness']
            for _ in range(trials)]
    fa = np.array(fits)
    cv = fa.std()/fa.mean() if fa.mean() > 0 else 0
    return float(max(0.0, 1.0-cv))

# ─── Baselines ────────────────────────────────────────────────────────────────
def run_mct():
    """Assign each task to the VM that finishes it earliest."""
    vf=np.zeros(M); ch=np.zeros(N,dtype=int)
    for t in range(N):
        ft=vf+task_len[t]/vm_mips; bv=int(ft.argmin()); ch[t]=bv; vf[bv]=ft[bv]
    return ch

def run_sjf():
    """Shortest Job First — sort tasks by length, assign greedily."""
    order=np.argsort(task_len)          # shortest first
    vf=np.zeros(M); ch=np.zeros(N,dtype=int)
    for t in order:
        ft=vf+task_len[t]/vm_mips; bv=int(ft.argmin()); ch[t]=bv; vf[bv]=ft[bv]
    return ch

def run_roundrobin():
    return np.arange(N,dtype=int) % M

def run_ga(shade=False, gen_callback=None):
    """Standard GA (shade=False) or diagnostic adaptive GA (shade=True)."""
    arch_sz=10; cra=np.full(arch_sz,0.5); mra=np.full(arch_sz,0.05); ptr=0

    def scr():
        mu=cra[random.randint(0,arch_sz-1)]
        return float(np.clip(mu+0.1*np.random.randn(),0.05,0.95))
    def smr():
        mu=mra[random.randint(0,arch_sz-1)]
        return float(np.clip(mu+0.1*math.tan(math.pi*(random.random()-0.5)),0.001,0.30))
    def lm(v,w):
        v,w=np.array(v),np.array(w); d=(w*v).sum()
        return float((w*v*v).sum()/d) if d>0 else 0.5

    pop=[np.random.randint(0,M,N) for _ in range(args.pop)]
    pop[0]=np.arange(N,dtype=int)%M    # seed with round-robin
    fit=np.array([evaluate(c)['fitness'] for c in pop])
    bf=float(fit.min()); bc=pop[int(fit.argmin())].copy()
    conv=[]; cw=[]

    for g in range(args.gen):
        _cr=scr() if shade else 0.5
        _mr=smr() if shade else 0.05
        s_cr,s_mr,deltas=[],[],[]
        elite_n=max(1,args.pop//10)
        si=list(fit.argsort())
        new_pop=[pop[i].copy() for i in si[:elite_n]]
        new_fit=[fit[i]        for i in si[:elite_n]]

        for _ in range(args.pop-elite_n):
            p1,p2=random.sample(range(args.pop),2)
            child=pop[p1].copy()
            if random.random()<_cr:
                mask=np.random.random(N)<0.5; child[mask]=pop[p2][mask]
            mm=np.random.random(N)<_mr
            if mm.any(): child[mm]=np.random.randint(0,M,int(mm.sum()))
            cf=evaluate(child)['fitness']; pf=fit[p1]
            if cf<pf:
                if shade: s_cr.append(_cr); s_mr.append(_mr); deltas.append(pf-cf)
                new_pop.append(child); new_fit.append(cf)
            else:
                new_pop.append(pop[p1].copy()); new_fit.append(pf)

        pop=new_pop; fit=np.array(new_fit)
        if shade and deltas:
            cra[ptr]=np.clip(lm(s_cr,deltas),0.05,0.95)
            mra[ptr]=np.clip(lm(s_mr,deltas),0.001,0.30); ptr=(ptr+1)%arch_sz

        cur=float(fit.min())
        if cur<bf: bf=cur; bc=pop[int(fit.argmin())].copy()
        conv.append({'gen':g,'fitness':bf,'cr':float(cra.mean()),'mr':float(mra.mean())})
        cw.append(bf)
        if len(cw)>30: cw.pop(0)
        if len(cw)==30 and max(cw)-min(cw)<1e-6:
            print(f"    Convergence at gen {g}"); break
        if g%50==0: print(f"    Gen {g:4d} | F={bf:.6f} | CR={cra.mean():.3f} | MR={mra.mean():.4f}")

    return bc, conv, float(cra.mean()), float(mra.mean())

# ─── Run all algorithms ───────────────────────────────────────────────────────
results = {}
all_conv = {}

algorithms = [
    ("MCT",     run_mct,    False),
    ("SJF",         run_sjf,       False),
    ("Round-Robin", run_roundrobin,False),
    ("Python-Fixed-GA", None,          False),
    ("Python-Adaptive-GA",      None,          True),
]

for name, func, is_shade in algorithms:
    print(f"\n{'─'*50}")
    print(f"  Running: {name}")
    print(f"{'─'*50}")
    t0=time.time()

    if func is not None:             # greedy baselines
        chrom=func()
        conv=[]
    else:                            # GA variants
        chrom,conv,fcr,fmr=run_ga(shade=is_shade)

    met=evaluate(chrom)
    rsi=calc_rsi(chrom)
    elapsed=round(time.time()-t0,2)

    results[name]={
        'algorithm':    name,
        'fitness':      round(met['fitness'],6),
        'makespan_s':   round(met['makespan'],4),
        'ram_cv':       round(met['ram_cv'],4),
        'jfi':          round(met['jfi'],4),
        'storage_cv':   met['storage_cv'],
        'bw_cv':        met['bw_cv'],
        'seed':         args.seed,
        'noise_seed':   args.noise_seed,
        'rsi':          rsi,
        'runtime_s':    elapsed,
        'convergence_gen': len(conv) if conv else 0,
    }
    if conv: all_conv[name]=conv

    print(f"  ✓ Fitness={met['fitness']:.6f}  Makespan={met['makespan']:.2f}s  "
          f"RAM-CV={met['ram_cv']:.4f}  JFI={met['jfi']:.4f}  RSI={rsi}  [{elapsed}s]")

# ─── Print comparison table ───────────────────────────────────────────────────
print(f"\n\n{'='*80}")
print(f"  RESULTS TABLE  (Tasks={N:,}  VMs={M}  legacy task_events input; derived resource proxies)")
print(f"{'='*80}")
print(f"{'Algorithm':<15} {'Fitness':>10} {'Makespan':>10} {'RAM-CV':>8} {'JFI':>8} {'RSI':>8} {'Time(s)':>9}")
print(f"{'-'*70}")
for name,r in results.items():
    marker=" ◄ LOWEST SCORE" if r["fitness"] == min(x["fitness"] for x in results.values()) else ""
    print(f"{name:<15} {r['fitness']:>10.6f} {r['makespan_s']:>10.4f} "
          f"{r['ram_cv']:>8.4f} {r['jfi']:>8.4f} {r['rsi']:>8.4f} {r['runtime_s']:>9}{marker}")

# SAMOGA improvement over each baseline
sam=results['Python-Adaptive-GA']['fitness']
print(f"\n  Diagnostic adaptive Python GA differences from baselines:")
for name,r in results.items():
    if name=='Python-Adaptive-GA': continue
    improv=(r['fitness']-sam)/r['fitness']*100
    print(f"    vs {name:<15}: {improv:+.2f}% fitness improvement")

# ─── Write CSVs ───────────────────────────────────────────────────────────────
ts=datetime.now().strftime("%Y%m%d_%H%M%S")

# Main results table
with open(f"{args.out}/comparison_{ts}.csv","w",newline='') as f:
    w=csv.DictWriter(f,fieldnames=list(next(iter(results.values())).keys()))
    w.writeheader(); w.writerows(results.values())
print(f"\n✓ {args.out}/comparison_{ts}.csv")

# Convergence data (GA algorithms only)
max_g=max((len(v) for v in all_conv.values()),default=0)
if max_g>0:
    with open(f"{args.out}/convergence_{ts}.csv","w",newline='') as f:
        w=csv.writer(f); w.writerow(['generation','Python_fixed_fitness','Python_adaptive_fitness'])
        sg=all_conv.get('Python-Fixed-GA',[])
        sa=all_conv.get('Python-Adaptive-GA',[])
        for i in range(max_g):
            sv=sa[i]['fitness'] if i<len(sa) else sa[-1]['fitness']
            gv=sg[i]['fitness'] if i<len(sg) else (sg[-1]['fitness'] if sg else sv)
            w.writerow([i,gv,sv])
    print(f"✓ {args.out}/convergence_{ts}.csv")

print(f"\n✓ Done. Run next:")
print(f"  python scripts/visualize.py {args.out}/")
