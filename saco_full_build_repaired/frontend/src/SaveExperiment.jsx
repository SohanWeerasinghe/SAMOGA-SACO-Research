import {useState} from 'react';
import {saveExperimentFile, whyNotSaved} from './experimentFile.js';

/** Saves an experiment and its results in one file that others can repeat. */
export default function SaveExperiment({experiment, result}) {
  const [error, setError] = useState('');
  const reason = whyNotSaved(experiment);

  async function save() {
    setError('');
    try {
      await saveExperimentFile(experiment, result);
    } catch (e) {
      setError(`The file was not saved. ${e.message}`);
    }
  }

  return <>
    <button className="btn btn-secondary btn-small" disabled={!!reason} onClick={save}
      title={reason || 'Anyone can open this file in Repeat an experiment and check the numbers.'}>
      Save experiment file
    </button>
    {error && <span className="muted" role="alert">{error}</span>}
  </>;
}
