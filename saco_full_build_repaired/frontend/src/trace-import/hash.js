// The same 64-bit hash as AlibabaTraceParser and ResourceDemandModel in SAMOGA.
// A 64-bit number is kept as two unsigned 32-bit halves, because BigInt is too
// slow for traces with millions of rows.

function multiplyHigh(a, b) {
  const aLow = a & 0xffff, aHigh = a >>> 16;
  const bLow = b & 0xffff, bHigh = b >>> 16;
  const first = aHigh * bLow + ((aLow * bLow) >>> 16);
  const second = aLow * bHigh + (first & 0xffff);
  return aHigh * bHigh + (first >>> 16) + (second >>> 16);
}

function multiply([aHigh, aLow], [bHigh, bLow]) {
  return [
    (multiplyHigh(aLow, bLow) + Math.imul(aHigh, bLow) + Math.imul(aLow, bHigh)) >>> 0,
    Math.imul(aLow, bLow) >>> 0
  ];
}

export const xor = (a, b) => [(a[0] ^ b[0]) >>> 0, (a[1] ^ b[1]) >>> 0];

export const toHalves = number => [Math.floor(number / 4294967296) >>> 0, number >>> 0];

const shiftedXor = ([high, low], bits) => [
  (high ^ (high >>> bits)) >>> 0,
  (low ^ ((low >>> bits) | (high << (32 - bits)))) >>> 0
];

const FIRST = [0xbf58476d, 0x1ce4e5b9];
const SECOND = [0x94d049bb, 0x133111eb];

export function mix64(value) {
  const once = multiply(shiftedXor(value, 30), FIRST);
  return shiftedXor(multiply(shiftedXor(once, 27), SECOND), 31);
}

const ROW_STEP = [0x9e3779b9, 0x7f4a7c15];
const NEXT = [0xd1b54a32, 0xd192ed03];
const topBits = ([high, low]) => high * 2097152 + (low >>> 11);

function logNormal(row, seed, salt, {median, sigma, min, max}) {
  const h1 = mix64(xor(xor(multiply(toHalves(row), ROW_STEP), toHalves(seed)), salt));
  const h2 = mix64(xor(h1, NEXT));
  const u1 = (topBits(h1) + 1) / 9007199254740992;
  const u2 = topBits(h2) / 9007199254740992;
  const z = Math.sqrt(-2 * Math.log(u1)) * Math.cos(2 * Math.PI * u2);
  return Math.max(min, Math.min(max, median * Math.exp(sigma * z)));
}

const STORAGE = {median: 2048, sigma: 1, min: 100, max: 102400};
const BANDWIDTH = {median: 100, sigma: 1, min: 1, max: 1000};
const STORAGE_SALT = [0x0053544f, 0x52414745];
const BANDWIDTH_SALT = [0x0042414e, 0x44574944];

// Storage and bandwidth for traces that do not record them. They are modelling
// assumptions, not measurements.
export const generatedStorageMb = (row, seed) => logNormal(row, seed, STORAGE_SALT, STORAGE);
export const generatedBandwidthMbps = (row, seed) => logNormal(row, seed, BANDWIDTH_SALT, BANDWIDTH);
