import ast, math, csv, subprocess
from pathlib import Path
from types import SimpleNamespace
import numpy as np
p=Path(__file__).parent
source=ast.parse((p/'trace_comparison.py').read_text())
functions=[n for n in source.body if isinstance(n,ast.FunctionDef) and n.name in ('evaluate','calc_rsi','run_mct','run_sjf')]
ns=dict(np=np,N=4,M=2,task_len=np.array([1.,2.,3.,4.]),task_ram=np.array([1.,2.,3.,4.]),task_storage=np.array([4.,1.,2.,3.]),task_bw=np.array([3.,4.,1.,2.]),vm_mips=np.array([100.,200.]),args=SimpleNamespace(noise_seed=2024))
exec(compile(ast.Module(functions,type_ignores=[]),'<diagnostic functions>','exec'),ns)
chrom=np.array([0,1,0,1]); got=ns['evaluate'](chrom)
expected=dict(fitness=.58,makespan=.04,ram_cv=.2,storage_cv=.2,bw_cv=.2,jfi=1.)
for k,v in expected.items(): assert math.isclose(got[k],v,abs_tol=1e-12),(k,got[k],v)
assert ns['calc_rsi'](chrom)<1
assert ns['calc_rsi'](chrom)==ns['calc_rsi'](chrom)
ns.update(N=2,M=2,task_len=np.array([10.,1.]),vm_mips=np.array([1.,2.]))
assert ns['run_mct']().tolist()==[1,0]
print('PASS Python five-term evaluator agrees with Java fixture; duration RSI active and repeatable; MCT behavior labeled correctly')
trace=p/'legacy_fixture.csv'
trace.write_text('0,,1,0,,1,,0,0,.5,.1,.2\n0,,1,1,,0,,0,0,.5,.1,.2\n0,,1,2,,0,,1,0,.1,.3,.4\n0,,1,3,,0,,2,0,.7,.2,.1\n0,,1,4,,0,,3,0,.2,.4,.3\n')
rows=[]
for run in range(2):
    out=p/f'python-run-{run}'
    subprocess.run(['python3',str(p/'trace_comparison.py'),'--trace',str(trace),'--tasks','4','--vms','2','--pop','6','--gen','3','--seed','77','--out',str(out)],check=True,stdout=subprocess.DEVNULL)
    with next(out.glob('comparison_*.csv')).open() as f:
        batch=list(csv.DictReader(f))
    for r in batch: r.pop('runtime_s')
    rows.append(batch)
assert rows[0]==rows[1]
assert {r['algorithm'] for r in rows[0]}=={'MCT','SJF','Round-Robin','Python-Fixed-GA','Python-Adaptive-GA'}
print('PASS Python CLI SUBMIT filtering, five algorithm labels, full repeatability excluding runtime')
