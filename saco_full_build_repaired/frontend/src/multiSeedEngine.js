import {
  saveBatch,
  getBatches,
  saveExperiment,
  getExperiments
} from './researchStorage.js';

export const ALGORITHMS = [
  'SHADE',
  'FIXED',
  'FITNESS_ADAPTIVE'
];

const API = import.meta.env.VITE_API_BASE_URL || '/api/v1';

async function api(path, options) {
  const response = await fetch(`${API}${path}`, options);

  if (!response.ok) {
    throw new Error(`API ${response.status}: ${path}`);
  }

  return response.json();
}

const sleep = ms =>
  new Promise(resolve => setTimeout(resolve, ms));

export function createBatch(request, seedStart, seedCount) {
  if (!Number.isInteger(seedStart) ||
      !Number.isInteger(seedCount) ||
      seedStart < 0 ||
      seedCount < 1 ||
      seedCount > 60) {
    throw new Error('Select a valid seed range (1–60 seeds).');
  }

  const snapshot = structuredClone(request);

  const tasks = [];

  for (let seed = seedStart; seed < seedStart + seedCount; seed++) {
    for (const algorithm of ALGORITHMS) {
      tasks.push({
        key: `${seed}:${algorithm}`,
        seed,
        algorithm,
        status: 'PENDING',
        jobId: null
      });
    }
  }

  return {
    id: crypto.randomUUID(),
    createdAt: new Date().toISOString(),
    updatedAt: new Date().toISOString(),
    status: 'PENDING',
    request: snapshot,
    tasks
  };
}

async function awaitResult(jobId) {
  const startedAt = Date.now();

  while (Date.now() - startedAt < 300000) {
    const job = await api(
      `/jobs/${encodeURIComponent(jobId)}`
    );

    if (job.status === 'COMPLETE') {
      const result = await api(
        `/jobs/${encodeURIComponent(jobId)}/result`
      );

      if (!result.metrics ||
          !Array.isArray(result.schedule)) {
        throw new Error('Invalid optimizer result.');
      }

      return result;
    }

    if (job.status === 'FAILED' ||
        job.status === 'NOT_FOUND') {
      throw new Error(`Job ${job.status}: ${jobId}`);
    }

    await sleep(1000);
  }

  throw new Error(`Job timeout: ${jobId}`);
}

export async function executeBatch(batch, onProgress = () => {}) {
  // Reload persisted state after obtaining the exclusive batch lock.
  const stored = (await getBatches()).find(b => b.id === batch.id);
  const current = structuredClone(stored || batch);

  const savedRecords = await getExperiments();
  const recordsByJobId = new Map(
    savedRecords
      .filter(r => r.batchId === current.id)
      .map(r => [r.jobId, r])
  );

  for (const task of current.tasks) {
    const saved = task.jobId
      ? recordsByJobId.get(task.jobId)
      : null;

    if (task.status === 'COMPLETE' && !saved) {
      current.status = 'INTERRUPTED';
      current.error = 'Completed task has no saved experiment: ' + task.key;
      await saveBatch(current);
      throw new Error(current.error);
    }

    if (saved && task.status !== 'COMPLETE') {
      task.status = 'COMPLETE';
    }
  }

  if (current.tasks.every(t => t.status === 'COMPLETE')) {
    current.status = 'COMPLETE';
    current.updatedAt = new Date().toISOString();
    await saveBatch(current);
    onProgress(structuredClone(current));
    return current;
  }

  current.status = 'RUNNING';
  current.updatedAt = new Date().toISOString();
  await saveBatch(current);
  onProgress(structuredClone(current));

  try {
    for (const task of current.tasks) {
      if (task.status === 'COMPLETE') continue;

      const payload = {
        ...structuredClone(current.request),
        seed: task.seed,
        algorithmMode: task.algorithm,
        mode: 'async'
      };

      // Resume an already submitted job instead of submitting twice.
      if (!task.jobId) {
        const submitted = await api('/optimize', {
          method: 'POST',
          headers: {'Content-Type': 'application/json'},
          body: JSON.stringify(payload)
        });

        if (!submitted.jobId) {
          throw new Error('Optimizer did not return a jobId.');
        }

        task.jobId = submitted.jobId;
        task.status = 'RUNNING';
        current.updatedAt = new Date().toISOString();

        await saveBatch(current);
      }

      onProgress(structuredClone(current));

      const result = await awaitResult(task.jobId);

      const record = {
        jobId: task.jobId,
        batchId: current.id,
        request: payload,
        result,
        at: new Date().toISOString()
      };

      await saveExperiment(record);

      task.status = 'COMPLETE';
      current.updatedAt = new Date().toISOString();

      await saveBatch(current);
      onProgress(structuredClone(current));
    }

    current.status = 'COMPLETE';
    current.updatedAt = new Date().toISOString();
    await saveBatch(current);

    return current;
  } catch (error) {
    current.status = 'INTERRUPTED';
    current.error = error.message;
    current.updatedAt = new Date().toISOString();

    await saveBatch(current);
    onProgress(structuredClone(current));

    throw error;
  }
}

export async function getBatchResults(batch) {
  const records = await getExperiments();

  return records.filter(record =>
    record.batchId === batch.id
  );
}

export function calculateStatistics(values) {
  const data = values
    .filter(v => v !== null && v !== undefined && v !== '')
    .map(Number)
    .filter(Number.isFinite)
    .sort((a, b) => a - b);

  const n = data.length;

  if (!n) return null;

  const mean = data.reduce((a,b) => a+b, 0) / n;

  const variance = n > 1
    ? data.reduce((sum,x) => sum+(x-mean)**2, 0) / (n-1)
    : 0;

  return {
    n,
    mean,
    standardDeviation: n > 1 ? Math.sqrt(variance) : null,
    median: n % 2
      ? data[(n-1)/2]
      : (data[n/2-1]+data[n/2])/2,
    minimum: data[0],
    maximum: data[n-1]
  };
}

export function summarizeAlgorithms(records) {
  return ALGORITHMS.map(algorithm => {
    const runs = records.filter(
      record => record.request?.algorithmMode === algorithm
    );

    return {
      algorithm,
      fitness: calculateStatistics(
        runs.map(r => r.result?.metrics?.compositeFitness)
      ),
      makespan: calculateStatistics(
        runs.map(r => r.result?.metrics?.makespan)
      )
    };
  });
}
