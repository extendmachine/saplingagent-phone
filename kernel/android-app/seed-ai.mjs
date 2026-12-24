// Prepare a preset AI configuration for a standalone APK build.
// Usage: node kernel/android-app/seed-ai.mjs KEY_FILE OUTPUT_ROOT
// KEY_FILE is JSON with "api_key" (default preset: MiniMax via Claude Agent).
// SAPLING_AI_ENGINE and SAPLING_AI_PROTOCOL select another engine; the
// ConfigurationStore rejects combinations the engine does not support.
// OUTPUT_ROOT receives local-secrets/{ai-config,api-keys,notes}, written by the
// normal ConfigurationStore so the phone reads it exactly like a saved setup.
// The key ends up inside the APK: keep such APKs private.
import fs from 'node:fs/promises';
import path from 'node:path';
import { ConfigurationStore } from '../services/ai-config/store.mjs';

const [keyFile, output] = process.argv.slice(2);
if (!keyFile || !output) {
  console.error('Usage: node kernel/android-app/seed-ai.mjs KEY_FILE OUTPUT_ROOT');
  process.exit(2);
}
const apiKey = String(JSON.parse(await fs.readFile(keyFile, 'utf8')).api_key || '').trim();
if (!/^[A-Za-z0-9._-]{20,400}$/.test(apiKey)) {
  console.error('The key file has no usable api_key.');
  process.exit(1);
}
const env = process.env;
const preset = {
  engine: env.SAPLING_AI_ENGINE || 'claude', kind: 'api', protocol: env.SAPLING_AI_PROTOCOL || 'anthropic',
  label: env.SAPLING_AI_LABEL || 'MiniMax',
  baseUrl: env.SAPLING_AI_BASE_URL || 'https://api.minimaxi.com/anthropic/v1',
  model: env.SAPLING_AI_MODEL || 'MiniMax-M3',
  contextWindow: Number(env.SAPLING_AI_CONTEXT || 128000),
  maxOutput: Number(env.SAPLING_AI_MAX_OUTPUT || 16384),
  apiKey, activate: true,
};
await fs.mkdir(output, { recursive: true, mode: 0o700 });
const root = await fs.realpath(output);
const state = await new ConfigurationStore(root).save(preset);
// The ledger records the in-app PRoot project path instead of the build path.
const ledgerFile = path.join(root, 'local-secrets/notes/project-secrets.json');
const ledger = JSON.parse(await fs.readFile(ledgerFile, 'utf8'));
ledger.project = { ...ledger.project, root: '/opt/saplingagent/Saplingagent' };
await fs.writeFile(ledgerFile, JSON.stringify(ledger, null, 2) + '\n', { mode: 0o600 });
const active = state.profiles.find(profile => profile.id === state.activeId);
if (!active?.hasKey) { console.error('Preset AI configuration was not saved.'); process.exit(1); }
console.log(`Preset AI: ${active.label} (${active.engine}, ${active.model})`);
