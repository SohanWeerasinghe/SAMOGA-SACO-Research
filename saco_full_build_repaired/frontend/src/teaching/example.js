/** A workload small enough to see every task. The VMs differ in speed and size. */
const task = (id, lengthMI, ramMb, storageMb, bandwidthMbps) =>
  ({id, lengthMI, ramMb, storageMb, bandwidthMbps, cpuCores: 1, cpuRequest: 1, arrivalSeconds: 0});
const vm = (id, mips, ramMb) =>
  ({id, mips, ramMb, cpuCores: 8, storageMb: 100000, bandwidthMbps: 1000});

export const EXAMPLE = {
  tasks: [
    task('T1', 8000, 2048, 4000, 20), task('T2', 2000, 1024, 1000, 50),
    task('T3', 6000, 4096, 2000, 10), task('T4', 4000, 1024, 8000, 40),
    task('T5', 12000, 2048, 3000, 30), task('T6', 3000, 8192, 1000, 10),
    task('T7', 9000, 1024, 6000, 80), task('T8', 5000, 4096, 2000, 20),
    task('T9', 7000, 2048, 5000, 60), task('T10', 1000, 1024, 1000, 10),
    task('T11', 10000, 6144, 7000, 30), task('T12', 4000, 2048, 2000, 20)
  ],
  vms: [vm('Slow VM', 1000, 16384), vm('Medium VM', 2000, 16384),
    vm('Fast VM', 3000, 32768), vm('Fastest VM', 4000, 32768)],
  fixedCr: 0.5,
  fixedMr: 0.05,
  capacityAware: false,
  balanceByVmSize: false,
  weights: {cpu: 0.4, ram: 0.2, storage: 0.15, bandwidth: 0.15, fairness: 0.1}
};

export const MAX_TASKS = 24, MAX_VMS = 8, POPULATION = 10;
/** With this seed every algorithm has a child that shows all the steps in generation 1. */
export const EXAMPLE_SEED = 14;
