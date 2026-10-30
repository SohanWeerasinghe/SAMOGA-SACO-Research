import com.saco.model.Models.*;
import com.saco.service.SamogaOrchestrationService;
import com.samoga.metrics.evaluators.*;
import java.util.*;
public class SacoChecks {
    static void near(double a,double b) { if(Math.abs(a-b)>1e-12) throw new AssertionError(a+" != "+b); }
    public static void main(String[] args) {
        var req=new OptimizeRequest(); req.tasks=new ArrayList<>(); req.vms=new ArrayList<>();
        long[] lengths={1,2,3,4}; double[] ram={1,2,3,4},sto={4,1,2,3},bw={3,4,1,2},vm={100,200};
        for(int i=0;i<4;i++) { var t=new TaskPayload(); t.id="t"+i; t.lengthMI=lengths[i]; t.cpuRequest=10; t.ramMb=ram[i]; t.storageMb=sto[i]; t.bandwidthMbps=bw[i]; req.tasks.add(t); }
        for(int i=0;i<2;i++) { var v=new VmPayload(); v.id="v"+i; v.mips=vm[i]; v.ramMb=128; v.storageMb=1024; v.bandwidthMbps=100; req.vms.add(v); }
        req.maxGenerations=4; req.populationSize=8; req.seed=77L;
        var service=new SamogaOrchestrationService(); var result=service.runSync(req);
        int[] chrom=result.schedule.stream().mapToInt(b->b.vmIndex).toArray();
        var measured=CompositeFitnessMetric.computeDetailed(chrom,ram,sto,bw,lengths,vm,2,null,.4,.2,.15,.15,.1);
        near(result.metrics.compositeFitness,measured.composite); near(result.metrics.makespan,measured.makespanSeconds);
        near(result.metrics.storageCv,measured.storageCV); near(result.metrics.bwCv,measured.bwCV);
        var rsi=RollingStabilityIndex.compute(chrom,ram,ram,sto,bw,lengths,vm,2,.1,30);
        near(result.rsi,rsi.rsi);
        System.out.printf("PASS SACO runSync schedule independently rescored: fitness=%.12f RSI=%.12f%n",result.metrics.compositeFitness,result.rsi);
        req.noiseLevel=0; near(service.runSync(req).rsi,1);
        req.measureRsi=false; if(service.runSync(req).rsi!=null) throw new AssertionError("RSI should be unmeasured");
        System.out.println("PASS SACO honors noiseLevel and measureRsi");
    }
}
