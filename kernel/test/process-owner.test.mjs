import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs/promises';
import path from 'node:path';
import {spawn} from 'node:child_process';
import {once} from 'node:events';
import {randomUUID} from 'node:crypto';
import {fileURLToPath} from 'node:url';
import * as shared from '../contracts/process-owner.mjs';
import {ownerExited as recoveryOwnerExited} from '../recover.mjs';
import {acquireKernelLock, assertKernelOffline, reclaimStartLock} from '../contracts/kernel.mjs';
import {assertMcpClientsStopped} from '../contracts/mcp-access.mjs';

const parent = fileURLToPath(new URL('../../.cache/kernel-tests/', import.meta.url));
const linux = process.platform === 'linux';
async function fixture(t) {
  await fs.mkdir(parent, {recursive: true});
  const root = await fs.realpath(await fs.mkdtemp(path.join(parent, 'owner-')));
  t.after(() => fs.rm(root, {recursive: true, force: true}));
  await fs.mkdir(path.join(root, '.runtime'));
  return root;
}
async function address(root, value) {
  const file = path.join(root, '.runtime/runtime-address.json');
  await fs.writeFile(file, JSON.stringify({instanceId: randomUUID(), root, ...value}));
  return file;
}
async function lock(root, value) {
  const file = path.join(root, '.runtime/kernel-operation.lock');
  await fs.writeFile(file, JSON.stringify({id: randomUUID(), purpose: 'runtime-start', ...value}));
  return file;
}
async function deadPid() {
  const child = spawn(process.execPath, ['-e', '']);
  await once(child, 'exit');
  return child.pid;
}
// Both copies of the check must agree.
function exited(record, file) {
  const result = shared.ownerExited(record, file);
  assert.equal(recoveryOwnerExited(record, file), result);
  return result;
}

test('a running owner keeps blocking, with and without a saved start time', async t => {
  const root = await fixture(t);
  for (const owner of [shared.processOwner(), {pid: process.pid}]) {
    assert.equal(exited(owner, await address(root, owner)), false);
    await assert.rejects(assertKernelOffline(root), {code: 'KERNEL_BUSY'});
  }
});
test('a process ID that no longer exists does not block', async t => {
  const root = await fixture(t), owner = {pid: await deadPid()};
  assert.equal(exited(owner, await address(root, owner)), true);
  await assertKernelOffline(root);
});
test('an ID now used by another user\'s program does not block', {skip: !process.getuid || process.getuid() === 0}, async t => {
  const root = await fixture(t), owner = {pid: 1, startTicks: '1'};
  assert.throws(() => process.kill(1, 0), {code: 'EPERM'});
  assert.equal(exited(owner, await address(root, owner)), true);
  assert.equal(exited({pid: 1}, await address(root, {pid: 1})), true);
  await assertKernelOffline(root);
  // A record written by another user proves nothing.
  if (!linux) assert.equal(exited({pid: 1}, '/etc/hosts'), false);
});
test('Linux: an ID reused under the same user does not block', {skip: !linux}, async t => {
  const root = await fixture(t), other = spawn('sleep', ['60']);
  t.after(() => other.kill());
  await once(other, 'spawn');
  while ((await fs.readFile(`/proc/${other.pid}/cmdline`, 'utf8')).includes('node')) await new Promise(r => setTimeout(r, 10));
  const now = shared.processStartTicks(other.pid);
  assert.match(now, /^\d+$/);
  assert.equal(exited({pid: other.pid, startTicks: now}, await address(root, {})), false);
  // Saved by a new kernel, then by an earlier one that kept no start time.
  for (const owner of [{pid: other.pid, startTicks: String(Number(now) - 1)}, {pid: other.pid}]) {
    assert.equal(exited(owner, await address(root, owner)), true);
    await assertKernelOffline(root);
  }
});
test('a start lock left by a killed start is taken over; other locks are kept', async t => {
  const root = await fixture(t), pid = await deadPid();
  const file = await lock(root, {pid});
  const release = await acquireKernelLock(root, 'runtime-start');
  assert.equal(JSON.parse(await fs.readFile(file, 'utf8')).pid, process.pid);
  await assert.rejects(acquireKernelLock(root, 'runtime-start'), {code: 'KERNEL_BUSY'});
  await release();
  for (const value of [{pid, purpose: 'kernel-update'}, {pid: process.pid}]) {
    await lock(root, value);
    assert.equal(await reclaimStartLock(root), false);
    await assert.rejects(acquireKernelLock(root, 'runtime-start'), {code: 'KERNEL_BUSY'});
  }
  await fs.writeFile(file, '');
  await assert.rejects(acquireKernelLock(root, 'runtime-start'), {code: 'KERNEL_BUSY'});
});
test('simultaneous starts after a killed start: exactly one gets the lock', async t => {
  const root = await fixture(t), pid = await deadPid();
  for (let round = 0; round < 25; round++) {
    await lock(root, {pid});
    const results = await Promise.allSettled(Array.from({length: 8}, () => acquireKernelLock(root, 'runtime-start')));
    const won = results.filter(result => result.status === 'fulfilled');
    assert.ok(won.length <= 1);
    for (const result of results) if (result.status === 'rejected') assert.equal(result.reason.code, 'KERNEL_BUSY');
    if (won.length) await won[0].value();
    else await (await acquireKernelLock(root, 'runtime-start'))();
    assert.deepEqual(await fs.readdir(path.join(root, '.runtime')), []);
  }
});
test('MCP connection receipts use the same check', async t => {
  const root = await fixture(t), id = randomUUID(), directory = path.join(root, '.runtime/mcp-access/clients');
  await fs.mkdir(directory, {recursive: true});
  const save = owner => fs.writeFile(path.join(directory, id + '.json'), JSON.stringify({schemaVersion: 1, id, root, ...owner}));
  await save(shared.processOwner());
  await assert.rejects(assertMcpClientsStopped(root), {code: 'MCP_CLIENTS_ACTIVE'});
  await save({pid: await deadPid()});
  await assertMcpClientsStopped(root);
});
