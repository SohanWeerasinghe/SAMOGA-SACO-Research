import com.saco.execution.CapacityEvaluator;
import java.util.*;
public class CapacityChecks {
 static CapacityEvaluator.Task task(String id,double arrival,double duration,double cpu,double ram){var t=new CapacityEvaluator.Task();t.id=id;t.arrivalSeconds=arrival;t.durationSeconds=duration;t.cpuCores=cpu;t.ramMb=ram;t.storageMb=100;t.bandwidthMbps=10;return t;}
 static CapacityEvaluator.Vm vm(String id,double cpu,double ram){var v=new CapacityEvaluator.Vm();v.id=id;v.cpuCores=cpu;v.ramMb=ram;v.storageMb=100000;v.bandwidthMbps=1000;return v;}
 static void ok(boolean value){if(!value)throw new AssertionError();}
 public static void main(String[] args){
  var q=new CapacityEvaluator.Request();q.vms=List.of(vm("v",2,4096));q.tasks=List.of(task("a",0,5,2,2048),task("b",0,3,1,2048),task("c",0,1,3,512));
  var r=CapacityEvaluator.evaluate(q);ok(r.completedTasks==2 && r.rejectedTasks==1);ok(r.tasks.get(0).startSeconds==0 && r.tasks.get(1).startSeconds==5);ok(r.lastCompletionSeconds==8);ok(r.maxWaitingSeconds==5);ok(Math.abs(r.reservedCpuUtilization-.8125)<1e-12);
  q.tasks=List.of(task("a",0,5,1,2048),task("b",0,3,1,2048));r=CapacityEvaluator.evaluate(q);ok(r.tasks.get(1).startSeconds==0);
  q.tasks=List.of(task("a",0,5,1,3000),task("b",1,2,1,2048));r=CapacityEvaluator.evaluate(q);ok(r.tasks.get(1).startSeconds==5 && r.tasks.get(1).waitingSeconds==4);
  q.tasks=List.of(task("a",0,1,3,0));r=CapacityEvaluator.evaluate(q);ok(r.completedTasks==0 && r.rejectedTasks==1 && r.reservedCpuUtilization==0);
  q.tasks=List.of(task("a",5,2,2,4096));r=CapacityEvaluator.evaluate(q);ok(r.tasks.get(0).startSeconds==5 && r.lastCompletionSeconds==7);
  q.tasks.get(0).durationSeconds=Double.NaN;try{CapacityEvaluator.evaluate(q);throw new AssertionError();}catch(IllegalArgumentException expected){}
  Random random=new Random(77);
  for(int run=0;run<200;run++){
   q.vms=List.of(vm("v0",2,4096),vm("v1",4,8192));q.tasks=new ArrayList<>();
   for(int i=0;i<30;i++)q.tasks.add(task("t"+i,random.nextInt(20),1+random.nextInt(10),1+random.nextInt(5),1024*random.nextInt(10)));
   r=CapacityEvaluator.evaluate(q);
   for(var row:r.tasks)if(row.status.equals("COMPLETE")){
    ok(row.startSeconds>=row.arrivalSeconds);ok(row.finishSeconds>row.startSeconds);
    double cpu=0,ram=0;
    for(int i=0;i<r.tasks.size();i++){var other=r.tasks.get(i);if(other.startSeconds!=null && other.vmIndex.equals(row.vmIndex) && other.startSeconds<=row.startSeconds && other.finishSeconds>row.startSeconds){cpu+=q.tasks.get(i).cpuCores;ram+=q.tasks.get(i).ramMb;}}
    ok(cpu<=q.vms.get(row.vmIndex).cpuCores && ram<=q.vms.get(row.vmIndex).ramMb);
   }
   ok(r.completedTasks+r.rejectedTasks==q.tasks.size());ok(r.reservedCpuUtilization<=1 && r.reservedRamUtilization<=1);
  }
  System.out.println("PASS start/wait/reject, concurrency, RAM blocking, delayed arrivals, all-rejected, invalid duration; independent overlap checks on 200 seeded workloads");
 }
}
