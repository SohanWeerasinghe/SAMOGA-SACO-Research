export async function withBatchLock(batchId, callback) {
  if (!navigator.locks?.request) {
    throw new Error(
      'Exclusive browser locks are unavailable. ' +
      'Use a browser with Web Locks support before running research batches.'
    );
  }

  const lockName = 'saco.research.active-batch';

  return navigator.locks.request(
    lockName,
    { mode: 'exclusive', ifAvailable: true },
    async lock => {
      if (!lock) {
        throw new Error(
          'This batch is already executing in another browser tab.'
        );
      }

      return callback();
    }
  );
}
