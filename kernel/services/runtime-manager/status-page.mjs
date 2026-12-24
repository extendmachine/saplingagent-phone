import { runtimeLanguageScript } from '../../localization/runtime-messages.mjs';
import { installSelectSheet } from '../../ui/setup/select-sheet.mjs';
export const runtimeStatusPage = `<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title data-i18n="Saplingagent runtime">Saplingagent runtime</title><style>
:root{--bg:#f3f5f1;--card:#fff;--line:#e1e7df;--ink:#1f2a23;--soft:#5d6c62;--faint:#8a968d;--brand:#22694a;--brand-ink:#fff;--brand-soft:#e6f0e8;--danger:#b23b2b;--danger-soft:#fbecea;--ok:#2f9a5d;--warn:#d08b16;--bad:#c8442f;--shadow:0 1px 2px rgba(20,40,28,.05),0 6px 18px rgba(20,40,28,.06);font-family:system-ui,-apple-system,"PingFang SC","Segoe UI",sans-serif;color:var(--ink);background:var(--bg);color-scheme:light dark;-webkit-text-size-adjust:100%}
@media(prefers-color-scheme:dark){:root{--bg:#111613;--card:#1a211d;--line:#2a332e;--ink:#e6ece7;--soft:#a7b4ab;--faint:#7d8a81;--brand:#3f9a6c;--brand-soft:#21352a;--danger:#f08a7b;--danger-soft:#3a2220;--shadow:none}}
*{box-sizing:border-box;-webkit-tap-highlight-color:transparent}body{margin:0;padding:0 0 calc(28px + env(safe-area-inset-bottom))}
svg{width:20px;height:20px;flex:none;fill:none;stroke:currentColor;stroke-width:1.8;stroke-linecap:round;stroke-linejoin:round}
.top{position:sticky;top:0;z-index:5;display:flex;align-items:center;gap:10px;padding:calc(10px + env(safe-area-inset-top)) 16px 10px;background:color-mix(in srgb,var(--bg) 86%,transparent);backdrop-filter:blur(12px);-webkit-backdrop-filter:blur(12px);border-bottom:1px solid var(--line)}
.mark{width:30px;height:30px;border-radius:9px;background:var(--brand);color:#d9f2a6;display:grid;place-items:center;flex:none}.mark svg{width:18px;height:18px;stroke-width:2.2}
.top .brand{font-weight:650;font-size:15px;letter-spacing:-.01em;flex:1;min-width:0;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.top select{font:inherit;font-size:13px;color:var(--ink);background-color:var(--card);border:1px solid var(--line);border-radius:10px;padding:7px 24px 7px 10px;max-width:104px;-webkit-appearance:none;appearance:none;cursor:pointer;background-image:linear-gradient(45deg,transparent 50%,var(--soft) 50%),linear-gradient(135deg,var(--soft) 50%,transparent 50%);background-position:calc(100% - 14px) 52%,calc(100% - 9px) 52%;background-size:5px 5px;background-repeat:no-repeat}
.icon-link{display:grid;place-items:center;width:34px;height:34px;border-radius:10px;color:var(--soft);border:1px solid var(--line);background:var(--card)}
main{max-width:760px;margin:0 auto;padding:14px 14px 0;display:grid;gap:14px}
section{background:var(--card);border:1px solid var(--line);border-radius:18px;padding:18px;box-shadow:var(--shadow);animation:rise .35s ease}
@keyframes rise{from{transform:translateY(8px)}to{transform:none}}
h1{font-size:22px;line-height:1.25;margin:4px 0 2px;letter-spacing:-.02em;overflow-wrap:anywhere}h2{font-size:13px;font-weight:600;color:var(--soft);margin:0 0 12px;letter-spacing:.02em}
.eyebrow{font-size:11px;letter-spacing:.12em;color:var(--faint);font-weight:600}.muted{color:var(--soft);font-size:13px}
.hero-head{display:flex;align-items:flex-start;justify-content:space-between;gap:12px;margin-bottom:16px}.hero-head>div{min-width:0}
.badge{display:inline-flex;align-items:center;gap:7px;white-space:nowrap;font-size:13px;font-weight:600;padding:6px 11px;border-radius:999px;background:var(--brand-soft);color:var(--brand);flex:none}
.badge:before{content:"";width:8px;height:8px;border-radius:50%;background:var(--warn);box-shadow:0 0 0 0 color-mix(in srgb,var(--warn) 50%,transparent);animation:pulse 1.6s infinite}
.badge[data-phase=ready]:before{background:var(--ok);animation:none}.badge[data-phase=failed]:before,.badge[data-phase=lost]:before{background:var(--bad);animation:none}.badge[data-phase=stopped]:before{background:var(--faint);animation:none}
.badge[data-phase=failed],.badge[data-phase=lost]{background:var(--danger-soft);color:var(--danger)}
@keyframes pulse{70%{box-shadow:0 0 0 7px transparent}100%{box-shadow:0 0 0 0 transparent}}
.btn,.tile{font:inherit;display:flex;align-items:center;justify-content:center;gap:9px;border:1px solid var(--line);background:var(--card);color:var(--ink);border-radius:14px;cursor:pointer;text-decoration:none;transition:transform .12s ease,background .2s,box-shadow .2s;position:relative;user-select:none}
.btn{min-height:50px;padding:0 18px;font-size:16px;font-weight:600;width:100%}
.btn.primary{background:var(--brand);border-color:var(--brand);color:var(--brand-ink);box-shadow:0 6px 16px color-mix(in srgb,var(--brand) 28%,transparent)}
.btn.danger{color:var(--danger);background:var(--danger-soft);border-color:transparent;min-height:46px;font-size:15px}
.btn.ghost{min-height:42px;font-size:14px;margin-top:10px}
.grid{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:10px}@media(min-width:620px){.grid{grid-template-columns:repeat(3,minmax(0,1fr))}}
.tile{flex-direction:column;align-items:flex-start;justify-content:space-between;gap:12px;min-height:84px;padding:13px 14px;text-align:left;font-size:14px;font-weight:600;line-height:1.25}
.tile svg{width:22px;height:22px;color:var(--brand);padding:7px;box-sizing:content-box;border-radius:10px;background:var(--brand-soft)}
.btn:active:not(:disabled):not([aria-disabled=true]),.tile:active:not(:disabled){transform:scale(.97)}
:disabled,[aria-disabled=true]{opacity:.42;cursor:default;pointer-events:none}
[aria-busy=true]{opacity:1!important;pointer-events:none}[aria-busy=true]>svg{visibility:hidden}
[aria-busy=true]:after{content:"";position:absolute;width:18px;height:18px;border-radius:50%;border:2.2px solid currentColor;border-right-color:transparent;animation:spin .7s linear infinite}
.tile[aria-busy=true]:after{left:21px;top:20px;color:var(--brand)}.btn[aria-busy=true]:after{right:16px}
@keyframes spin{to{transform:rotate(360deg)}}
:focus-visible{outline:3px solid color-mix(in srgb,var(--brand) 45%,transparent);outline-offset:2px}
#message,#configuration-message{white-space:pre-wrap;overflow-wrap:anywhere;line-height:1.5;font-size:14px;margin:14px 0 0;padding:11px 13px;border-radius:12px;background:var(--brand-soft);color:var(--ink);animation:rise .25s ease}
#message:empty,#configuration-message:empty{display:none}
#configuration-address{width:100%;margin-top:10px;font:13px ui-monospace,monospace;padding:10px;border-radius:10px;border:1px solid var(--line);background:var(--bg);color:var(--ink)}
.stack{display:grid;gap:10px;margin-top:12px}
details{margin-top:14px;font-size:13px;color:var(--soft)}summary{cursor:pointer;list-style:none;display:flex;align-items:center;gap:6px;font-weight:600}summary::-webkit-details-marker{display:none}summary:after{content:"›";transition:transform .2s;font-size:16px}details[open] summary:after{transform:rotate(90deg)}
.note{font-size:13px;line-height:1.6;color:var(--soft);margin:10px 0 0}
table{border-collapse:collapse;width:100%}thead{display:none}caption{text-align:left;font-size:12px;color:var(--faint);padding:0 0 8px}
tbody tr{display:grid;grid-template-columns:auto auto 1fr auto;align-items:center;gap:3px 12px;padding:11px 0;border-top:1px solid var(--line)}tbody tr:first-child{border-top:0}
tbody td{padding:0;font-size:13px;color:var(--soft);white-space:nowrap}
tbody td:nth-child(1){grid-column:1/4;grid-row:1;font-size:15px;font-weight:600;color:var(--ink);overflow:hidden;text-overflow:ellipsis}
tbody td:nth-child(2){grid-column:1;grid-row:2;display:flex;align-items:center;gap:6px}tbody td:nth-child(2):before{content:"";width:8px;height:8px;border-radius:50%;background:var(--faint)}
tbody tr[data-running=true] td:nth-child(2):before{background:var(--ok);box-shadow:0 0 0 3px color-mix(in srgb,var(--ok) 20%,transparent)}
tbody tr[data-sleeping=true] td:nth-child(2):before{background:var(--muted,#8a948f)}
.tile[aria-pressed=true]{outline:2px solid var(--ok);outline-offset:-2px}
tbody td:nth-child(3){grid-column:2;grid-row:2}tbody td:nth-child(3):before{content:"PID ";color:var(--faint)}
tbody td:nth-child(4){grid-column:4;grid-row:1/span 2;font-variant-numeric:tabular-nums;padding:5px 10px;border-radius:9px;background:var(--bg);color:var(--ink)}
tbody td[colspan]{grid-column:1/-1!important;grid-row:auto!important;white-space:normal;font-size:14px;background:none;padding:4px 0;color:var(--soft);font-weight:400}tbody td[colspan]:before{display:none}
dl{display:grid;grid-template-columns:auto 1fr;gap:10px 14px;margin:0;font-size:14px}dt{color:var(--soft)}dd{margin:0;overflow-wrap:anywhere;text-align:right}dd a{color:var(--brand);text-decoration:none}
[hidden]{display:none!important}
@media(min-width:720px){main{padding-top:24px}h1{font-size:28px}}
@media(prefers-reduced-motion:reduce){*{animation:none!important;transition:none!important}}
</style></head><body>
<nav class="top"><span class="mark"><svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 21v-8"/><path d="M12 13c0-4 3-7 7-7 0 4-3 7-7 7zM12 13c0-3.5-2.6-6-6-6 0 3.5 2.6 6 6 6z"/></svg></span><span class="brand">Saplingagent</span><select id="language" data-language aria-label="Language / 语言"><option value="en">English</option><option value="zh">中文</option></select><a class="icon-link" data-help href="/__saplingagent/help" target="_blank" rel="noopener" aria-label="Help / 帮助"><svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="12" cy="12" r="9"/><path d="M9.5 9.5a2.5 2.5 0 1 1 3.5 2.3c-.6.3-1 .9-1 1.6v.6M12 17h.01"/></svg></a></nav>
<main>
<section class="hero"><div class="hero-head"><div><span class="eyebrow" data-i18n="SAPLINGAGENT · PROJECT STATUS">SAPLINGAGENT · PROJECT STATUS</span><h1 id="name" data-i18n="Your project">Your project</h1><span id="version" class="muted" data-i18n="Kernel version: checking…">Kernel version: checking…</span></div><div id="phase" class="badge" role="status" data-i18n="Connecting…">Connecting…</div></div>
<a id="open" class="btn primary" target="_blank" rel="noopener" aria-disabled="true"><svg viewBox="0 0 24 24" aria-hidden="true"><path d="M7 17 17 7M8 7h9v9"/></svg><span data-i18n="Open app">Open app</span></a>
<p id="message" role="status" aria-live="polite"></p></section>
<section><h2 data-i18n="Controls">Controls</h2><div class="grid">
<button id="configure" class="tile" disabled><svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 3v3M12 18v3M3 12h3M18 12h3M5.6 5.6l2.1 2.1M16.3 16.3l2.1 2.1M5.6 18.4l2.1-2.1M16.3 7.7l2.1-2.1"/><circle cx="12" cy="12" r="3.2"/></svg><span data-i18n="Configure AI">Configure AI</span></button>
<button id="package-app" class="tile" hidden><svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 3 20 7.5v9L12 21l-8-4.5v-9z"/><path d="M4 7.5 12 12l8-4.5M12 12v9"/></svg><span data-i18n="Package as app">Package as app</span></button>
<button id="keep-resident" class="tile" type="button" aria-pressed="false" hidden><svg viewBox="0 0 24 24" aria-hidden="true"><path d="M9 3h6M10 3v5l-4 7a3 3 0 0 0 2.6 4.5h6.8A3 3 0 0 0 18 15l-4-7V3"/></svg><span id="keep-resident-label" data-i18n="Keep running: off">Keep running: off</span></button>
<button id="floating-window" class="tile" type="button" aria-pressed="true" hidden><svg viewBox="0 0 24 24" aria-hidden="true"><rect x="3" y="4" width="18" height="16" rx="2"/><path d="M7 8h10v4H7z"/></svg><span id="floating-window-label" data-i18n="AI floating window: on">AI floating window: on</span></button>
<button id="restart" class="tile" disabled><svg viewBox="0 0 24 24" aria-hidden="true"><path d="M20 11a8 8 0 1 0-2.3 5.7"/><path d="M20 4v7h-7"/></svg><span data-i18n="Restart app">Restart app</span></button>
<button id="backend" class="tile" disabled><svg viewBox="0 0 24 24" aria-hidden="true"><rect x="4" y="4" width="16" height="6" rx="1.5"/><rect x="4" y="14" width="16" height="6" rx="1.5"/><path d="M8 7h.01M8 17h.01"/></svg><span data-i18n="Restart backend">Restart backend</span></button>
<button id="logs" class="tile" disabled><svg viewBox="0 0 24 24" aria-hidden="true"><path d="M7 3h7l5 5v13H7z"/><path d="M14 3v5h5M10 13h6M10 17h6"/></svg><span data-i18n="Open logs">Open logs</span></button>
</div>
<p id="configuration-message" role="status" aria-live="polite"></p><input id="configuration-address" hidden readonly aria-label="Configuration address / 配置地址" />
<div class="stack"><button id="reconnect" class="btn ghost" hidden><svg viewBox="0 0 24 24" aria-hidden="true"><path d="M4 12a8 8 0 0 1 13.7-5.7L20 8M20 4v4h-4M20 12a8 8 0 0 1-13.7 5.7L4 16M4 20v-4h4"/></svg><span data-i18n="Reconnect">Reconnect</span></button><button id="stop" class="btn danger" disabled><svg viewBox="0 0 24 24" aria-hidden="true"><rect x="6" y="6" width="12" height="12" rx="2"/></svg><span data-i18n="Stop app">Stop app</span></button></div>
<details><summary data-i18n="About these controls">About these controls</summary><p class="note" data-i18n="Opening setup keeps the app running. Save your work before Save & build; reopen the app after Finish setup.">Opening setup keeps the app running. Save your work before Save & build; reopen the app after Finish setup.</p><p class="note" data-i18n="Closing this browser tab does not stop the project. Use Stop app, or Quit the macOS Dock app. After stopping, reopen your native app to start again.">Closing this browser tab does not stop the project. Use Stop app, or Quit the macOS Dock app. After stopping, reopen your native app to start again.</p></details></section>
<section><h2 data-i18n="Services">Services</h2><table><caption id="observed" data-i18n="Waiting for the runtime…">Waiting for the runtime…</caption><thead><tr><th data-i18n="Service">Service</th><th data-i18n="Process">Process</th><th data-i18n="PID">PID</th><th data-i18n="Assigned port">Assigned port</th></tr></thead><tbody id="services"><tr><td colspan="4" data-i18n="No status received yet.">No status received yet.</td></tr></tbody></table><details><summary data-i18n="What these states mean">What these states mean</summary><p class="note" data-i18n="Running means the owned process has not exited. Ready means startup checks passed; this page does not continuously check service health. Assigned ports do not confirm a healthy listener.">Running means the owned process has not exited. Ready means startup checks passed; this page does not continuously check service health. Assigned ports do not confirm a healthy listener.</p></details></section>
<section><h2 data-i18n="Project">Project</h2><dl><dt data-i18n="Folder">Folder</dt><dd id="folder" data-i18n="Checking…">Checking…</dd><dt data-i18n="App address">App address</dt><dd><a id="address" target="_blank" rel="noopener" data-i18n="Checking…">Checking…</a></dd><dt data-i18n="Control port">Control port</dt><dd id="control-port" data-i18n="Checking…">Checking…</dd></dl></section>
</main>
<script>(${installSelectSheet.toString()})(typeof document!=='undefined'?document:null);
${runtimeLanguageScript()}

const byId=id=>document.getElementById(id);
const controls=['restart','backend','stop','logs'].map(byId);
const expectedRoot = null;
let last=null,pending=false,connected=false,stopped=false,polling=false,timer=null,busyKind=null,reconnecting=false;
let languageSaving=false,languageEpoch=0;
let configuration={phase:'idle'},configurationSubmitting=false,configurationEpoch=0;
function changeLanguage(value){if(value===uiLanguage)return;const text=byId('message').textContent;const key=Object.entries(runtimeMessages[uiLanguage]).find(([,v])=>v===text)?.[0];applyLanguage(value);if(last)render(last);renderConfiguration();if(key)message(t(key));else if(last?.error)message(errorText(last.error))}
async function syncLanguage(){if(languageSaving)return;const epoch=languageEpoch;try{const data=await request('/api/runtime/language',null,1500);if(epoch===languageEpoch&&!languageSaving&&['en','zh'].includes(data.language)&&data.language!==uiLanguage)changeLanguage(data.language)}catch{}}
byId('language').onchange=async()=>{if(languageSaving)return;const value=byId('language').value;languageEpoch++;if(!connected||!last||stopped){changeLanguage(value);return}languageSaving=true;byId('language').disabled=true;try{const data=await request('/api/runtime/language',{language:value});changeLanguage(data.language)}catch{byId('language').value=uiLanguage;message(t('Language could not be saved. Check this runtime and retry.'))}finally{languageSaving=false;byId('language').disabled=false}};
function message(text){byId('message').textContent=text}
function enable(){
  const active=connected&&!pending&&!stopped&&last;
  const configuring=configurationSubmitting||configuration.phase==='starting';
  byId('configure').disabled=!active||configuring;
  byId('restart').disabled=!active||configuring||!last.canRestart;byId('backend').disabled=!active||configuring||!last.canRestart;
  byId('stop').disabled=!active||configuring||!last.canStop;byId('logs').disabled=!active;
  byId('open').setAttribute('aria-disabled',String(!active||last.phase!=='ready'));byId('reconnect').disabled=pending;
  // Waiting states: the pressed control shows a spinner until its request settles.
  for(const id of ['restart','backend','stop','logs'])byId(id).setAttribute('aria-busy',String(pending&&busyKind===id));
  byId('configure').setAttribute('aria-busy',String(configuring));byId('reconnect').setAttribute('aria-busy',String(reconnecting));
}
function render(s){
  byId('name').textContent=s.projectName||t("Your project");document.title=(s.projectName||'Saplingagent')+t(" · Runtime");
  byId('version').textContent=t("Kernel ")+(s.kernelVersion||t("version unavailable"))+(s.aiConnection==='external-mcp'?t(" · External AI / MCP"):'');
  byId('folder').textContent=s.applicationRoot||t("Unavailable");byId('control-port').textContent=s.ports?.runtimeManagerPort||t("Unavailable");
  const url=s.url&&new URL(s.url);const valid=url&&url.protocol==='http:'&&url.hostname==='127.0.0.1';
  byId('address').textContent=valid?s.url:t("Unavailable");for(const id of ['address','open']){if(valid)byId(id).href=s.url;else byId(id).removeAttribute('href')}
  const phases={starting:t("Starting"),connecting:t("Connecting AI"),preparing:t("Preparing"),stopping:t("Stopping"),ready:t("Ready"),failed:t("Needs attention"),stopped:t("Stopped")};
  byId('phase').textContent=phases[s.phase]||t("Checking");byId('phase').setAttribute('data-phase',s.phase||'checking');byId('observed').textContent=t("Last observed: ")+new Date().toLocaleTimeString();
  const rows=s.services.map(service=>{const row=document.createElement('tr');row.setAttribute('data-running',String(!!service.running));const port=Number.isInteger(service.port)?String(service.port):service.healthCheck==='process'?t("None (worker)"):t("Not assigned");const state=service.running?t("Running")+(Number.isInteger(service.rssMb)?' · '+service.rssMb+' MB':''):service.sleeping?t("Sleeping (starts on use)"):t("Exited");row.setAttribute('data-sleeping',String(!!service.sleeping));for(const value of [service.name,state,service.pid||'—',port]){const cell=document.createElement('td');cell.textContent=value;row.appendChild(cell)}return row});
  if(!rows.length){const row=document.createElement('tr'),cell=document.createElement('td');cell.colSpan=4;cell.textContent=t("No managed services are running.");row.appendChild(cell);rows.push(row)}byId('services').replaceChildren(...rows);
}
async function request(route,body,timeout=5000){const response=await fetch(route,{method:body?'POST':'GET',cache:'no-store',headers:body?{'Content-Type':'application/json'}:undefined,body:body?JSON.stringify(body):undefined,signal:AbortSignal.timeout(timeout)});const data=await response.json();if(!response.ok)throw Object.assign(Error(data.error?.message||t("The operation could not be completed.")),{code:data.error?.code});return data}
const openedConfigurations=new Set();
function openConfigurationHere(url){
  const key='saplingagent-configuration-opened:'+(configuration.id||url.href);
  if(openedConfigurations.has(key))return false;openedConfigurations.add(key);
  try{if(sessionStorage.getItem(key))return false;sessionStorage.setItem(key,'1')}catch{}
  setTimeout(()=>location.assign(url.href),300);return true;
}
function renderConfiguration(){
  const address=byId('configuration-address');address.hidden=true;address.value='';
  let text='';
  if(configuration.phase==='starting')text=t(configuration.slow?'Setup is still preparing. Keep waiting or inspect logs/project-launcher; do not start another installer.':'Preparing the AI configuration page…');
  else if(configuration.phase==='failed')text=t('Could not open AI configuration. Check logs/project-launcher, then retry Configure AI or run bash Saplingagent.sh configure.')+'\\n'+(configuration.error?.code||'CONFIGURATION_START_FAILED');
  else if(configuration.phase==='ready'){
    let url;try{url=new URL(configuration.url)}catch{}
    if(url&&url.protocol==='http:'&&url.hostname==='127.0.0.1'&&url.port&&url.pathname==='/'&&!url.search&&!url.hash&&!url.username&&!url.password){
      address.value=url.href;address.hidden=false;
      text=t(configuration.browserRequested?'Requested AI setup in your default browser. If no window appears, copy the address below into a new tab.':'Setup is ready, but the browser could not open. Copy the address below into a new tab.');
      // No external browser (Android app WebView, headless host): open setup here once per request.
      if(!configuration.browserRequested&&openConfigurationHere(url))text=t('Opening AI setup on this page…');
    }
  }
  byId('configuration-message').textContent=text;enable();
}
async function syncConfiguration(){
  if(configurationSubmitting)return;const epoch=configurationEpoch,instance=last?.instanceId;
  try{const result=await request('/api/runtime/configuration');if(epoch!==configurationEpoch||instance!==last?.instanceId||pending||stopped)return;if(result.configuration&&['idle','starting','ready','failed'].includes(result.configuration.phase)){configuration=result.configuration;renderConfiguration()}}
  catch{if(configuration.phase==='starting')byId('configuration-message').textContent=t('Setup status is unavailable. Reconnect before retrying; the launcher may still be preparing.');}
}
async function configureAI(){
  if(!connected||!last||pending||configurationSubmitting||configuration.phase==='starting')return;
  configurationEpoch++;configurationSubmitting=true;configuration={phase:'starting'};renderConfiguration();
  try{const result=await request('/api/runtime/configuration/open',{instanceId:last.instanceId});configuration=result.configuration;renderConfiguration()}
  catch(error){if(error.code){configuration={phase:'failed',error};renderConfiguration()}else{configuration={phase:'starting'};byId('configuration-message').textContent=t('Setup status is unavailable. Reconnect before retrying; the launcher may still be preparing.')}}
  finally{configurationSubmitting=false;enable();schedule()}
}
function schedule(){clearTimeout(timer);if(!stopped&&!document.hidden)timer=setTimeout(update,2000)}
async function update(){
  if(pending||polling||stopped){schedule();return}polling=true;
  try{const s=await request('/api/runtime/status',null,3000);if(pending||stopped)return;if(!s.instanceId||!Array.isArray(s.services))throw Error(t("Invalid status"));if(expectedRoot&&s.applicationRoot!==expectedRoot)throw Object.assign(Error(t("This port now belongs to a different project. Reopen the original project’s native app; its address may have changed.")),{code:'ROOT_CHANGED'});const previous=last,wasConnected=connected,changed=last&&last.instanceId!==s.instanceId;if(changed)configuration={phase:'idle'};last=s;connected=true;render(s);void syncLanguage();await syncConfiguration();byId('reconnect').hidden=true;if(changed)message(t("A new runtime is connected. Review its status before using the controls."));else if(s.error)message(errorText(s.error));else if(s.phase==='ready'&&(!wasConnected||previous?.error||previous?.phase!=='ready'))message(t("Startup checks passed. Open app to continue."));}
  catch(error){if(pending||stopped)return;connected=false;byId('phase').textContent=error.code==='ROOT_CHANGED'?t("Different project"):t("Connection lost");byId('phase').setAttribute('data-phase','lost');byId('reconnect').hidden=false;message(error.code==='ROOT_CHANGED'?error.message:t("Cannot reach this runtime. Stopped is not confirmed. Reopen your native app if needed, then reconnect; the table shows the last observed state."));}
  finally{polling=false;reconnecting=false;enable();schedule()}
}
async function action(kind){
  if(pending||!connected||!last)return;pending=true;busyKind=kind==='all'?'restart':kind;clearTimeout(timer);enable();
  const instanceId=last.instanceId;message(kind==='stop'?t("Stopping owned project services. Waiting for confirmed exit…"):kind==='logs'?t("Opening this project’s logs folder…"):t("Restart requested. Waiting for service status…"));
  try{
    if(kind==='stop'){
      const result=await request('/api/runtime/stop-and-wait',{instanceId},120000);
      if(result.stopped!==true||result.instanceId!==instanceId)throw Error(t("Stop was not confirmed by the expected runtime."));
      stopped=true;connected=false;last={...last,phase:'stopped',services:last.services.map(s=>({...s,running:false}))};render(last);byId('reconnect').hidden=false;message(t("Stopped: all managed project services exited. Reopen your native app to start again."));
    }else if(kind==='logs'){await request('/api/runtime/open-logs',{instanceId});message(t("Requested the project logs folder in Finder or Explorer. Logs remain in your project’s logs folder."));}
    else{await request('/api/runtime/restart',{scope:kind==='backend'?'backend':'all',instanceId});message(t("Restart accepted. This page will show the next startup result."));}
  }catch(error){message(kind==='stop'?t("Stop not confirmed. ")+errorText(error)+t(" Reconnect to check the runtime before retrying."):errorText(error));if(kind==='stop'){connected=false;byId('phase').textContent=t("Stop unconfirmed");byId('phase').setAttribute('data-phase','lost');byId('reconnect').hidden=false;}}
  finally{pending=false;busyKind=null;enable();schedule()}
}
byId('configure').onclick=()=>configureAI();
// Android standalone app only: opens its native dialog to package this project as a new app.
// Android has no folder opener, so Open logs is hidden there.
if(typeof window!=='undefined'&&window.SaplingagentAndroid&&typeof window.SaplingagentAndroid.packageApp==='function'){byId('package-app').hidden=false;byId('package-app').onclick=()=>window.SaplingagentAndroid.packageApp();byId('logs').hidden=true;}
// Android only switches. "Keep running" skips the automatic stop after 30 minutes in the background;
// the floating window shows what the AI does in other apps. Older APKs lack the second one.
for(const [id,get,set,name] of [['keep-resident','keepResident','setKeepResident','Keep running'],['floating-window','floatingWindow','setFloatingWindow','AI floating window']]){const app=typeof window!=='undefined'&&window.SaplingagentAndroid;if(!app||typeof app[get]!=='function')continue;const tile=byId(id),label=byId(id+'-label');const show=()=>{const on=!!app[get]();const key=name+(on?": on":": off");label.setAttribute('data-i18n',key);label.textContent=t(key);tile.setAttribute('aria-pressed',String(on));};tile.hidden=false;tile.onclick=()=>{app[set](!app[get]());show();};show();}
byId('restart').onclick=()=>action('restart');byId('backend').onclick=()=>action('backend');byId('stop').onclick=()=>action('stop');byId('logs').onclick=()=>action('logs');byId('reconnect').onclick=()=>{stopped=false;reconnecting=true;enable();message(t("Reconnecting…"));void update()};
document.addEventListener('visibilitychange',()=>{
  clearTimeout(timer);
  if(!document.hidden&&!stopped&&!pending&&!polling)void update();
});
if(!document.hidden)void update();
</script></body></html>`;

export function renderRuntimeStatusPage(manager) {
  const root = JSON.stringify(manager.state().applicationRoot).replaceAll('<', '\\u003c');
  return runtimeStatusPage.replace('const expectedRoot = null;', () => `const expectedRoot = ${root};`);
}
