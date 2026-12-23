import {parseWorkloadCSV} from './WorkloadManager.jsx';
import exampleTasks from './example-workload/tasks.csv?raw';
import exampleVms from './example-workload/vms.csv?raw';

/** The workload the app starts with: 50 tasks and 10 VMs. */
export const exampleWorkload = () => ({
  tasks: parseWorkloadCSV(exampleTasks, 'tasks'),
  vms: parseWorkloadCSV(exampleVms, 'vms')
});

const EXAMPLE = JSON.stringify(exampleWorkload());

export const isExample = ({tasks, vms}) => JSON.stringify({tasks, vms}) === EXAMPLE;
