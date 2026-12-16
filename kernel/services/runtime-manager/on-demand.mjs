// On-demand services: the runtime manager listens on the service's assigned
// port while the service sleeps. The first connection starts the service on a
// private port and is then passed through; an idle service is stopped again.
// Callers keep using the same address, so services need no changes.
import net from 'node:net';

export const portEnvNames = { workspacePort: 'SEED_WORKSPACE_PORT', builderPort: 'SEED_BUILDER_PORT', pdfEditorPort: 'SEED_PDF_EDITOR_PORT' };

export function freePort() {
  return new Promise((resolve, reject) => {
    const probe = net.createServer();
    probe.once('error', reject);
    probe.listen(0, '127.0.0.1', () => {
      const { port } = probe.address();
      probe.close(() => resolve(port));
    });
  });
}

export class ActivationProxy {
  constructor({ name, wake }) {
    Object.assign(this, { name, wake });
    this.active = 0; this.lastActive = Date.now(); this.sockets = new Set(); this.server = null;
  }
  listen(port) {
    this.server = net.createServer(socket => void this.accept(socket));
    return new Promise((resolve, reject) => {
      this.server.once('error', reject);
      this.server.listen(port, '127.0.0.1', () => { this.server.off('error', reject); resolve(); });
    });
  }
  async accept(socket) {
    this.active++; this.lastActive = Date.now(); this.sockets.add(socket);
    let done = false;
    const finish = () => { if (done) return; done = true; this.active--; this.lastActive = Date.now(); this.sockets.delete(socket); };
    socket.once('close', finish); socket.once('error', () => socket.destroy());
    socket.pause();
    let port;
    try { port = await this.wake(); } catch { socket.destroy(); return; }
    if (socket.destroyed) return;
    const upstream = net.connect({ host: '127.0.0.1', port });
    this.sockets.add(upstream);
    upstream.once('connect', () => { socket.pipe(upstream); upstream.pipe(socket); socket.resume(); });
    const close = () => { this.sockets.delete(upstream); socket.destroy(); upstream.destroy(); };
    upstream.once('error', close); upstream.once('close', close); socket.once('close', () => upstream.destroy());
  }
  idleFor(now = Date.now()) { return this.active ? 0 : now - this.lastActive; }
  async close() {
    const server = this.server; this.server = null;
    for (const socket of this.sockets) socket.destroy();
    this.sockets.clear();
    if (server) await new Promise(resolve => server.close(() => resolve()));
  }
}
