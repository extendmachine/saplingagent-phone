import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs/promises';
import path from 'node:path';
import { FrontFingerprint, readStamp, writeStamp } from '../front-auto.mjs';
import { frontendSettings } from '../static-frontend.mjs';

test('front fingerprint follows source edits and ignores dependencies, build output and temporary files', async t => {
  const temporary = new URL('../../../../.cache/runtime-manager-tests/', import.meta.url);
  await fs.mkdir(temporary, { recursive: true });
  const root = await fs.mkdtemp(new URL('front-auto-', temporary));
  t.after(() => fs.rm(root, { recursive: true, force: true }));
  for (const [file, text] of [['front/index.html', '<html>'], ['front/src/app.tsx', 'a'], ['front/node_modules/x/index.js', 'x'], ['front/dist/index.html', 'built']]) {
    await fs.mkdir(path.dirname(path.join(root, file)), { recursive: true }); await fs.writeFile(path.join(root, file), text);
  }
  const print = new FrontFingerprint(root, 'dist');
  const first = await print.compute();
  assert.equal(await print.compute(), first);
  for (const file of ['front/node_modules/x/index.js', 'front/dist/index.html']) await fs.writeFile(path.join(root, file), 'changed');
  await fs.writeFile(path.join(root, 'front/tsconfig.tsbuildinfo'), '{}');
  await fs.writeFile(path.join(root, 'front/vite.config.ts.timestamp-1-abc.mjs'), '');
  assert.equal(await print.compute(), first);
  await fs.writeFile(path.join(root, 'front/src/app.tsx'), 'b');
  const edited = await print.compute();
  assert.notEqual(edited, first);
  // Content, not timestamps: restoring the text restores the fingerprint.
  await fs.writeFile(path.join(root, 'front/src/app.tsx'), 'a');
  assert.equal(await print.compute(), first);
  assert.equal(await new FrontFingerprint(root, 'dist').compute(), first);
  await writeStamp(root, { fingerprint: first, dist: 'dist' });
  assert.deepEqual(await readStamp(root), { fingerprint: first, dist: 'dist' });
});

test('auto frontend mode is accepted and the host default applies only when the project sets none', t => {
  assert.deepEqual(frontendSettings({ frontendMode: 'auto' }), { frontendMode: 'auto', frontendDist: 'dist', frontendBase: '/' });
  const saved = process.env.SAPLING_FRONTEND_MODE;
  t.after(() => { if (saved === undefined) delete process.env.SAPLING_FRONTEND_MODE; else process.env.SAPLING_FRONTEND_MODE = saved; });
  process.env.SAPLING_FRONTEND_MODE = 'auto';
  assert.equal(frontendSettings({}).frontendMode, 'auto');
  assert.equal(frontendSettings({ frontendMode: 'development' }).frontendMode, 'development');
  process.env.SAPLING_FRONTEND_MODE = 'bogus';
  assert.equal(frontendSettings({}).frontendMode, 'development');
});
