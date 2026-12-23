import {allBytes, forEachLine, openFile} from './files.js';
import {generatedBandwidthMbps, generatedStorageMb} from './hash.js';
import {Sample} from './sample.js';
import {TRACES} from './traces.js';

const MIPS_PER_CORE = 1000;
const ALIBABA_MACHINE_RAM_MB = 131072;
const isWhole = text => /^[+-]?\d+$/.test(text);

function kindOfText(bytes) {
  const lines = new TextDecoder().decode(bytes).split('\n').slice(0, 20).map(l => l.trim().split(','));
  const google = lines.some(c => c.length === 13 && isWhole(c[0]) && isWhole(c[2]) && /^[0-8]$/.test(c[5]));
  const alibaba = lines.some(c => c.length === 9 && isWhole(c[1]) && isWhole(c[5]) && isWhole(c[6])
    && /^[A-Z][a-z]+$/.test(c[4]));
  return google ? 'google' : alibaba ? 'alibaba' : null;
}

// Works out which trace the chosen files belong to.
export async function detectTrace(files) {
  const kinds = new Set();
  for (const file of files) {
    let opened;
    try {
      opened = await openFile(file);
    } catch (error) {
      throw new Error(`${file.name}: ${error.message}`);
    }
    const kind = opened.isDatabase ? 'azure' : kindOfText(opened.first);
    opened.close();
    if (!kind) {
      throw new Error(`${file.name} is not one of the supported trace files. Choose batch_task from `
        + 'Alibaba 2018, task_events from Google 2011, or the Azure 2020 packing trace. '
        + 'A CSV of your own goes in the Workload manager.');
    }
    kinds.add(kind);
  }
  if (kinds.size > 1) throw new Error('These files come from different traces. Choose one trace at a time.');
  const [kind] = kinds;
  if (files.length > 1 && !TRACES[kind].severalFiles) {
    throw new Error(`Choose one file for ${TRACES[kind].name}.`);
  }
  return kind;
}

// Applies the task length limit and the VM sizes, then samples.
class Collector {
  constructor({count, sampleSeed, maxHours, vms}) {
    this.sample = new Sample(count, sampleSeed);
    this.maxSeconds = maxHours ? maxHours * 3600 : Infinity;
    this.vms = vms;
    this.usable = 0;
    this.tooLong = 0;
    this.tooLarge = 0;
  }

  add(row, seconds, cpuCores, ramMb, storageMb, bandwidthMbps) {
    if (seconds > this.maxSeconds) {
      this.tooLong++;
      return;
    }
    if (!this.vms.some(vm => vm.cpuCores >= cpuCores && vm.ramMb >= ramMb
        && vm.storageMb >= storageMb && vm.bandwidthMbps >= bandwidthMbps)) {
      this.tooLarge++;
      return;
    }
    this.usable++;
    this.sample.add(row, () => ({
      cpuCores, cpuRequest: cpuCores, ramMb, storageMb, bandwidthMbps,
      lengthMI: Math.max(1, Math.round(cpuCores * MIPS_PER_CORE * seconds)),
      arrivalSeconds: 0
    }));
  }
}

async function readAlibaba([file], collector, {resourceSeed}, onRead) {
  let row = 0;
  await forEachLine(await openFile(file, onRead), line => {
    row++;
    const cells = line.split(',');
    if (cells.length !== 9 || cells[4].trim() !== 'Terminated') return;
    if (!isWhole(cells[1].trim()) || Number(cells[1]) !== 1) return;
    if (!isWhole(cells[5].trim()) || !isWhole(cells[6].trim())) return;
    const seconds = Number(cells[6]) - Number(cells[5]);
    const cpu = parseFloat(cells[7]), memory = parseFloat(cells[8]);
    if (!(seconds > 0 && cpu > 0 && cpu <= 9600 && memory > 0 && memory <= 100)) return;
    collector.add(row, seconds, cpu / 100, memory / 100 * ALIBABA_MACHINE_RAM_MB,
      generatedStorageMb(row, resourceSeed), generatedBandwidthMbps(row, resourceSeed));
  });
  return row;
}

async function readGoogle(files, collector, {resourceSeed, machine}, onRead) {
  const running = new Map();
  let row = 0;
  // Part files are in time order, and their names sort in that order.
  for (const file of [...files].sort((a, b) => a.name < b.name ? -1 : 1)) {
    await forEachLine(await openFile(file, onRead), line => {
      row++;
      const cells = line.split(',');
      if (cells.length !== 13) return;
      const [time, , job, index, , event] = cells;
      const id = `${job}/${index}`;
      if (event === '1') {
        // Time 0 means "before the trace began", so the length is unknown.
        if (Number(time) > 0) running.set(id, cells);
        return;
      }
      // Submitted, or its request was changed while it waited or ran.
      if (event === '0' || event === '7' || event === '8') return;
      const start = running.get(id);
      running.delete(id);
      if (event !== '4' || !start) return;
      const seconds = (Number(time) - Number(start[0])) / 1e6;
      const [cpu, ram, storage] = [start[9], start[10], start[11]].map(Number);
      if (!(seconds > 0 && cpu > 0 && ram > 0 && storage > 0)) return;
      collector.add(row, seconds, cpu * machine.cpuCores, ram * machine.ramMb,
        storage * machine.storageMb, generatedBandwidthMbps(row, resourceSeed));
    });
  }
  return row;
}

async function readAzure([file], collector, {machine}, onRead, openDatabase) {
  const bytes = await allBytes(await openFile(file, onRead));
  const database = await openDatabase(bytes);
  try {
    const tables = (database.exec("SELECT name FROM sqlite_master WHERE type = 'table'")[0]?.values || []).flat();
    if (!tables.includes('vm') || !tables.includes('vmType')) {
      throw new Error('This database is not the Azure 2020 packing trace. It has no vm and vmType tables.');
    }
    // Sizes are shares of a machine, and they differ between machine models.
    // Use the one model that can hold the largest number of the requested VMs.
    const [[machineId, total]] = database.exec(`
      WITH requests AS (SELECT vmTypeId, COUNT(*) AS n FROM vm GROUP BY vmTypeId)
      SELECT machineId, SUM(n), (SELECT SUM(n) FROM requests) FROM vmType JOIN requests USING (vmTypeId)
      WHERE core > 0 AND memory > 0 AND ssd > 0 AND nic > 0
      GROUP BY machineId ORDER BY SUM(n) DESC, machineId LIMIT 1`)[0]?.values
      .map(row => [row[0], row[2]]) || [[null, 0]];
    if (machineId === null) throw new Error('This database has no VM with all four resources.');

    const sizes = new Map(database.exec(`SELECT vmTypeId, core, memory, ssd, nic FROM vmType
      WHERE machineId = ${Number(machineId)} AND core > 0 AND memory > 0 AND ssd > 0 AND nic > 0`)[0]
      .values.map(([id, ...shares]) => [id, shares]));
    const rows = database.prepare(`SELECT vmId, vmTypeId, (endtime - starttime) * 86400 FROM vm
      WHERE starttime >= 0 AND endtime > starttime`);
    while (rows.step()) {
      const [id, type, seconds] = rows.get();
      const size = sizes.get(type);
      if (!size) continue;
      collector.add(id, seconds, size[0] * machine.cpuCores, size[1] * machine.ramMb,
        size[2] * machine.storageMb, size[3] * machine.bandwidthMbps);
    }
    rows.free();
    return total;
  } finally {
    database.close();
  }
}

const READERS = {alibaba: readAlibaba, google: readGoogle, azure: readAzure};

export async function readTrace(kind, files, options, onProgress, openDatabase) {
  const collector = new Collector(options);
  const machine = options.vms.reduce((a, b) =>
    b.cpuCores > a.cpuCores || (b.cpuCores === a.cpuCores && b.ramMb > a.ramMb) ? b : a);
  const size = files.reduce((sum, file) => sum + file.size, 0);
  let read = 0, reported = 0;
  const rows = await READERS[kind](files, collector, {...options, machine}, bytes => {
    read += bytes;
    if (read - reported > size / 100) {
      reported = read;
      onProgress(Math.min(1, read / size));
    }
  }, openDatabase);

  const tasks = collector.sample.tasks().map((task, index) => ({id: `t${index}`, ...task}));
  const {usable, tooLong, tooLarge} = collector;
  if (!tasks.length) {
    throw new Error(`No usable task was found in ${rows.toLocaleString()} rows.`
      + (tooLong ? ` ${tooLong.toLocaleString()} were longer than the limit.` : '')
      + (tooLarge ? ` ${tooLarge.toLocaleString()} did not fit any VM.` : ''));
  }
  return {tasks, rows, usable, tooLong, tooLarge, other: rows - usable - tooLong - tooLarge};
}
