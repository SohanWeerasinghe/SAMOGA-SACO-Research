import com.saco.model.Models.*;
import com.saco.service.SamogaOrchestrationService;
import java.util.*;
public class CapacityAwareChecks {
 static void check(boolean value){if(!value)throw new AssertionError();}
 static OptimizeRequest request(){
  OptimizeRequest q=new OptimizeRequest();q.capacityAware=true;q.measureRsi=false;q.maxGenerations=70;q.populationSize=12;q.seed=77L;
  q.tasks=new ArrayList<>();q.vms=new ArrayList<>();
  for(int i=0;i<2;i++){TaskPayload t=new TaskPayload();t.id="t"+i;t.cpuCores=1.5;t.ramMb=8192;t.storageMb=500;t.bandwidthMbps=10;t.lengthMI=5000;t.cpuRequest=.3;q.tasks.add(t);}
  for(int i=0;i<2;i++){VmPayload v=new VmPayload();v.id="vm"+i;v.cpuCores=2.;v.ramMb=i==0?32768:4096;v.storageMb=100000;v.bandwidthMbps=1000;v.mips=2000;q.vms.add(v);}return q;
 }
 public static void main(String[] args){
  SamogaOrchestrationService s=new SamogaOrchestrationService();
  for(long seed=0;seed<30;seed++){
   OptimizeRequest q=request();q.seed=seed;OptimizeResponse r=s.runSync(q);
   for(TaskBinding task:r.schedule)check(task.vmIndex==0);
   check(r.executionResult.completedTasks==2&&r.executionResult.rejectedTasks==0);
   check(r.executionResult.lastCompletionSeconds==5&&r.executionResult.maxWaitingSeconds==2.5);
  }
  OptimizeRequest q=request();OptimizeResponse a=s.runSync(q),b=s.runSync(q);
  check(a.metrics.compositeFitness==b.metrics.compositeFitness);
  q.tasks.get(0).cpuCores=3.;
  try{s.runSync(q);throw new AssertionError();}catch(IllegalArgumentException expected){check(expected.getMessage().contains("t0"));}
  try{s.submitAsync(q);throw new AssertionError();}catch(IllegalArgumentException expected){}
  q=request();q.tasks.get(0).cpuCores=null;
  try{s.runSync(q);throw new AssertionError();}catch(IllegalArgumentException expected){}
  q=request();for(TaskPayload t:q.tasks)t.cpuCores=.3;
  check(s.runSync(q).executionResult.lastCompletionSeconds==2.5);
  System.out.println("PASS 30 seeded constrained runs; queuing, concurrent reservations, impossible/missing CPU, repeatability");
 }
}
