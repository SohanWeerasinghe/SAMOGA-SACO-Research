from pathlib import Path
import urllib.request,json,subprocess,time
p=Path(__file__).resolve().parent
jar=p.parent/'saco_full_build_repaired/backend/target/saco-control-plane-1.0.0.jar'
with (p/'boot_startup.log').open('w') as log:
    proc=subprocess.Popen(['java','-jar',str(jar),'--server.port=18081'],stdout=log,stderr=subprocess.STDOUT)
    try:
        url='http://127.0.0.1:18081/api/v1/'
        for attempt in range(100):
            if proc.poll() is not None: raise AssertionError('Backend exited during startup')
            try:
                health=json.loads(urllib.request.urlopen(url+'health',timeout=1).read())
                break
            except Exception:
                time.sleep(.1)
        else: raise AssertionError('Backend health endpoint did not respond')
        assert health['status']=='UP'
        req={'tasks':[{'id':f't{i}','cpuRequest':10,'lengthMI':i+1,'ramMb':i+1,'storageMb':[4,1,2,3][i],'bandwidthMbps':[3,4,1,2][i]} for i in range(4)],'vms':[{'id':'v0','mips':100},{'id':'v1','mips':200}],'mode':'sync','seed':77,'maxGenerations':4,'populationSize':8,'noiseLevel':.1,'measureRsi':True}
        def optimize():
            r=urllib.request.Request(url+'optimize',json.dumps(req).encode(),{'Content-Type':'application/json'})
            return json.loads(urllib.request.urlopen(r,timeout=15).read())
        result=optimize();assert result['status']=='COMPLETE'
        assert abs(result['metrics']['compositeFitness']-.56)<1e-12
        assert abs(result['rsi']-.9705253513648922)<1e-12
        (p/'http_response.json').write_text(json.dumps(result,indent=2))
        req['measureRsi']=False;result=optimize();assert result['rsi'] is None
        print('PASS executable Spring Boot JAR health, seeded sync optimize, calculated metrics/RSI, nullable unmeasured RSI')
    finally:
        proc.terminate()
        try: proc.wait(timeout=5)
        except subprocess.TimeoutExpired: proc.kill();proc.wait()
