import com.samoga.encoder.DecimalEncoder;
import com.samoga.engine.*;
import com.samoga.metrics.evaluators.*;
import com.samoga.noise.StochasticNoiseInjector;
import java.util.Arrays;
public class RepairChecks {
    static long[] length = {1,2,3,4};
    static double[] ram = {1,2,3,4}, storage={4,1,2,3}, bw={3,4,1,2}, vm={100,200};
    static MultiResourceObjective objective() {
        return new MultiResourceObjective(4,2).setTaskMips(ram).setTaskRamMb(ram)
            .setTaskStorageMb(storage).setTaskBwMbps(bw).setTaskLength(length).setVmMips(vm);
    }
    static void near(double a,double b) { if(Math.abs(a-b)>1e-12) throw new AssertionError(a+" != "+b); }
    static void invalid(Runnable action) { try { action.run(); } catch(IllegalArgumentException expected) { return; } throw new AssertionError("Accepted invalid input"); }
    public static void main(String[] args) throws Exception {
        DecimalEncoder schedule = new DecimalEncoder(4,2); schedule.initRoundRobin();
        var o = objective();
        var bd = CompositeFitnessMetric.computeDetailed(schedule,ram,ram,storage,bw,length,vm,2,.4,.2,.15,.15,.1);
        near(o.evaluate(schedule),bd.composite);
        near(o.evaluateDetailed(schedule).composite,bd.composite);
        near(CompositeFitnessMetric.compute(schedule.getChromosome(),ram,storage,bw,length,vm,2),bd.composite);
        near(bd.normMakespan,1.2); near(bd.makespanSeconds,.04);
        System.out.printf("PASS canonical objective/report/raw agreement: %.12f%n",bd.composite);
        var encoded = RollingStabilityIndex.compute(schedule,ram,ram,storage,bw,length,vm,2,.1,30);
        var raw = RollingStabilityIndex.compute(schedule.getChromosome(),ram,ram,storage,bw,length,vm,2,.1,30);
        if(!Arrays.equals(encoded.trialFitnesses,raw.trialFitnesses)) throw new AssertionError("RSI paths differ");
        if(encoded.stdDevFitnessNoisy<=0) throw new AssertionError("Noise is inert");
        var legacy = new StochasticNoiseInjector(ram,.1).computeRollingStabilityIndex(schedule,o,30);
        near(legacy.rsi,raw.rsi); near(o.evaluate(schedule),bd.composite);
        near(o.stability(schedule,0,30,2024).rsi,1);
        o.setWeights(.1,.2,.3,.2,.2);
        near(o.stability(schedule,0,30,2024).cleanFitness,o.evaluate(schedule));
        System.out.printf("PASS shared RSI paths, active noise, clean-state preservation: RSI=%.12f std=%.12f%n",raw.rsi,raw.stdDevFitnessNoisy);
        var config=new SamogaEngine.Config(); config.populationSize=12; config.maxGenerations=20; config.verbose=false; config.seed=77L;
        var e1=new SamogaEngine(4,2,objective(),config); var e2=new SamogaEngine(4,2,objective(),config);
        var a=e1.optimize(); var b=e2.optimize();
        if(!Arrays.equals(a.getChromosome(),b.getChromosome())) throw new AssertionError("Seed mismatch");
        for(int i=0;i<e1.getHistory().size();i++) near(e1.getHistory().get(i).bestFitness,e2.getHistory().get(i).bestFitness);
        int n=64,m=5; long[] largeLengths=new long[n]; double[] demand=new double[n];
        for(int t=0;t<n;t++){largeLengths[t]=1+t*17;demand[t]=1+t%7;}
        var largeObjective=new MultiResourceObjective(n,m).setTaskLength(largeLengths).setTaskRamMb(demand)
                .setTaskStorageMb(demand).setTaskBwMbps(demand).setVmMips(new double[]{100,150,200,250,300});
        var large1=new SamogaEngine(n,m,largeObjective,config); var large2=new SamogaEngine(n,m,largeObjective,config);
        if(!Arrays.equals(large1.optimize().getChromosome(),large2.optimize().getChromosome())) throw new AssertionError("Large seed mismatch");
        for(int i=0;i<large1.getHistory().size();i++) {
            var h1=large1.getHistory().get(i);var h2=large2.getHistory().get(i);
            near(h1.bestFitness,h2.bestFitness);near(h1.meanFitness,h2.meanFitness);near(h1.cr,h2.cr);near(h1.mr,h2.mr);
        }
        System.out.println("PASS Java seeded chromosomes and complete metric/rate histories on 4- and 64-task fixtures");
        invalid(()->RollingStabilityIndex.compute(schedule,ram,ram,storage,bw,length,vm,2,.1,0));
        invalid(()->o.setWeights(Double.NaN,0,0,0,0));
        invalid(()->o.setWeights(-.1,.2,.3,.3,.3));
        invalid(()->CompositeFitnessMetric.compute(new int[]{2,0,0,0},ram,storage,bw,length,vm,2));
        System.out.println("PASS invalid noise trials, weights and VM assignments rejected");
        if (!Arrays.equals(com.samoga.benchmark.CanonicalBenchmark.greedy(new long[]{10,1},new double[]{1,2},false),new int[]{1,0})) throw new AssertionError("MCT");
        if (!Arrays.equals(com.samoga.benchmark.CanonicalBenchmark.minMin(new long[]{10,1},new double[]{1,2}),new int[]{1,1})) throw new AssertionError("Min-Min");
        System.out.println("PASS true Min-Min distinguished from input-order MCT");
        var temp = java.nio.file.Files.createTempFile("legacy-parser-check", ".csv");
        try {
            java.nio.file.Files.writeString(temp,"0,,1,0,,1,,0,0,.5,.1,.2\n0,,1,1,,0,,-1,0,.5,.1,.2\n\"unclosed quoted row");
            var tasks = new com.samoga.parser.GoogleTraceParser().parseTaskEvents(temp.toString(),1);
            if(tasks.size()!=1 || tasks.get(0).lengthMI!=50000 || tasks.get(0).bwMbps!=100) throw new AssertionError("Trace fixture");
        } finally { java.nio.file.Files.deleteIfExists(temp); }
        System.out.println("PASS streaming parser stops at accepted-task cap, filters events, clamps class");
        System.out.printf("PARITY %.17g %.17g %.17g %.17g %.17g%n",bd.composite,bd.makespanSeconds,bd.ramCV,bd.storageCV,bd.bwCV);
    }
}
