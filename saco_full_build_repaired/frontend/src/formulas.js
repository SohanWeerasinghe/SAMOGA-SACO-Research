/** The two ways to score a schedule. The first is the one behind the main results. */
export const FORMULAS = [
  {id: 'main', name: 'Main formula', hint: '40% makespan, the rest on RAM, storage, bandwidth and fairness',
    weights: {cpu: 0.4, cpuBalance: 0, ram: 0.2, storage: 0.15, bandwidth: 0.15, fairness: 0.1}},
  {id: 'proposal', name: 'Proposal formula', hint: '50% makespan, the rest shared by the balance of all four resources',
    weights: {cpu: 0.5, cpuBalance: 0.125, ram: 0.125, storage: 0.125, bandwidth: 0.125, fairness: 0}}
];

/** The formula with these weights, or undefined when the weights were changed by hand. */
export const formulaOf = weights => FORMULAS.find(f =>
  Object.entries(f.weights).every(([key, value]) => Math.abs((weights?.[key] || 0) - value) < 1e-9));
