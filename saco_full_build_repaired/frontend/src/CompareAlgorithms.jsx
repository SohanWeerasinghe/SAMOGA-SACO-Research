import FairComparison from './FairComparison.jsx';
import MultiSeedRunner from './MultiSeedRunner.jsx';
import OneRunEach from './OneRunEach.jsx';
import {PageIntro} from './ui.jsx';

export const KINDS = [
  ['fair', 'Fair comparison', 'Tunes every algorithm, then tests for luck. Use this for conclusions.'],
  ['seeds', 'Many seeds', 'Repeats every algorithm with the same settings, without tuning.'],
  ['once', 'One run each', 'A quick first look.']
];

export default function CompareAlgorithms({kind, onKind, fair, seeds, once}) {
  return <>
    <PageIntro title="Compare algorithms">
      Every algorithm gets the same tasks, VMs, seeds and number of evaluations. Choose how thorough it should be.
    </PageIntro>

    <div className="compare-kinds" role="group" aria-label="Kind of comparison">
      {KINDS.map(([key, name, hint]) => <button key={key} aria-pressed={kind === key}
        onClick={() => onKind(key)}><b>{name}</b><span>{hint}</span></button>)}
    </div>

    {kind === 'fair' && <FairComparison {...fair}/>}
    {kind === 'seeds' && <MultiSeedRunner {...seeds}/>}
    {kind === 'once' && <OneRunEach {...once}/>}
  </>;
}
