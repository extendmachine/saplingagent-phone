// Who owns a saved process ID? Systems reuse IDs, above all Android after it
// kills an app, so an ID that is in use may belong to another program.
// Builtin imports only: maintenance runs a copied kernel. recover.mjs repeats
// this check because recovery must not import project files.
import {readFileSync, statSync} from 'node:fs';

/** Linux start time of a process in clock ticks since boot, or null when unavailable. */
export function processStartTicks(pid) {
  if (process.platform !== 'linux' && process.platform !== 'android') return null;
  try {
    const stat = readFileSync(`/proc/${pid}/stat`, 'utf8');
    // The command name (field 2) may contain spaces and brackets; field 22 is the start time.
    const ticks = stat.slice(stat.lastIndexOf(')') + 2).split(' ')[19];
    return /^\d+$/.test(ticks || '') ? ticks : null;
  } catch { return null; }
}

/** Fields a process saves about itself in an ownership record. */
export function processOwner() {
  const startTicks = processStartTicks(process.pid);
  return {pid: process.pid, ...(startTicks ? {startTicks} : {})};
}

function commandLine(pid) {
  if (process.platform !== 'linux' && process.platform !== 'android') return null;
  try { return readFileSync(`/proc/${pid}/cmdline`, 'utf8'); } catch { return null; }
}

/**
 * True only when the Node process that wrote `record` into `file` is proven gone.
 * Anything uncertain stays false, so two copies never run on one project.
 */
export function ownerExited(record, file) {
  const pid = record?.pid;
  if (!Number.isSafeInteger(pid) || pid <= 0) return false;
  try { process.kill(pid, 0); }
  catch (error) {
    if (error.code === 'ESRCH') return true;
    // The writer ran as the user who owns the file. If that is this user, a process
    // this user may not signal is another program (on Android: another app).
    if (error.code === 'EPERM' && process.getuid) {
      try { if (statSync(file).uid === process.getuid()) return true; } catch { /* Unknown writer. */ }
    }
  }
  if (typeof record.startTicks === 'string') {
    const current = processStartTicks(pid);
    return current !== null && current !== record.startTicks;
  }
  // Records from earlier kernels have no start time. Their writer was always Node.
  const command = commandLine(pid);
  return !!command && !/node/i.test(command);
}
