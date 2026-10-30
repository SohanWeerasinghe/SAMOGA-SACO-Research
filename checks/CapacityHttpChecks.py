from pathlib import Path
import subprocess,time,json,urllib.request,urllib.error
root=Path(__file__).resolve().parents[1];q=json.load(open(root/'fixtures/example-request.json'))
with open(root/'checks/capacity-http.log','w') as log:
 proc=subprocess.Popen(['java','-jar',str(root/'saco_full_build_repaired/backend/target/saco-control-plane-1.0.0.jar'),'--server.port=18094'],stdout=log,stderr=subprocess.STDOUT)
 try:
  for i in range(220):
   if proc.poll()!=None:raise RuntimeError((root/'checks/capacity-http.log').read_text())
   try:
    page=urllib.request.urlopen('http://127.0.0.1:18094/capacity-optimize.html',timeout=1).read();break
   except OSError:time.sleep(.2)
  else:raise RuntimeError('startup timed out')
  assert b'Run SAMOGA and validate' in page
  def post(q):return json.load(urllib.request.urlopen(urllib.request.Request('http://127.0.0.1:18094/api/v1/optimize',json.dumps(q).encode(),{'Content-Type':'application/json'}),timeout=30))
  r=post(q);assert r['status']=='COMPLETE';assert next(t for t in r['schedule'] if t['taskId']=='t1')['vmIndex']==0;assert r['executionResult']['completedTasks']==2
  # Independent overlap validation of returned reservation model.
  req=r['executionRequest'];result=r['executionResult'];tasks={t['id']:t for t in req['tasks']}
  for vm in req['vms']:
   rows=[t for t in result['tasks'] if t['vmId']==vm['id'] and t['status']=='COMPLETE']
   for timepoint in sorted({t['startSeconds'] for t in rows}|{t['finishSeconds'] for t in rows}):
    active=[tasks[t['taskId']] for t in rows if t['startSeconds']<=timepoint<t['finishSeconds']]
    assert sum(t['cpuCores'] for t in active)<=vm['cpuCores']+1e-12
    assert sum(t['ramMb'] for t in active)<=vm['ramMb']+1e-12
  (root/'checks/capacity-http-result.json').write_text(json.dumps({'formatVersion':1,'request':q,'result':r},indent=2))
  q['tasks'][0]['cpuCores']=3
  for mode in ['sync','async']:
   q['mode']=mode
   try:post(q);raise AssertionError('accepted infeasible request')
   except urllib.error.HTTPError as e:
    assert e.code==400;assert 't0' in json.load(e)['error']
  print('PASS HTTP page + optimizer + auto-validation + independent overlapping CPU/RAM check + sync/async infeasibility HTTP 400')
 finally:
  proc.terminate()
  try:proc.wait(timeout=5)
  except subprocess.TimeoutExpired:proc.kill();proc.wait()
