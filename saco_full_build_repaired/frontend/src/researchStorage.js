const DB_NAME = 'saco-research-studio';
const DB_VERSION = 1;

const HISTORY_KEY = 'saco.research.history.v1';
const DATASET_KEY = 'saco.research.datasets.v1';

export function openResearchDB() {
  return new Promise((resolve, reject) => {
    const request = indexedDB.open(DB_NAME, DB_VERSION);

    request.onupgradeneeded = () => {
      const db = request.result;

      if (!db.objectStoreNames.contains('experiments')) {
        db.createObjectStore('experiments', {
          keyPath: 'jobId'
        });
      }

      if (!db.objectStoreNames.contains('datasets')) {
        db.createObjectStore('datasets', {
          keyPath: 'id'
        });
      }

      if (!db.objectStoreNames.contains('batches')) {
        db.createObjectStore('batches', {
          keyPath: 'id'
        });
      }
    };

    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error);
    request.onblocked = () =>
      console.warn('IndexedDB upgrade blocked by another tab.');
  });
}

async function transaction(storeName, mode, action) {
  const db = await openResearchDB();

  return new Promise((resolve, reject) => {
    const tx = db.transaction(storeName, mode);
    const store = tx.objectStore(storeName);

    let result;
    let requestError = null;

    try {
      const request = action(store);

      request.onsuccess = () => {
        result = request.result;
      };

      request.onerror = () => {
        requestError = request.error;
      };
    } catch (error) {
      tx.abort();
      reject(error);
      return;
    }

    tx.oncomplete = () => resolve(result);
    tx.onerror = () => reject(tx.error || requestError);
    tx.onabort = () => reject(tx.error || requestError);

    tx.oncomplete = () => {
      db.close();
      resolve(result);
    };

    tx.onerror = () => {
      db.close();
      reject(tx.error || requestError);
    };

    tx.onabort = () => {
      db.close();
      reject(tx.error || requestError);
    };
  });
}

export const saveExperiment = record =>
  transaction('experiments', 'readwrite',
    store => store.put(record));

export const getExperiments = () =>
  transaction('experiments', 'readonly',
    store => store.getAll());

export const saveDataset = dataset =>
  transaction('datasets', 'readwrite',
    store => store.put(dataset));

export const getDatasets = () =>
  transaction('datasets', 'readonly',
    store => store.getAll());

export const saveBatch = batch =>
  transaction('batches', 'readwrite',
    store => store.put(batch));

export const getBatches = () =>
  transaction('batches', 'readonly',
    store => store.getAll());


export async function migrateLegacyStorage() {
  const history = JSON.parse(
    localStorage.getItem(HISTORY_KEY) || '[]'
  );

  const datasets = JSON.parse(
    localStorage.getItem(DATASET_KEY) || '[]'
  );

  if (!Array.isArray(history) || !Array.isArray(datasets)) {
    throw new Error('Invalid legacy storage format.');
  }

  const existingExperiments = await getExperiments();
  const existingDatasets = await getDatasets();

  const experimentIds = new Set(
    existingExperiments.map(record => record.jobId)
  );

  const datasetIds = new Set(
    existingDatasets.map(record => record.id)
  );

  let experimentsMigrated = 0;
  let datasetsMigrated = 0;

  for (const record of history) {
    if (!record?.jobId || experimentIds.has(record.jobId)) continue;
    await saveExperiment(record);
    experimentIds.add(record.jobId);
    experimentsMigrated++;
  }

  for (const dataset of datasets) {
    if (!dataset?.id || datasetIds.has(dataset.id)) continue;
    await saveDataset(dataset);
    datasetIds.add(dataset.id);
    datasetsMigrated++;
  }

  // Legacy localStorage remains untouched.
  return { experimentsMigrated, datasetsMigrated };
}
