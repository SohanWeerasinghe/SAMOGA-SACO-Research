package com.samoga.broker;

import com.samoga.encoder.DecimalEncoder;
import com.samoga.engine.MultiResourceObjective;
import com.samoga.engine.SamogaEngine;
import com.samoga.noise.StochasticNoiseInjector;

import org.cloudsimplus.brokers.DatacenterBroker;
import org.cloudsimplus.brokers.DatacenterBrokerSimple;
import org.cloudsimplus.cloudlets.Cloudlet;
import org.cloudsimplus.core.CloudSimPlus;
import org.cloudsimplus.vms.Vm;

import java.util.List;

/**
 * SAMOGA Custom DatacenterBroker for CloudSim Plus 8.x.
 *
 * Extends DatacenterBrokerSimple to replace the default round-robin
 * task binding with SAMOGA's genetic algorithm optimization.
 *
 * Usage:
 *   CloudSimPlus sim = new CloudSimPlus();
 *   SamogaBroker broker = new SamogaBroker(sim);
 *   broker.submitVmList(vms);
 *   broker.submitCloudletList(cloudlets);
 *   sim.start();
 */
public class SamogaBroker extends DatacenterBrokerSimple {

    private SamogaEngine.Config engineConfig = new SamogaEngine.Config();
    private boolean             measureRsi   = true;
    private double              noiseLevel   = 0.10;

    private DecimalEncoder      bestSchedule;
    private double              bestFitness;
    private StochasticNoiseInjector.RsiResult rsiResult;

    public SamogaBroker(CloudSimPlus simulation) {
        super(simulation);
    }

    /**
     * Called by CloudSim Plus 8.x when cloudlets need to be mapped to VMs.
     * We override this to inject the SAMOGA schedule before submission.
     */
    @Override
    public DatacenterBroker submitCloudletList(List<? extends Cloudlet> list) {
        super.submitCloudletList(list);
        return this;
    }

    /**
     * Main integration point: called after VMs are created.
     * Runs SAMOGA and binds cloudlets to VMs before simulation proceeds.
     
    @Override
    protected void requestDatacenterToCreateWaitingVms(boolean isFallbackDatacenter) {
        super.requestDatacenterToCreateWaitingVms(isFallbackDatacenter);
    }
*/
    /**
     * Apply SAMOGA scheduling. Call this manually after submitting
     * both VMs and Cloudlets, before calling sim.start().
     *
     * Example:
     *   broker.submitVmList(vms);
     *   broker.submitCloudletList(cloudlets);
     *   broker.applySchedule();   // ← call this
     *   sim.start();
     */
    public void applySchedule() {
        List<Cloudlet> cloudlets = getCloudletWaitingList();
        List<Vm>       vms      = getVmCreatedList();

        if (cloudlets.isEmpty()) {
            System.out.println("[SamogaBroker] No cloudlets to schedule yet.");
            return;
        }
        if (vms.isEmpty()) {
            System.out.println("[SamogaBroker] No VMs created yet — call after sim.start() or use a listener.");
            return;
        }

        runSamogaAndApply(cloudlets, vms);
    }

    private void runSamogaAndApply(List<Cloudlet> cloudlets, List<Vm> vms) {
        int n = cloudlets.size();
        int m = vms.size();

        System.out.printf("[SamogaBroker] Scheduling %d cloudlets on %d VMs%n", n, m);

        double[] mips      = new double[n];
        double[] ramMb     = new double[n];
        double[] storageMb = new double[n];
        double[] bwMbps    = new double[n];
        long[]   lengthMI  = new long[n];

        for (int i = 0; i < n; i++) {
            Cloudlet c   = cloudlets.get(i);
            mips[i]      = c.getUtilizationModelCpu().getUtilization(0) * 1000.0;
            ramMb[i]     = c.getUtilizationModelRam().getUtilization(0) * 512.0;
            storageMb[i] = 1024.0;
            bwMbps[i]    = c.getUtilizationModelBw().getUtilization(0) * 1000.0;
            lengthMI[i]  = c.getLength();
        }

        double[] vmMips      = new double[m];
        double[] vmRamMb     = new double[m];
        double[] vmStorageMb = new double[m];
        double[] vmBwMbps    = new double[m];

        for (int j = 0; j < m; j++) {
            Vm vm          = vms.get(j);
            vmMips[j]      = vm.getMips();
            vmRamMb[j]     = vm.getRam().getCapacity();
            vmStorageMb[j] = vm.getStorage().getCapacity();
            vmBwMbps[j]    = vm.getBw().getCapacity() / 1e6;
        }

        MultiResourceObjective objective = new MultiResourceObjective(n, m)
                .setTaskMips(mips).setTaskRamMb(ramMb)
                .setTaskStorageMb(storageMb).setTaskBwMbps(bwMbps)
                .setTaskLength(lengthMI)
                .setVmMips(vmMips).setVmRamMb(vmRamMb)
                .setVmStorageMb(vmStorageMb).setVmBwMbps(vmBwMbps);

        SamogaEngine engine = new SamogaEngine(n, m, objective, engineConfig);
        bestSchedule  = engine.optimize();
        bestFitness   = engine.getBestFitness();

        if (measureRsi) {
            StochasticNoiseInjector injector = new StochasticNoiseInjector(mips, noiseLevel);
            rsiResult = injector.computeRollingStabilityIndex(bestSchedule, objective, 30);
            System.out.println("[SamogaBroker] " + rsiResult);
        }

        for (int i = 0; i < n; i++) {
            cloudlets.get(i).setVm(vms.get(bestSchedule.getVmForTask(i)));
        }

        System.out.printf("[SamogaBroker] Schedule applied. Best fitness=%.6f%n", bestFitness);
    }

    public SamogaBroker setEngineConfig(SamogaEngine.Config c) { this.engineConfig = c; return this; }
    public SamogaBroker setMeasureRsi(boolean b)               { this.measureRsi = b;   return this; }
    public SamogaBroker setNoiseLevel(double d)                { this.noiseLevel = d;   return this; }

    public DecimalEncoder                    getBestSchedule() { return bestSchedule; }
    public double                            getBestFitness()  { return bestFitness;  }
    public StochasticNoiseInjector.RsiResult getRsiResult()    { return rsiResult;    }
}
