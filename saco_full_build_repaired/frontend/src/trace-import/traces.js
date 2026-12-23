// The cluster traces that can be imported, and where each resource comes from.

export const TRACES = {
  alibaba: {
    name: 'Alibaba 2018',
    file: 'batch_task.csv or batch_task.tar.gz',
    page: 'https://github.com/alibaba/clusterdata/blob/master/cluster-trace-v2018/trace_2018.md',
    task: 'A finished batch task with one instance',
    resources: {
      cpu: ['from trace', 'Requested cores in the trace'],
      ram: ['from trace', 'Requested share of a machine in the trace. A machine is taken as 128 GB, because the trace hides the real size'],
      storage: ['generated', 'Not in the trace. Log-normal values, median 2,048 MB'],
      bandwidth: ['generated', 'Not in the trace. Log-normal values, median 100 Mbps']
    }
  },
  google: {
    name: 'Google 2011',
    file: 'task_events part files (.csv.gz)',
    page: 'https://github.com/google/cluster-data/blob/master/ClusterData2011_2.md',
    task: 'A task that started and finished within the chosen files',
    severalFiles: true,
    resources: {
      cpu: ['from trace', 'Requested share of a machine in the trace, scaled to your largest VM'],
      ram: ['from trace', 'Requested share of a machine in the trace, scaled to your largest VM'],
      storage: ['from trace', 'Requested share of a machine in the trace, scaled to your largest VM'],
      bandwidth: ['generated', 'Not in the trace. Log-normal values, median 100 Mbps']
    }
  },
  azure: {
    name: 'Azure 2020 (packing trace)',
    file: 'the .zip or .sqlite file',
    page: 'https://github.com/Azure/AzurePublicDataset/blob/master/AzureTracesForPacking2020.md',
    task: 'A virtual machine that started during the trace and has a known end',
    maxHours: 24,
    resources: {
      cpu: ['from trace', 'Share of a machine in the trace, scaled to your largest VM'],
      ram: ['from trace', 'Share of a machine in the trace, scaled to your largest VM'],
      storage: ['from trace', 'Share of the machine SSD in the trace, scaled to your largest VM'],
      bandwidth: ['from trace', 'Share of the machine network in the trace, scaled to your largest VM']
    }
  }
};

export const RESOURCES = [
  ['cpu', 'CPU', 'cpuCores', 'cores'],
  ['ram', 'RAM', 'ramMb', 'MB'],
  ['storage', 'Storage', 'storageMb', 'MB'],
  ['bandwidth', 'Bandwidth', 'bandwidthMbps', 'Mbps']
];

// The ten VMs of the Alibaba experiments (CapacityModel.heterogeneousFleet).
const TYPES = {
  standard: {mips: 1000, cpuCores: 1, ramMb: 2048, storageMb: 25600, bandwidthMbps: 500},
  'high-cpu': {mips: 2000, cpuCores: 2, ramMb: 4096, storageMb: 51200, bandwidthMbps: 1000},
  'compute-optimized': {mips: 4000, cpuCores: 4, ramMb: 8192, storageMb: 102400, bandwidthMbps: 2000}
};

export const EXPERIMENT_VMS = [
  'high-cpu', 'standard', 'compute-optimized', 'compute-optimized', 'high-cpu',
  'standard', 'standard', 'high-cpu', 'standard', 'high-cpu'
].map((type, index) => ({id: `vm${index}-${type}`, ...TYPES[type]}));
