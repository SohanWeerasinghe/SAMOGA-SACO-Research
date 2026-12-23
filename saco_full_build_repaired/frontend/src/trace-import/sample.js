import {mix64, toHalves, xor} from './hash.js';

const isAfter = (a, b) =>
  a.high !== b.high ? a.high > b.high : a.low !== b.low ? a.low > b.low : a.row > b.row;

// Keeps the tasks with the lowest hash ranks, as AlibabaTraceParser does. The
// same trace, size and seed always give the same tasks in the same order.
export class Sample {
  constructor(size, seed) {
    this.size = size;
    this.seed = toHalves(seed);
    this.heap = []; // the last-ranked task is at the top
  }

  // `makeTask` is only called when the row is selected.
  add(row, makeTask) {
    const [high, low] = mix64(xor(toHalves(row), this.seed));
    const entry = {high, low, row};
    const {heap} = this;
    if (heap.length < this.size) {
      entry.task = makeTask();
      heap.push(entry);
      this.moveUp(heap.length - 1);
    } else if (isAfter(heap[0], entry)) {
      entry.task = makeTask();
      heap[0] = entry;
      this.moveDown();
    }
  }

  moveUp(index) {
    const {heap} = this;
    while (index > 0) {
      const parent = (index - 1) >> 1;
      if (!isAfter(heap[index], heap[parent])) return;
      [heap[index], heap[parent]] = [heap[parent], heap[index]];
      index = parent;
    }
  }

  moveDown() {
    const {heap} = this;
    for (let index = 0; ;) {
      let last = index;
      for (const child of [2 * index + 1, 2 * index + 2]) {
        if (child < heap.length && isAfter(heap[child], heap[last])) last = child;
      }
      if (last === index) return;
      [heap[index], heap[last]] = [heap[last], heap[index]];
      index = last;
    }
  }

  tasks() {
    return [...this.heap].sort((a, b) => isAfter(a, b) ? 1 : -1).map(entry => entry.task);
  }
}
