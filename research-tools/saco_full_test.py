#!/usr/bin/env python3
"""Non-destructive SACO build, source, HTTP and optimization smoke suite."""
import argparse, datetime, json, math, os, pathlib, shutil, subprocess, sys, time, urllib.error, urllib.request

ROOT = pathlib.Path.home() / 'Documents/SAMOGA-SACO-Research/application'
BACK = ROOT / 'saco_full_build_repaired/backend'
FRONT = ROOT / 'saco_full_build_repaired/frontend'
REPORT = ROOT / 'test-reports'
checks = []

def record(name, ok, details=''):
    checks.append({'name':name,'status':'PASS' if ok else 'FAIL','details':str(details)[:1200]})
    print(('PASS' if ok else 'FAIL'), name, ('— '+str(details)[:180]) if details else '', flush=True)

def command(name, argv, cwd, timeout=180):
    try:
        p = subprocess.run(argv,cwd=cwd,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,timeout=timeout)
        record(name,p.returncode==0, '\n'.join(p.stdout.splitlines()[-14:]))
    except Exception as e: record(name,False,e)

def fetch(method, url, payload=None, timeout=30):
    data = json.dumps(payload).encode() if payload is not None else None
    req = urllib.request.Request(url,data=data,method=method,headers={'Content-Type':'application/json'})
    try:
        with urllib.request.urlopen(req,timeout=timeout) as r:
            raw=r.read(); return r.status,json.loads(raw) if raw else {}
    except urllib.error.HTTPError as e:
        raw=e.read()
        try: body=json.loads(raw)
        except Exception: body=raw.decode(errors='replace')[:500]
        return e.code,body

def finite(value):
    return isinstance(value,(int,float)) and not isinstance(value,bool) and math.isfinite(value)

def validate_result(label,result,tasks,vms):
    try:
        assert result.get('status') in ('COMPLETE','COMPLETED'), 'not complete'
        schedule=result['schedule']; assert len(schedule)==len(tasks), 'schedule length'
        assert len({r['taskId'] for r in schedule})==len(tasks), 'duplicate task assignment'
        assert {r['taskId'] for r in schedule}=={r['id'] for r in tasks}, 'missing tasks'
        vmids={v['id'] for v in vms}; assert all(r['vmId'] in vmids for r in schedule), 'unknown VM'
        metrics=result['metrics']; assert finite(metrics['compositeFitness']) and finite(metrics['makespan']), 'nonfinite metrics'
        execution=result['executionResult']; assert execution['capacityViolations']==0, 'capacity violations'
        assert execution['rejectedTasks']==0, 'rejected tasks'
        assert execution['completedTasks']==len(tasks), 'incomplete execution'
        for t in execution['tasks']:
            assert t['status']=='COMPLETE', 'task not complete'
            assert finite(t['startSeconds']) and finite(t['finishSeconds']), 'invalid timing'
            assert t['finishSeconds']>=t['startSeconds']>=t['arrivalSeconds']-1e-8, 'invalid chronology'
        assert abs(execution['lastCompletionSeconds']-metrics['makespan'])<1e-5, 'makespan mismatch'
        record(label,True,'tasks=%s, fitness=%.6f, makespan=%.4f, violations=0'%(len(tasks),metrics['compositeFitness'],metrics['makespan']))
    except Exception as e: record(label,False,e)

def main():
    parser=argparse.ArgumentParser();parser.add_argument('--skip-build',action='store_true');parser.add_argument('--skip-api',action='store_true');args=parser.parse_args()
    if not ROOT.is_dir(): sys.exit('Project not found: '+str(ROOT))
    REPORT.mkdir(exist_ok=True)
    print('SACO comprehensive smoke suite (non-destructive)\nProject:',ROOT,flush=True)
    expected=['SacoConsole.jsx','SacoVisualizationStudio.jsx','saco-premium-ui.css','saco-visualization-studio.css','WorkloadManager.jsx','MultiSeedRunner.jsx','multiSeedEngine.js','researchStorage.js','batchLock.js','sacoApi.js']
    missing=[f for f in expected if not (FRONT/'src'/f).is_file()]
    record('Frontend feature files',not missing, ', '.join(missing) if missing else '10 feature files present')
    for name in ['SacoConsole.jsx','SacoVisualizationStudio.jsx','WorkloadManager.jsx','MultiSeedRunner.jsx']:
        path=FRONT/'src'/name
        if path.is_file():
            content=path.read_text(errors='replace')
            record('Source sanity '+name,'export ' in content and len(content)>200, 'export present, '+str(len(content))+' chars')
    if not args.skip_build:
        mvnw=BACK/'mvnw'; mvn=str(mvnw) if mvnw.exists() and os.access(mvnw,os.X_OK) else shutil.which('mvn')
        if mvn: command('Backend Maven tests',[mvn,'test'],BACK,timeout=240)
        else: record('Backend Maven tests',False,'Maven not installed')
        if shutil.which('npm'): command('Frontend production build',['npm','run','build'],FRONT,timeout=180)
        else: record('Frontend production build',False,'npm not installed')
    if not args.skip_api:
        for label,url in [('Backend health','http://localhost:8081/actuator/health'),('Frontend HTML','http://localhost:3000/')]:
            try:
                with urllib.request.urlopen(url,timeout=6) as r:
                    data=r.read().decode(errors='replace')
                    good=r.status==200 and (('"UP"' in data) if 'health' in label.lower() else ('html' in data.lower()))
                    record(label,good,'HTTP '+str(r.status))
            except Exception as e: record(label,False,e)
        for label,url in [('Frontend API proxy','http://localhost:3000/api/v1/health'),('Cluster state','http://localhost:8081/api/v1/cluster/state'),('Cluster metrics','http://localhost:8081/api/v1/cluster/metrics')]:
            try:
                code,body=fetch('GET',url,timeout=10)
                record(label,code==200,'HTTP '+str(code)+', '+str(body)[:120])
            except Exception as e: record(label,False,e)
        fixture=ROOT/'fixtures/example-request.json'
        if not fixture.is_file(): record('Request fixture',False,'Missing '+str(fixture))
        else:
            base=json.loads(fixture.read_text()); record('Request fixture',bool(base.get('tasks') and base.get('vms')),'tasks='+str(len(base.get('tasks',[]))))
            tasks,vms=base['tasks'],base['vms']
            try:
                payload=dict(base);payload['mode']='sync';payload['algorithmMode']='SHADE'
                code,result=fetch('POST','http://localhost:8081/api/v1/optimize',payload,timeout=50)
                record('Synchronous optimize HTTP',code==200,'HTTP '+str(code))
                if code==200: validate_result('Synchronous execution invariants',result,tasks,vms)
            except Exception as e: record('Synchronous optimize',False,e)
            for algorithm in ['SHADE','FIXED','FITNESS_ADAPTIVE']:
                label='Async '+algorithm
                try:
                    payload=dict(base);payload['mode']='async';payload['algorithmMode']=algorithm;payload['seed']=77;payload['maxEvaluations']=1000
                    code,submitted=fetch('POST','http://localhost:8081/api/v1/optimize',payload,timeout=40)
                    if code!=202 or not submitted.get('jobId'): raise AssertionError('Submit HTTP '+str(code)+': '+str(submitted)[:250])
                    jobid=submitted['jobId'];deadline=time.monotonic()+90
                    while True:
                        code,job=fetch('GET','http://localhost:8081/api/v1/jobs/'+jobid,timeout=20)
                        if code!=200: raise AssertionError('Polling HTTP '+str(code))
                        status=job.get('status')
                        if status in ('COMPLETE','COMPLETED'): break
                        if status in ('FAILED','ERROR','NOT_FOUND'): raise AssertionError('Job status '+str(status))
                        if time.monotonic()>deadline: raise AssertionError('90s job timeout')
                        time.sleep(0.5)
                    code,result=fetch('GET','http://localhost:8081/api/v1/jobs/'+jobid+'/result',timeout=20)
                    if code!=200: raise AssertionError('Result HTTP '+str(code))
                    validate_result(label+' result invariants',result,tasks,vms)
                    record(label+' lifecycle',True,'HTTP 202 -> COMPLETE -> 200, '+jobid)
                except Exception as e: record(label+' lifecycle',False,e)
    try:
        p=subprocess.run(['git','status','--short'],cwd=ROOT,capture_output=True,text=True)
        record('Git status readable',p.returncode==0,p.stdout.strip()[:500])
    except Exception as e: record('Git status readable',False,e)
    stamp=datetime.datetime.now().strftime('%Y%m%d-%H%M%S')
    out=REPORT/('saco-test-'+stamp+'.json')
    out.write_text(json.dumps({'timestamp':datetime.datetime.now().isoformat(),'checks':checks,'passed':sum(c['status']=='PASS' for c in checks),'failed':sum(c['status']=='FAIL' for c in checks)},indent=2)+'\n')
    print('\nSUMMARY:',sum(c['status']=='PASS' for c in checks),'PASS,',sum(c['status']=='FAIL' for c in checks),'FAIL')
    print('REPORT:',out)
    print('Not covered: actual browser clicks, visual accessibility, IndexedDB persistence, WebSocket message delivery, concurrent multi-seed recovery, production deployment.')
    sys.exit(1 if any(c['status']=='FAIL' for c in checks) else 0)

if __name__=='__main__':main()
