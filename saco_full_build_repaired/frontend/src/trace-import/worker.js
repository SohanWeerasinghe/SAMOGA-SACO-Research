import {detectTrace, readTrace} from './readTrace.js';

async function openDatabase(bytes) {
  const [{default: start}, {default: wasm}] = await Promise.all([
    import('sql.js'), import('sql.js/dist/sql-wasm.wasm?url')
  ]);
  const sql = await start({locateFile: () => wasm});
  return new sql.Database(bytes);
}

self.onmessage = async ({data}) => {
  try {
    if (data.type === 'detect') {
      self.postMessage({type: 'detected', kind: await detectTrace(data.files)});
    } else {
      const result = await readTrace(data.kind, data.files, data.options,
        progress => self.postMessage({type: 'progress', progress}), openDatabase);
      self.postMessage({type: 'done', result});
    }
  } catch (error) {
    self.postMessage({type: 'error', message: error.message || String(error)});
  }
};
