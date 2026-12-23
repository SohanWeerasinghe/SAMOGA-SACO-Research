const KEY = 'saco.your-algorithm.v1';

/** {script, name}. The name is empty until the script has been checked. */
export function readAlgorithm() {
  try {
    const saved = JSON.parse(localStorage.getItem(KEY));
    return typeof saved?.script === 'string' ? saved : null;
  } catch {
    return null;
  }
}

export function saveAlgorithm(algorithm) {
  try {
    localStorage.setItem(KEY, JSON.stringify(algorithm));
    return true;
  } catch {
    return false;
  }
}
