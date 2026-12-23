// Reads trace files piece by piece, so a file larger than the memory of the
// browser tab still works. Handles .gz, .tar.gz and .zip downloads as they are.

async function* chunksOf(stream) {
  const reader = stream.getReader();
  try {
    for (;;) {
      const {done, value} = await reader.read();
      if (done) return;
      yield value;
    }
  } finally {
    reader.cancel().catch(() => {});
  }
}

function countBytes(stream, onRead) {
  return stream.pipeThrough(new TransformStream({
    transform(chunk, controller) {
      onRead(chunk.length);
      controller.enqueue(chunk);
    }
  }));
}

const isCsvOrDatabase = name => {
  const base = name.split('/').pop();
  return !base.startsWith('.') && /\.(csv|sqlite|db)$/i.test(base);
};

async function readBytes(file, start, length) {
  return new DataView(await file.slice(start, start + length).arrayBuffer());
}

// Finds the first trace file in a zip through the list at the end of the zip.
async function zipEntry(file) {
  const tailStart = Math.max(0, file.size - 65557);
  const tail = await readBytes(file, tailStart, 65557);
  let end = tail.byteLength - 22;
  while (end >= 0 && tail.getUint32(end, true) !== 0x06054b50) end--;
  if (end < 0) throw new Error('This zip file is incomplete. Download it again.');

  const list = await readBytes(file, tail.getUint32(end + 16, true), tail.getUint32(end + 12, true));
  for (let at = 0; at + 46 <= list.byteLength && list.getUint32(at, true) === 0x02014b50;) {
    const nameLength = list.getUint16(at + 28, true);
    const name = new TextDecoder().decode(
      new Uint8Array(list.buffer, at + 46, nameLength));
    if (isCsvOrDatabase(name)) {
      const size = list.getUint32(at + 20, true);
      const start = list.getUint32(at + 42, true);
      if (size === 0xffffffff || start === 0xffffffff) {
        throw new Error('This zip file is too large to read here. Unzip it first, then choose the file inside.');
      }
      const header = await readBytes(file, start, 30);
      const data = start + 30 + header.getUint16(26, true) + header.getUint16(28, true);
      return {method: list.getUint16(at + 10, true), data, size};
    }
    at += 46 + nameLength + list.getUint16(at + 30, true) + list.getUint16(at + 32, true);
  }
  throw new Error('There is no .csv or .sqlite file in this zip.');
}

async function* untar(chunks, firstBytes) {
  let pending = firstBytes;
  let left = 0;       // bytes left in the current entry, with its padding
  let useful = 0;     // bytes of the current entry that belong to the trace
  let found = false;

  for (;;) {
    if (left > 0 && pending.length) {
      const part = pending.subarray(0, Math.min(left, pending.length));
      if (useful > 0) {
        yield part.subarray(0, Math.min(useful, part.length));
        useful -= Math.min(useful, part.length);
      }
      left -= part.length;
      pending = pending.subarray(part.length);
      if (found && useful === 0) return;
      continue;
    }
    if (left === 0 && pending.length >= 512) {
      const text = (start, length) => new TextDecoder()
        .decode(pending.subarray(start, start + length)).replace(/\0.*$/s, '').trim();
      const size = parseInt(text(124, 12) || '0', 8);
      found = isCsvOrDatabase(text(0, 100)) && size > 0;
      useful = found ? size : 0;
      left = Math.ceil(size / 512) * 512;
      pending = pending.subarray(512);
      continue;
    }
    const {done, value} = await chunks.next();
    if (done) {
      if (useful > 0) throw new Error('This file is incomplete. Download it again.');
      if (!found) throw new Error('There is no .csv file in this archive.');
      return;
    }
    pending = join([pending, value]);
  }
}

function join(parts) {
  const whole = new Uint8Array(parts.reduce((sum, p) => sum + p.length, 0));
  let at = 0;
  for (const part of parts) {
    whole.set(part, at);
    at += part.length;
  }
  return whole;
}

const startsWith = (bytes, text, at = 0) =>
  [...text].every((c, i) => bytes[at + i] === c.charCodeAt(0));

// Opens a file and returns its first bytes and all of its (unpacked) chunks.
export async function openFile(file, onRead = () => {}) {
  const head = new Uint8Array(await file.slice(0, 4).arrayBuffer());
  let stream;
  if (startsWith(head, 'PK\x03\x04')) {
    const entry = await zipEntry(file);
    if (entry.method !== 0 && entry.method !== 8) {
      throw new Error('This zip file uses a compression that cannot be read here. Unzip it first.');
    }
    stream = countBytes(file.slice(entry.data, entry.data + entry.size).stream(), onRead);
    if (entry.method === 8) stream = stream.pipeThrough(new DecompressionStream('deflate-raw'));
  } else {
    stream = countBytes(file.stream(), onRead);
    if (head[0] === 0x1f && head[1] === 0x8b) {
      stream = stream.pipeThrough(new DecompressionStream('gzip'));
    }
  }

  const peek = async chunks => {
    const parts = [];
    let length = 0;
    while (length < 65536) {
      const {done, value} = await chunks.next();
      if (done) break;
      parts.push(value);
      length += value.length;
    }
    return join(parts);
  };

  let chunks = chunksOf(stream);
  let first = await peek(chunks);
  if (startsWith(first, 'ustar', 257)) {
    chunks = untar(chunks, first);
    first = await peek(chunks);
  }

  return {
    first,
    isDatabase: startsWith(first, 'SQLite format 3\0'),
    async *chunks() {
      yield first;
      yield* chunks;
    },
    close: () => chunks.return()
  };
}

export async function allBytes(opened) {
  const parts = [];
  for await (const chunk of opened.chunks()) parts.push(chunk);
  return join(parts);
}

export async function forEachLine(opened, onLine) {
  const decoder = new TextDecoder();
  let rest = '';
  const read = text => {
    let start = 0;
    for (let end; (end = text.indexOf('\n', start)) >= 0; start = end + 1) {
      onLine(text.charCodeAt(end - 1) === 13 && end > start
        ? text.slice(start, end - 1) : text.slice(start, end));
    }
    return text.slice(start);
  };
  for await (const chunk of opened.chunks()) {
    rest = read(rest + decoder.decode(chunk, {stream: true}));
  }
  rest += decoder.decode();
  if (rest) onLine(rest);
}
