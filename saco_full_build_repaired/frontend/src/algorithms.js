/** The names of the genetic algorithms, as shown on every page. */
export const ALGORITHMS = [
  {id: 'SHADE', name: 'SHADE', hint: 'Learns its rates from children that did well'},
  {id: 'FIXED', name: 'Fixed GA', hint: 'Keeps the same rates for the whole run'},
  {id: 'FITNESS_ADAPTIVE', name: 'Fitness-adaptive GA', hint: 'Sets its rates from the fitness of the parents'}
];

export const ALGORITHM_NAMES = Object.fromEntries(ALGORITHMS.map(a => [a.id, a.name]));

export const algorithmName = id => ALGORITHM_NAMES[id] || id || '—';
