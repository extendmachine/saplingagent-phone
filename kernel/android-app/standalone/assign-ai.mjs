// Adds, updates or removes the AI of the signed-in account in the project's AI settings.
// Usage: node assign-ai.mjs PROJECT < request.json, only while the project is stopped (Account.java).
// Request: {id, activate, label, engine, protocol, baseUrl, model, contextWindow, maxOutput, apiKey}
// or {remove: id}, which only counts without a profile. Prints {"id": …}. Other schemes the user made are never changed.
import fs from 'node:fs/promises';
import path from 'node:path';

const root = await fs.realpath(process.argv[2]);
const { ConfigurationStore } = await import(path.join(root, 'kernel/services/ai-config/store.mjs'));
const chunks = [];
for await (const chunk of process.stdin) chunks.push(chunk);
const { remove, id, activate, ...profile } = JSON.parse(Buffer.concat(chunks).toString('utf8'));
const store = new ConfigurationStore(root);
const before = await store.state();
const has = wanted => before.profiles.some(item => item.id === wanted);

if (!profile.engine) {
  if (has(remove)) {
    await store.write((data, ledger) => {
      data.profiles = data.profiles.filter(item => item.id !== remove);
      if (data.activeId === remove) data.activeId = data.profiles[0]?.id ?? null;
      ledger.credentials = ledger.credentials.filter(item => item.id !== `ai-${remove}`);
    });
    await fs.rm(path.join(root, 'local-secrets/api-keys', `ai-${remove}.json`), { force: true });
  }
  console.log(JSON.stringify({ id: '' }));
} else if (!id) {
  const after = await store.save({ ...profile, kind: 'api', activate: true });
  console.log(JSON.stringify({ id: after.profiles.find(item => !has(item.id)).id }));
} else {
  // Signing in again uses the same id: conversations belong to a scheme by its id.
  await store.write((data, ledger, changes) => {
    const { apiKey, ...kept } = profile;
    if (!has(id)) data.profiles.push({ ...kept, id, kind: 'api' });
    return store.saveProfile(data, ledger, changes, { ...profile, id, kind: 'api', activate: activate || !has(id) });
  });
  console.log(JSON.stringify({ id }));
}
