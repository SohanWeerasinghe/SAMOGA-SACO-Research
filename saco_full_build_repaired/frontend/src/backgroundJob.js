import {useEffect, useState} from 'react';

const API = import.meta.env.VITE_API_BASE_URL || '/api/v1';

async function api(path, options) {
  const response = await fetch(API + path, options);
  const text = await response.text();
  let data = null;
  try { data = text ? JSON.parse(text) : null; } catch { /* not JSON */ }

  if (!response.ok) {
    const error = new Error(
      data?.error || data?.message || `The backend answered with HTTP ${response.status}.`
    );
    error.status = response.status;
    throw error;
  }
  return data;
}

function readSaved(key) {
  try {
    return JSON.parse(localStorage.getItem(key));
  } catch {
    return null;
  }
}

function save(key, status) {
  try {
    localStorage.setItem(key, JSON.stringify(status));
  } catch {
    // The result still shows; it just will not survive a reload.
  }
}

/**
 * Starts a long experiment on the backend and follows its progress. The last
 * status is kept under `storageKey`, so it survives leaving the page.
 */
export function useBackgroundJob(path, storageKey, what) {
  const [status, setStatus] = useState(() => readSaved(storageKey));
  const [error, setError] = useState('');
  const id = status?.status === 'RUNNING' ? status.id : null;

  useEffect(() => {
    if (!id) return;
    let active = true, timer;

    async function poll() {
      try {
        const next = await api(`${path}/${encodeURIComponent(id)}`);
        if (!active) return;
        setStatus(next);
        save(storageKey, next);
        if (next.status === 'RUNNING') timer = setTimeout(poll, 700);
      } catch (e) {
        if (!active) return;
        if (e.status === 404) {
          // The backend was restarted, so this job is gone.
          setStatus(null);
          save(storageKey, null);
          setError(`The backend was restarted, so the running ${what} was lost. Start it again.`);
        } else {
          setError(e.message);
          timer = setTimeout(poll, 3000);
        }
      }
    }

    poll();
    return () => { active = false; clearTimeout(timer); };
  }, [id]);

  return {
    status,
    error,
    setError,
    running: !!id,
    clear: () => setStatus(null),
    async start(body, totalRuns) {
      const started = await api(path, {
        method: 'POST',
        headers: {'Content-Type': 'application/json'},
        body: JSON.stringify(body)
      });
      const next = {
        id: started.id, status: 'RUNNING', phase: 'Waiting', completedRuns: 0, totalRuns
      };
      setStatus(next);
      save(storageKey, next);
    },
    async stop() {
      try {
        await api(`${path}/${encodeURIComponent(id)}`, {method: 'DELETE'});
      } catch (e) {
        setError(e.message);
      }
    }
  };
}

export function downloadRows(rows, filename) {
  const csv = rows
    .map(row => row.map(v => `"${String(v).replaceAll('"', '""')}"`).join(','))
    .join('\r\n');
  const url = URL.createObjectURL(new Blob([csv], {type: 'text/csv;charset=utf-8'}));
  const link = document.createElement('a');
  link.href = url;
  link.download = filename;
  link.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}
