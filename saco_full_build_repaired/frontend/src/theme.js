import {useEffect, useState} from 'react';

const KEY = 'saco-theme';
const system = window.matchMedia('(prefers-color-scheme: dark)');

function saved() {
  try {
    const theme = localStorage.getItem(KEY);
    return theme === 'dark' || theme === 'light' ? theme : null;
  } catch {
    return null;
  }
}

function show(theme) {
  document.documentElement.dataset.theme = theme;
}

// Until someone uses the switch, the app follows the setting of the computer.
const wanted = () => saved() || (system.matches ? 'dark' : 'light');
show(wanted());

export function useTheme() {
  const [theme, setTheme] = useState(wanted);

  useEffect(() => {
    const refresh = () => { show(wanted()); setTheme(wanted()); };
    system.addEventListener('change', refresh);
    window.addEventListener('storage', refresh);
    return () => {
      system.removeEventListener('change', refresh);
      window.removeEventListener('storage', refresh);
    };
  }, []);

  function choose(next) {
    show(next);
    setTheme(next);
    try {
      localStorage.setItem(KEY, next);
    } catch (e) {
      console.error('The choice of light or dark could not be saved:', e);
    }
  }

  return [theme, choose];
}
