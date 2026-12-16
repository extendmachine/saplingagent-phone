// "auto" frontend mode: serve the last finished build of front/ and start the
// development server only while front/ is being edited. A content fingerprint
// of front/ says whether the saved build still matches the source.
import fs from 'node:fs/promises';
import path from 'node:path';
import { createHash } from 'node:crypto';

const skipped = name => name.startsWith('.') || name === 'node_modules' || name.endsWith('.tsbuildinfo') || name.includes('.timestamp-');
const maxEntries = 20000;

export class FrontFingerprint {
  constructor(root, dist) {
    this.front = path.join(root, 'front');
    this.dist = dist.split('/')[0];
    this.cache = new Map();
  }
  async compute() {
    const files = [];
    const walk = async (directory, relative) => {
      let entries;
      try { entries = await fs.readdir(directory, { withFileTypes: true }); } catch { return; }
      for (const entry of entries.sort((a, b) => a.name.localeCompare(b.name))) {
        if (skipped(entry.name) || (!relative && entry.name === this.dist)) continue;
        const name = relative ? relative + '/' + entry.name : entry.name;
        if (entry.isDirectory()) await walk(path.join(directory, entry.name), name);
        else if (entry.isFile()) {
          if (files.length >= maxEntries) throw Object.assign(new Error('front/ has too many files to track.'), { code: 'FRONT_TOO_LARGE' });
          files.push(name);
        }
      }
    };
    await walk(this.front, '');
    const total = createHash('sha256'), seen = new Set();
    for (const name of files) {
      const file = path.join(this.front, name);
      let stat;
      try { stat = await fs.stat(file); } catch { continue; }
      let cached = this.cache.get(name);
      if (!cached || cached.size !== stat.size || cached.mtimeMs !== stat.mtimeMs) {
        let bytes;
        try { bytes = await fs.readFile(file); } catch { continue; }
        cached = { size: stat.size, mtimeMs: stat.mtimeMs, hash: createHash('sha256').update(bytes).digest('hex') };
        this.cache.set(name, cached);
      }
      seen.add(name);
      total.update(name + '\0' + cached.hash + '\n');
    }
    for (const name of this.cache.keys()) if (!seen.has(name)) this.cache.delete(name);
    return total.digest('hex');
  }
}

const stampFile = root => path.join(root, '.runtime/static-frontend/stamp.json');
export async function readStamp(root) {
  try { return JSON.parse(await fs.readFile(stampFile(root), 'utf8')); } catch { return null; }
}
export async function writeStamp(root, value) {
  const file = stampFile(root);
  await fs.mkdir(path.dirname(file), { recursive: true });
  const temporary = file + '.' + process.pid + '.tmp';
  await fs.writeFile(temporary, JSON.stringify(value) + '\n', { mode: 0o600 });
  await fs.rename(temporary, file);
}

// Loaded by a static page in auto mode: reloads it once the development server
// takes over, so edits to front/ show up without a manual refresh.
export const modeWatchScript = '<script>(function(){var t=setInterval(function(){if(document.hidden)return;fetch("/__saplingagent/front-mode",{cache:"no-store"}).then(function(r){return r.ok?r.json():null}).then(function(m){if(m&&m.serving!=="static"){clearInterval(t);location.reload()}}).catch(function(){})},5000)})()</script>';
