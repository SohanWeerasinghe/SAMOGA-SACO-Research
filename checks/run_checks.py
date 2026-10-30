from pathlib import Path
import os,sys,tempfile,subprocess,zipfile,shutil
root=Path(__file__).resolve().parents[1]
checks=root/'checks';sam=root/'samoga_fixed_repaired';saco=root/'saco_full_build_repaired'
def run(*args):subprocess.run([str(a) for a in args],check=True,cwd=root)
with tempfile.TemporaryDirectory(prefix='samoga-checks-') as scratch:
    temp=Path(scratch);classes=temp/'classes';backend=temp/'backend';libs=temp/'spring-libs';libs.mkdir()
    core=sam/'target/samoga-framework-1.0.0.jar'
    boot=saco/'backend/target/saco-control-plane-1.0.0.jar'
    with zipfile.ZipFile(boot) as z:
        for n in z.namelist():
            if n.startswith('BOOT-INF/lib/') and n.endswith('.jar'):(libs/Path(n).name).write_bytes(z.read(n))
    run('java',checks/'BuildCheck.java',sam/'src/main/java',str(sam/'target/libs/*'),classes,checks/'RepairChecks.java')
    run('java','-cp',os.pathsep.join([str(classes),str(sam/'target/libs/*')]),'RepairChecks')
    run('java',checks/'BuildCheck.java',saco/'backend/src/main/java',os.pathsep.join([str(classes),str(libs/'*')]),backend,checks/'SacoChecks.java',checks/'CapacityAwareChecks.java',checks/'CapacityChecks.java')
    run('java','-cp',os.pathsep.join([str(backend),str(classes),str(libs/'*')]),'SacoChecks')
    run('java','-cp',os.pathsep.join([str(backend),str(classes),str(libs/'*')]),'CapacityAwareChecks')
    run('java','-cp',str(backend),'CapacityChecks')
    run(sys.executable,checks/'PythonChecks.py')
    for i in range(2):run('java','-cp',core,'com.samoga.benchmark.CanonicalBenchmark',checks/'pilot-tasks.csv',checks/'pilot-vms.csv',temp/f'pilot-{i}.csv','77','20','30')
    assert (temp/'pilot-0.csv').read_bytes()==(temp/'pilot-1.csv').read_bytes()
    print('PASS packaged core JAR pilot output repeatability')
run(sys.executable,checks/'HttpChecks.py')
run(sys.executable,checks/'CapacityHttpChecks.py')
print('All complete-build checks passed.')
