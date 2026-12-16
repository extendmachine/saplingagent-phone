import { useEffect, useRef } from 'react';
import { anyAbortSignal } from '../../abort-signal.ts';
import { capturePage, pageUrl, type CaptureRequest } from './capture';
// While the page is hidden it sends no heartbeat and holds no long poll, so
// on-demand backend services can stop (the phone app freezes soon after it
// leaves the screen). It registers again as soon as it is visible.
export function PageContextBridge() {
  const pageId = useRef(crypto.randomUUID());
  useEffect(() => {
    const controller = new AbortController();
    let session: AbortController | null = null;
    let timer: ReturnType<typeof setInterval> | undefined;
    const request = async (signal: AbortSignal, route: string, body?: unknown, timeout = 18000) => {
      const response = await fetch('/api/page/' + route, { method: body === undefined ? 'GET' : 'POST', ...(body === undefined ? {} : { headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) }), signal: anyAbortSignal([signal, AbortSignal.timeout(timeout)]) });
      if (!response.ok) throw new Error('Page bridge unavailable.'); return response.json();
    };
    const heartbeat = (signal: AbortSignal) => request(signal, 'heartbeat', { pageId: pageId.current, url: pageUrl(), title: document.title.slice(0,500), visible: !document.hidden }).catch(() => {});
    const poll = async (signal: AbortSignal) => {
      await heartbeat(signal);
      while (!signal.aborted) {
        try {
          const result = await request(signal, `requests?pageId=${encodeURIComponent(pageId.current)}`);
          const capture = result.request as CaptureRequest | null; if (!capture || signal.aborted) continue;
          let payload;
          try { payload = { snapshot: await capturePage(capture) }; }
          catch (error) { payload = { error: error instanceof Error ? error.message : 'Page capture failed.' }; }
          if (!signal.aborted) await request(signal, 'results', { pageId: pageId.current, requestId: capture.requestId, ...payload });
        } catch {
          if (!signal.aborted) await new Promise<void>(resolve => {
            const finish = () => { clearTimeout(timeout); signal.removeEventListener('abort', finish); resolve(); };
            const timeout = setTimeout(finish, 1000);
            signal.addEventListener('abort', finish, { once: true });
          });
        }
      }
    };
    const stop = () => { session?.abort(); session = null; clearInterval(timer); timer = undefined; };
    const start = () => {
      if (session || controller.signal.aborted) return;
      const current = new AbortController(); session = current;
      const signal = anyAbortSignal([controller.signal, current.signal]);
      timer = setInterval(() => { void heartbeat(signal); }, 4000);
      void poll(signal);
    };
    const visibility = () => { if (document.hidden) stop(); else start(); };
    document.addEventListener('visibilitychange', visibility);
    if (!document.hidden) start();
    return () => { controller.abort(); stop(); document.removeEventListener('visibilitychange', visibility); };
  }, []);
  return null;
}
