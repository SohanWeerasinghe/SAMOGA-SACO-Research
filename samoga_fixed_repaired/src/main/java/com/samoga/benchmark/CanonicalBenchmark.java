package com.samoga.benchmark;

import com.samoga.encoder.DecimalEncoder;
import com.samoga.engine.MultiResourceObjective;
import com.samoga.engine.SamogaEngine;
import com.samoga.metrics.evaluators.CompositeFitnessMetric;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Small pilot using the actual Java engine. Not a final statistical experiment.
 * Task CSV: lengthMI,ramMb,storageMb,bandwidthMbps (header required).
 * VM CSV: mips (header required). Values are explicit model inputs, not raw traces.
 * CLI: tasks.csv vms.csv output.csv [seed=77] [population=20] [generations=30]
 */
public class CanonicalBenchmark {
    public static int[] greedy(long[] lengths, double[] mips, boolean shortestFirst) {
        Integer[] order = new Integer[lengths.length];
        for (int i=0; i<order.length; i++) order[i]=i;
        if (shortestFirst) Arrays.sort(order, Comparator.comparingLong(t -> lengths[t]));
        double[] finish = new double[mips.length];
        int[] schedule = new int[lengths.length];
        for (int t : order) {
            int best=0;
            for (int v=1; v<mips.length; v++)
                if (finish[v]+(double)lengths[t]/mips[v] < finish[best]+(double)lengths[t]/mips[best]) best=v;
            schedule[t]=best;
            finish[best]+=(double)lengths[t]/mips[best];
        }
        return schedule;
    }

    /** Exact global Min-Min; task then VM index breaks ties deterministically. */
    public static int[] minMin(long[] lengths, double[] mips) {
        boolean[] assigned = new boolean[lengths.length];
        double[] finish = new double[mips.length];
        int[] schedule = new int[lengths.length];
        for (int step=0; step<lengths.length; step++) {
            double earliest=Double.POSITIVE_INFINITY;
            int task=-1, vm=-1;
            for (int t=0; t<lengths.length; t++) if (!assigned[t]) {
                for (int v=0; v<mips.length; v++) {
                    double completion=finish[v]+(double)lengths[t]/mips[v];
                    if (completion < earliest) { earliest=completion; task=t; vm=v; }
                }
            }
            assigned[task]=true; schedule[task]=vm; finish[vm]=earliest;
        }
        return schedule;
    }

    private static List<String[]> csv(Path path, String expectedHeader) throws Exception {
        var lines=Files.readAllLines(path,StandardCharsets.UTF_8);
        if (lines.isEmpty() || !lines.get(0).trim().equals(expectedHeader))
            throw new IllegalArgumentException("Expected header: "+expectedHeader+" in "+path);
        List<String[]> rows=new ArrayList<>();
        for (int i=1; i<lines.size(); i++) if (!lines.get(i).isBlank()) rows.add(lines.get(i).trim().split(",",-1));
        if (rows.isEmpty()) throw new IllegalArgumentException("No data rows in "+path);
        return rows;
    }

    public static void main(String[] args) throws Exception {
        if (args.length<3 || args.length>6) throw new IllegalArgumentException(
                "Usage: tasks.csv vms.csv output.csv [seed] [population] [generations]");
        long seed=args.length>3?Long.parseLong(args[3]):77L;
        int pop=args.length>4?Integer.parseInt(args[4]):20;
        int generations=args.length>5?Integer.parseInt(args[5]):30;
        if (pop<2 || generations<0 || generations==Integer.MAX_VALUE)
            throw new IllegalArgumentException("Population >= 2, generations in [0,2147483646] required");
        var tasks=csv(Path.of(args[0]),"lengthMI,ramMb,storageMb,bandwidthMbps");
        var vms=csv(Path.of(args[1]),"mips");
        int n=tasks.size(), m=vms.size();
        long[] length=new long[n]; double[] ram=new double[n],storage=new double[n],bw=new double[n],mips=new double[m];
        for(int t=0;t<n;t++) {
            var row=tasks.get(t); if(row.length!=4) throw new IllegalArgumentException("Four task columns required");
            length[t]=Long.parseLong(row[0]); ram[t]=Double.parseDouble(row[1]);
            storage[t]=Double.parseDouble(row[2]); bw[t]=Double.parseDouble(row[3]);
        }
        for(int v=0;v<m;v++) {
            if(vms.get(v).length!=1) throw new IllegalArgumentException("One VM column required");
            mips[v]=Double.parseDouble(vms.get(v)[0]);
        }
        var objective=new MultiResourceObjective(n,m).setTaskLength(length).setTaskRamMb(ram)
                .setTaskStorageMb(storage).setTaskBwMbps(bw).setVmMips(mips);
        int[] rr=new int[n]; for(int t=0;t<n;t++)rr[t]=t%m;
        // Validate all arrays before scheduling.
        CompositeFitnessMetric.compute(rr,ram,storage,bw,length,mips,m);
        Map<String,int[]> schedules=new LinkedHashMap<>();
        schedules.put("Round-Robin",rr);
        schedules.put("MCT",greedy(length,mips,false));
        schedules.put("SJF-MCT",greedy(length,mips,true));
        // Exact Min-Min is O(N^2*M); do not silently substitute MCT for large workloads.
        if(n<=2000) schedules.put("Min-Min",minMin(length,mips));
        else System.err.println("Skipped exact Min-Min: pilot limit of 2000 tasks");
        var config=new SamogaEngine.Config(); config.seed=seed; config.populationSize=pop;
        config.maxGenerations=generations; config.convergenceWindow=generations+1; config.verbose=false;
        var engine=new SamogaEngine(n,m,objective,config);
        schedules.put("SAMOGA-Java",engine.optimize().getChromosome());
        List<String> output=new ArrayList<>();
        output.add("algorithm,tasks,vms,optimizerSeed,noiseSeed,population,maxGenerations,fitness,makespanSeconds,normalizedMakespan,ramCV,storageCV,bwCV,taskCountJFI,rsi,noiseLevel,trials");
        for(var entry:schedules.entrySet()) {
            var enc=new DecimalEncoder(n,m); int[] schedule=entry.getValue();
            for(int t=0;t<n;t++)enc.forceAssign(t,schedule[t]);
            var bd=objective.evaluateDetailed(enc); var rsi=objective.stability(enc,.1,30,2024L);
            output.add(String.format(Locale.ROOT,"%s,%d,%d,%d,2024,%d,%d,%.17g,%.17g,%.17g,%.17g,%.17g,%.17g,%.17g,%.17g,0.10,30",
                    entry.getKey(),n,m,seed,pop,generations,bd.composite,bd.makespanSeconds,bd.makespan,
                    bd.ramImbalance,bd.storageImbalance,bd.bwImbalance,1-bd.fairnessPenalty,rsi.rsi));
        }
        Path out=Path.of(args[2]); if(out.toAbsolutePath().getParent()!=null) Files.createDirectories(out.toAbsolutePath().getParent());
        Files.write(out,output,StandardCharsets.UTF_8);
        System.out.println("Wrote pilot comparison: "+out);
    }
}
