# Multi-AI task management

> English translation of committed project records. Historical task statuses below retain their original time and scope. Live development ownership/progress are authoritative in the original project's .worktrees/coordination when present. This candidate does not assert human acceptance or branch synchronization.

TASK018 three-branch snapshot: The user has completed the test of the previous delivery 64366886afbc0988669397dd2e793344450e9216, and clearly retains only the main pure AI chat, testcode user test page, and release client version (currently the same as main). Tested installer/exit cleanup/README is classified into main, and the front-end is still empty App and single chat; testcode80cb9eb retains the user evolution component. This time, only synchronize the branch description and records, and do not change the tested business. Historical temporary branch names are only used for source tracing, and the current available branches are subject to the three-branch agreement and Git refs.

## Coordinate information

- Current task/coordinator: TASK-20261009-018 / Codex/root; execution and Git results in the original main project.worktrees/coordination/AI_TASKS.md, TODO.md.
- Current branch roles: main (pure AI chat and installation), testcode (user test page), release (customer version, currently main and submission).
- At present, the authoritative coordination directory of the machine is transferred to the detached HEAD according to the requirements of the user's three branches, and the position remains unchanged; this user clearly requires the default practice of long-term retention of the coordination branch, and does not build a second index.
- The current main working directory continues to testcode; the customer obtains main/release. This file is a source code delivery snapshot, and new users do not inherit the developer's historical task authorization. Customer packaging will initialize the recipient status.
- Tested source: 64366886afbc0988669397dd2e793344450e9216; attributed to collection and c626fb64febcf53596218372d9fe0fe92cab8945; Subsequent document submission only corresponds to this clear branch sorting requirements.

## Rules of use

1. Before modification, read the project goal, progress and authoritative task records according to the rule index; read-only discussion does not need to be registered.
2. Each modification uses a unique task number, which is in charge of a master execution AI; the overlapping range is serially coordinated.
3. Git tasks use independent branches, and parallel modifications use independent Worktree; non-Git projects are not applicable to truthmarking.
4. The project-level handover without actual microservices is written in this document, and false services are not created.
5. Follow-up tasks are carried out synchronously with acceptance, submission and main in accordance with Rules 04, 09 and 14.

## Snapshot of historical tasks

The following is to keep the state of the original execution period; TASK018 user test, collection and temporary branch deletion have replaced the old current status such as "main not approved".

|Task number|Execute AI|Microservices/functions|Branch| Worktree |Allow to modify the scope|It is forbidden to modify the scope|The latest submission|State|The last update|The next step|
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| TASK-20261009-001 | Codex |Standard introduction and project initialization|Not applicable (non-Git)|Not applicable|Specification package, root status, docs, security skeleton|Source directory, business implementation, external deployment|Nothing|Completed| 2026-10-09 |Follow-up product specifications build separate tasks|
| TASK-20261009-002 | Codex |SeedAgent Concept, Architecture and Catalog Planning|Not applicable (non-Git)|Not applicable|Root project status, AGENTS supplement, front/backend/directory description, services index, docs, ignore|Rules text and attachments, business code, actual script, dependency, credentials, cloud, external deployment|Nothing|Completed| 2026-10-09 |After refine the first version of the scene, build another implementation task.|
| TASK-20261009-003 | Codex |Front-end layout preview|Not applicable (non-Git)|Not applicable|Front/, front-end handover, root status, docs, AGENTS status supplement and services index|Backend/, public rules, credentials, cloud, real AI call|Nothing|It has been replaced by new needs.| 2026-10-09 |History is reserved; see TASK-004 for now|
| TASK-20261009-004 | Codex |Simplify the entrance of single-page dialogue|Not applicable (non-Git)|Not applicable|Front/, root target and state, docs, services index|Backend/, rules, credentials, cloud, real AI|Nothing|To be tested manually (single-page experience)| 2026-10-09 |Users view minimalist pages|
| TASK-20261009-005 | Codex/root |Agent kernel and integration|Non-Git|Not applicable|backend/agent-runtime, contracts, config, scripts, root status, docs, local-secrets local running credentials|Rules, private directory for other tasks, cloud, release|Nothing|Realization and self-examination completed, waiting for manual experience| 2026-10-09 |Real integration passed; see the corresponding service ai-tasks for handover|
| TASK-20261009-006 | Codex/mcp |MCP and Project Skills|Non-Git|Not applicable| backend/mcp-runtime、.agents/skills |Rules, private directory for other tasks, cloud, release|Nothing|Realization and self-examination completed, waiting for manual experience| 2026-10-09 |Real integration passed; see the corresponding service ai-tasks for handover|
| TASK-20261009-007 | Codex/workspace |Session and preference storage|Non-Git|Not applicable| backend/workspace |Rules, private directory for other tasks, cloud, release|Nothing|Realization and self-examination completed, waiting for manual experience| 2026-10-09 |Real integration passed; see the corresponding service ai-tasks for handover|
| TASK-20261009-008 | Codex/workspace |Page candidate construction and recovery|Non-Git|Not applicable|backend/app-builder (processed sequentially with 007)|Rules, private directory for other tasks, cloud, release|Nothing|Realization and self-examination completed, waiting for manual experience| 2026-10-09 |Real integration passed; see the corresponding service ai-tasks for handover|
| TASK-20261009-009 | Codex/frontend |Real streaming chat front-end|Non-Git|Not applicable| front/ |Rules, private directory for other tasks, cloud, release|Nothing|Realization and self-examination completed, waiting for manual experience| 2026-10-09 |Real integration passed; see the corresponding service ai-tasks for handover|
| TASK-20261009-010 | Codex/root |Full authority Agent and integrated coordination|Non-Git|Not applicable|backend/agent-runtime, public contracts/config/scripts, root status and docs|Public rules text, user business components, private directory of other tasks, cloud/release|Nothing|Realization and self-examination completed, waiting for manual experience| 2026-10-09 |It has been transferred; see the corresponding service ai-tasks for handover|
| TASK-20261009-011 | Codex/mcp |Full authority MCP and Skills|Non-Git|Not applicable| backend/mcp-runtime、.agents/skills |Root status/docs/contracts, other services, user business components|Nothing|Realization and self-examination completed, waiting for manual experience| 2026-10-09 |It has been transferred; see the corresponding service ai-tasks for handover|
| TASK-20261009-012 | Codex/workspace |Full-authorized file execution and manual recovery|Non-Git|Not applicable| backend/app-builder |Root status/docs/contracts, other services, user business components|Nothing|Realization and self-examination completed, waiting for manual experience| 2026-10-09 |It has been transferred; see the corresponding service ai-tasks for handover|
| TASK-20261009-013 | Codex/frontend |Full authority tool progress copywriting|Non-Git|Not applicable|front/chat/ChatPanel.tsx tool label, front service description and handover|User App/features/styles, other services/root documents|Nothing|Realization and self-examination completed, waiting for manual experience| 2026-10-09 |It has been transferred; see the corresponding service ai-tasks for handover|

| TASK-20261009-014 | Codex/root |Git version saving and original baseline verification|Testcode (user-specified)|Current project catalog|.git, root status/AGENTS special supplement, Git description; current public code storage|Business source code change, real credentials/data/log storage, remote push|Nothing|Version saving self-test completed| 2026-10-09 |The two branches are saved according to the verified source; SHA see git log|

## New task filling format

```text
Task number: generated by date and serial number
Execution AI: Task Master Executor
Microservices or functions: actual task objects
Source requirements: current explicit authorization
Branch and Worktree: Actual location, non-Git marking is not applicable
Authoritative Index and Coordinator: Positioning according to Rule 14
Allowed and prohibited scope of modification: specific file or directory
Latest submission: actual submission, not yet submitted, indicate no
Status, start date, last update, next step: fill in according to the actual progress
Handover location: service tasks in its ai-tasks; project-level tasks in this document
```

## Project-level task record

### TASK-20261207-001 — Android 本机运行

- 执行 AI / 协调与权威索引：Codex，当前独立检出根目录的本文件。
- 功能与授权：按用户要求从 v1.0.3 拉取源码并在当前文件夹实现 Android 第一阶段，使用 ARM64 Termux + PRoot Debian 验证本机项目、网页、后端和 Codex。
- 分支与工作目录：`feat/kernel-android-termux`，`/Users/xty/Desktop/projctworks/25.3手机版本`。基线 `ea168af3`。
- 范围：内核 Android 启动入口、设备条件检查、测试、安装文档与本地候选包。原仓库、既有凭据、其他平台实现细节和上游发布不在范围内。
- 状态：2026-12-07 实现和模拟器自测通过，待物理设备与真实账号验收。候选提交以当前功能分支及包中 delivery.json 为准。
- 交接：本记录及内核 Android 合同和部署说明。

### TASK-20261207-002 — Android WebView request compatibility

- Execute AI / authority: Codex, current checkout's root AI_TASKS.md.
- Function and scope: frontend browser cancellation compatibility and focused regression coverage following Android 14 emulator WebView 113 evidence. The session, status, title and page-context requests use the existing routes.
- Branch / working directory: `feat/kernel-android-termux`, `/Users/xty/Desktop/projctworks/25.3手机版本`. Assigned 2026-12-07. No off-device changes.
- Status: implemented; frontend tests, build and Android WebView history/follow-up passed. Candidate revision is recorded by the branch and Android package. Handover: this record and the frontend contract.

### TASK-20261207-003 — Android launcher APK and phone acceptance

- Execute AI / authority: Codex, current checkout's root AI_TASKS.md.
- Authorization and scope: implement, sign locally and install a Saplingagent APK with a desktop icon and access to the existing phone project. Diagnose the phone failure and verify the launcher with the installed Grok configuration.
- Working directory and branch: `/Users/xty/Desktop/projctworks/25.3手机版本`, `feat/kernel-android-termux`, starting from `80c52b8`. Scope includes Android launcher source, APK build, device setup, diagnostics and documentation. Existing user credentials and conversations remain private.
- Status: implemented, signed and installed on the OnePlus device. Native WebView, Grok reply, foreground return and post-stop cold launch passed. Source stays on this local candidate branch. Handover: [Android launcher build and setup](kernel/android-app/README.md).

### TASK-20261207-004 — Android reconnect and startup status

- Execute AI / authority: Codex, current checkout's root AI_TASKS.md.
- Scope: diagnose the intermittent Android startup screen, distinguish a delayed loopback response from a stopped project, and locally build and install the updated launcher on the connected phone.
- Branch and baseline: `feat/kernel-android-termux` from `648d434`, current independent checkout. Scope is the Android launcher, its policy test, and related documentation.
- Status: built, signed and installed as Android version code 3. JVM policy tests, Android slow-response/reconnect fixture, and OnePlus foreground return passed. Handover: kernel/android-app/README.md.

### TASK-20261207-005 — Standalone Android APK

- Execution AI / authority: Codex, current checkout's root AI_TASKS.md.
- Authorization and scope: build and test a signed Saplingagent APK that hosts its own ARM64 Debian runtime and local project without a separate Termux app. Scope covers the Android launcher, build and runtime packaging, related contracts and documentation, and local device acceptance.
- Branch / checkout: `feat/kernel-android-termux`, current checkout, starting from `2ea7366`. Keep existing Termux project data and the upstream repositories intact.
- Status: emulator and OnePlus verification passed for APK startup and Grok. On the OnePlus, the new project imported the approved Grok access snapshot, completed a real turn and wrote, read and removed a temporary file. The old launcher was uninstalled from the owner's phone profile after these checks. The new launcher, Grok readiness and the test session were verified afterward. Termux and its private project were retained. Handover: [standalone APK](kernel/android-app/README.md).

### TASK-20261208-001 — Android app-only access, version code and AI wake lock

- Execution AI / authority: Claude Code, current checkout's root AI_TASKS.md. Owner request 2026-12-08.
- Scope: require an app-owned client secret for loopback browser requests when the standalone APK provides one (runtime-manager gateway/control, agent-runtime, ai-config and kernel maintenance pages); derive the APK versionCode from the kernel version; hold the Android wake lock while AI runs and show an in-page keep-screen-on reminder. Files: kernel/contracts, kernel/services/runtime-manager, kernel/services/ai-config, kernel/worker.mjs, kernel/launcher/manager.mjs, backend/agent-runtime, front/, kernel/android-app, related contracts/docs and kernel/manifest.json.
- Out of scope: Termux launcher access model, desktop behaviour without the secret, notification permission (explanation only), APK project upgrade (owner: one kernel per standalone install), main/release synchronization.
- Branch / checkout: `feat/kernel-android-termux`, current checkout, starting from `44aabe6`.
- Status: implemented and self-checked on the host; APK built and installed on the OnePlus over the existing app (data kept), startup and screen-off wake-lock check passed. AI-run wake lock and fresh-install access check pending; Grok token expired (see TODO.md). Handover: [Android launcher README](kernel/android-app/README.md).

### TASK-20261009-014

- Execute AI: Codex/root, 2026-10-09; Project-level Git save tasks, no microservice business changes.
- Original requirements: the current code is saved to testcode, and the original unmodified version is saved to main. The user authorizes the initialization of the local Git and these two branches, and does not authorize the remote push.
- Practical operation: Initialize Git in testcode, prepare all current public source code, rules, Skills, lock files and documents; exclude real credentials, data/sessions, logs, snapshots, dependencies, environments and construction products.
- Source code retention: App, user clock/file bar/screenshot and all front-end and back-end codes are the same; only Git facts and instructions are synchronized. The current saved submission will be checked by git log.
- Baseline verification: There is no Git history before; existing snapshots and successful native patches jointly provide recovery sources. The user has confirmed that main is "a single chat version before AI adds its own functions in the web page". The front-end 15 items come from the baseline of 5d8cf4fc-b63a-47e7-a700-a464099478ea, and SHA256 is consistent one by one; 9 back-end and shared contracts are reversed according to the successful native patch 493→433→426→414, and 22 hunk uniquely match and consistent with the independent verification hash; 4 service/interface instructions are restored according to 623→583→493. The back-end retains the user's authorized Full Access kernel, removes the file bar API and checked-write; does not rebuild the earlier protected kernel.
- Read-only assistance: Codex/workspace check snapshots and .cache, no writing. The root index is the only authority. There are no other modifiers, Worktree or source branches at present.
- Current status: Source code saving and baseline recovery self-test completed; this file is saved with this branch, and the specific submission SHA is checked by git log. The recovery version of 32 isolation/protocol tests and TypeScript/Vite construction passed; the current testcode business source code is as it is, and the submission audit excludes real secrets, data, logs, dependencies and construction products.
- Rules: 02/04/05/06/09/14, standard 2026-09-29.1; the next step is to check the two-branch tree and submit; this time, no remote push.


### TASK-20261009-001

- Execution AI / Creation Date: Codex / 2026-10-09 (America/Los_Angeles).
- Original requirement: read the user-specified local specification README, and introduce all the rules and their templates into this project.
- Acceptance: complete controlled file replication, consistent rules, clear source project history, initialization status and HTML documents, security skeleton validity.
- Pre-copy facts: the target is empty, no code, service, interface, database, environment, log, credentials, Git or existing tasks.
- Project fact: The user requires the same Agent working page to adapt to the user for a long time and improve it on a basis; the interface adopts a canvas layout similar to ComfyUI.
- Authorization boundary: specification introduction and necessary initialization; previous architecture and technology stack suggestions do not constitute business implementation authorization.
- Branch / Worktree / Latest Submission: Not applicable / Not applicable / None, this project is not Git.
- Authoritative Index / Coordinator: Root AI_TASKS.md, TODO.md / Codex during execution.
- Actual modification: 37 specification files; customized FINAL_GOAL.md, TODO.md, AI_TASKS.md, docs three HTML and local empty general ledger.
- Modification is prohibited: source specification directory, other projects, global configuration, business implementation, platform upload and deployment.
- Key decisions: rules, AGENTS, CLAUDE, README, gitignore and the description skeleton are kept as it is; the status and documents are rebuilt according to the project; there is no actual service, so the service sample directory is not created.
- Checks have been performed: 37 files in the replication stage are consistent by byte; the initialization list is consistent, 30 uncustomized files are consistent with the source, rules 19 files are consistent by byte, the entrance chain, project status, 3 HTML structure and local links, neglect items, JSON and empty credential lists, 700/600 permissions and ZIP CRC checks are all passed.
- Tool attachment: Clawtask ZIP is copied as it is, SHA-256 is 92a1d30fb46975bcf18be30d5700b7f4cf8a6256d539a6c4aaed583b86f70503; unzipped execution, running Demo, uploading or deployment.
- User confirmation: specification replication and initialization have been authorized; no business implementation, Git creation or external release authorization.
- Unverified: business interaction, real credentials use, runtime, interface, deployment and layout optimization effect; there is no business to test at present.
- Source: Local specification README specified by the user. The terminology data comes from the official page previously checked on 2026-10-09 in this dialogue: https://support.comfy.org/articles/7675456845-the-comfyui-interface and https://reactflow.dev/learn/concepts/terms-and-definitions. For conceptual reference only, it does not represent selection or access.
- Current status: Completed; This is a non-Git specification document task, and there are no agreed manual test items. Realization and completion of self-inspection do not represent manual business acceptance or main synchronization.
- Next step: no legacy items this time; follow-up new tasks read the project status first, and clarify the canvas object and product specifications.

### TASK-20261009-002

- Execute AI / Date: Codex / 2026-10-09, America/Los_Angeles.
- Original requirements: record the user's eight SeedAgent ideas, give a plan, sort out the front-end and back-end and document catalogs; do not write code first, and do not process the cloud first.
- Scope of authorization: goal and demand persistence, architecture and deployment packaging design, directory skeleton and documentation.
- Catalog basis: the user clearly requires the front-end front/, back-end backend/, document docs/; the services/ sample path takes precedence over the rules, and the services/ is kept as the service index, and the duplicate implementation is not established.
- Task nature: project-level architecture planning, no existing business service code, no cross-service implementation tasks.
- Acceptance: Eight requirements are traceable, stable dialogue and modifiable regional isolation, MCP self-extended link and startup packaging boundaries are clear, the directory is explained and there is no executable code.
- Prohibited scope: public rules body and attachments, actual code and script, dependency installation, credentials change, cloud, platform deployment and Git initialization.
- Branch / Worktree / Latest Submission: Not Applicable / Not Applicable / None; Non-Git, Root Index and TODO are authoritative records.
- Current status: Completed; non-Git design document tasks, no agreed pending manual test items.

- Modified files: FINAL_GOAL.md, TODO.md, AI_TASKS.md, AGENTS.md Project Supplement, .gitignore, services/README.md, docs four HTML; new front/, backend/, contracts/, config/, data/, assets/, snapshots/, scripts/, packaging/ internal description documents.
- Key decisions: follow the front/backend path of the current user; the service directory only has planning documents; stable chat is independent of the modifiable canvas, and other UIs allow the source code to evolve; the seed presets the first set of read, write and recovery capabilities; the offline seed and online guidance are clearly distinguished.
- Official information: assistant-ui https://www.assistant-ui.com/docs, React Flow https://reactflow.dev/learn, MCP https://modelcontextprotocol.io/docs/2026-07-28/develop/build-server, 2026-10-09 public documents have been checked, no need to log in; the corresponding REFERENCES.md and docs/references.html have been saved, and the dependency has not been installed.
- Unverified: actual operation, isolated execution, hot update, interface, packaging, cross-platform startup and long-term adaptation effect. There is no business code to verify this time.
- Follow-up tasks: determine the first version of the scene and platform in the new task, clarify the seed distribution, and then implement it according to the authorization; the cloud is still postponed.

- SELF-EXECTION HAS BEEN PERFORMED: THERE ARE 8 ITEMS IN THE USER'S ORIGINAL TEXT BLOCKS; THE STRUCTURE AND NAVIGATION OF 4 HTML ARE CORRECT; THERE ARE SERVICE, CONTRACT, DEPLOY, REFERENCES AND HANDOVER DIRECTORIES IN 4 PLANNING SERVICES; FRONT-END AND BACK-END DIRECTORY MAPPING AND OVERLOOKING ITEMS ARE CORRECT; RULES AND CREDENTIAL DIRECTORY HAS NOT CHANGED; NO EXECUTABLE CODE HAS BEEN CREATED.
- Final scope: a total of 72 documents/standard files, 35 new documents, and 9 existing files modified. Basic dialogue, MCP, self-modification and script only have plans and have not been implemented.
- Acceptance: The completion of document and structure self-inspection does not represent the completion of product operation, manual business testing, main synchronization or release.
- Follow-up: Implement separate tasks; there are no residual items in this record and program tasks.

### TASK-20261009-003

Historical description: The original layout is replaced by the user's latest simplified requirements; the following records retain the results at that time, and the current page and acceptance shall be subject to TASK-20261009-004.

- Requirements: Build the front-end page according to the plan, look at the layout first, and don't write the back-end.
- Execution AI / Date: Codex / 2026-10-09.
- Authorization: React front-end, in-project dependency, front-end development preview, sample interaction, appropriate verification and document synchronization.
- Prohibited: backend/, rules, credentials, cloud, model API and real MCP; do not automatically initialize Git.
- Acceptance: Stable chat area, free canvas and isolation panel can be presented; basic drag zoom, add panel and preview operations are available; clear demonstration status, do not claim that the real AI has been connected.
- Branch / Worktree / Latest Submission: Not Applicable / Not Applicable / None; Non-Git, Root Index and TODO Authority.
- Current status: realization and self-inspection are completed, waiting for manual experience layout; handover at front/ai-tasks/TASK-20261009-003.md.
- Results: React page, stable chat packaging, drag/adjustable canvas, four types of panels, task synchronization, theme and browser saving; unwritten backend.
- Verification: TypeScript/Vite build and desktop/narrow window browser interaction passed; running error 0; see handover for details.
- Delivery: http://127.0.0.1:5173/; instructions docs/frontend-preview.html, screenshot docs/images/seedagent-front-preview.png.
- Pending manual: layout, information density and interactive experience feedback; no business acceptance, Git submission or main synchronization record.

### TASK-20261009-004

- User requirements: Initially, there is only a single web page and a dialog box, and the canvas, navigation or functional components are not preset; then modify the page and add content through AI dialogue.
- Execution AI: Codex, 2026-10-09; single task, non-Git, no branch/commit/Worktree.
- Scope: front-end simplification, removal of old demo source code/dependence, goal and description synchronization, browser verification; do not write back-end or real model calls.
- Status: Realization and self-examination completed, waiting for single-page experience; handover front/ai-tasks/TASK-20261009-004.md.
- Result: Only the single-page chat is retained, and the old demo source code and React Flow are removed; the old browser data is retained.
- Verification: construction, desktop/narrow screen input sending, refresh and blank status check; the page has no actual self-modification ability.

### TASK-20261009-005 to 009

- User authorization: try to access the back-end, choose the real AI dialogue operation mode, build MCP and Skills, and pursue smooth usability. Keep the starting point of a single page.
- Root005 is responsible for coordination and integration; 006 MCP/Skills; 007 workspace; 008 app-builder; 009 front-end. Sub-catalogs are not overlapping and parallel.
- The back-end uses the local machine to log in to Codex official App Server; do not publish the cloud, do not initialize Git.
- Acceptance: real streaming conversation and continuation, cancellation, error recovery, project MCP discovery and call, Skills discovery, controlled page change/verification/restore, session local persistence.
- Do not claim that the performance or function meets all the capabilities of Codex; it is defined by real end-to-end results.
- Final result: four back-end responsibilities and single-page real chat were completed; 12 MCP tools and 3 Skills were actually found. 29 quarantine automatic checks and TS/Vite construction have passed, and the model/networking/refresh stop/restart memory/real page and Skill application recovery have been adjusted.
- Last managed link: project_context registration before modification → page_propose validated → page_apply applied → page_rollback rolledBack; changeId 44d3225b-8c72-48e0-94d8-829befb176e4, App original hash restored consistency. After waiting for the model earlier, AI took the initiative to interrupt and successfully continue, and no source code residue was generated.
- Ordinary chat/read-only does not change AI_TASKS; the real change is through the internal registration of binding active MCP calls. The Codex stdio environment must be explicitly configured env, and the problem has been fixed and verified.
- Root handover: backend/agent-runtime/ai-tasks/TASK-20261009-005.md; 006 to 009 service handover keeps the executor record, and the final cross-service evidence and status are summarized from this root index/TODO.
- The standard starts/ends on 2026-09-29.1, and 19 files are consistent with the designated source; no public leaks were found in the credentials scan, and 6 copies of HTML44 local links passed the inspection. Manual business experience not confirmed; non-Git no submission/Worktree/main or release.

### TASK-20261009-010 to 013

- The user explicitly cancels all SeedAgent MCP file protection and grants the current OS user Full Access; the historical 005 to 009 directory whitelist/forced verification/confirmation is replaced by this request.
- Root010 is responsible for Agent/config/contracts and integration, MCP011, builder012, front-end copywriting 013 non-overlap processing; public rules or user App/features/styles are not modified, and existing sessions and authentication are not covered.
- Codex starts to return dangerFullAccess/never; native shell/file is enabled, SeedAgent approves by default; MCP15 tools can directly access all OS allowed paths and execute commands. The three Skills have been synchronized, and there is no need to verify candidates or confirm them one by one, and there is no automatic return.
- Try your best to save snapshots and metadata records of direct operation. Failure warning does not prevent authorized actions; only actual changeId can be restored manually, and command/native side effects are not guaranteed to be overwritten. The process restarts to load the back-end/MCP source code changes.
- 32 isolation/protocol tests and front-end construction passed; the real model backend temporary writing, MCP command, and native command were all successful, page_rollback was restored to non-existent, and the approval event was 0; changeId3c94e2ad-839a-4fc0-bef5-e6a45f639661, and the front-end business file hash of 4 users was consistent.
- The browser tool refused localhost access, and the new version of the visual retest was not carried out; 19 rules sources were consistent, and the real credentials of the public file were scanned and 44 HTML links were passed. Manual business experience to be feedback, non-Git no submission/main/release.
- Root handover backend/agent-runtime/ai-tasks/TASK-20261009-010.md; other executors hand over corresponding to 011, 012, 013, root index/TODO summarizes the current facts.

<!-- seedagent-runtime-tasks:start -->

## Saplingagent runtime task records

agent-runtime maintains this section serially. Modification tools attempt to register the user request reference and actual scope before execution; registration is nonblocking, and the final record reflects the actual turn status. Ordinary chat and read-only research save sessions without updating this task index. The latest 50 entries appear here; history remains in backend/agent-runtime/ai-tasks/runtime/. Conversation text is excluded. These runtime records do not change the public rules or replace the authoritative development coordination index.

| Task | Turn status | Last update | Details |
| --- | --- | --- | --- |
| RUN-9cac3356-6e7f-4e4c-be7c-4382e895567d | interrupted | 2026-10-09T23:25:03.986Z |[Record](backend/agent-runtime/ai-tasks/runtime/RUN-9cac3356-6e7f-4e4c-be7c-4382e895567d.md)|
| RUN-6e3bb149-1eaf-4816-89a5-f3faa1424eb3 | completed | 2026-10-09T23:25:31.706Z |[Record](backend/agent-runtime/ai-tasks/runtime/RUN-6e3bb149-1eaf-4816-89a5-f3faa1424eb3.md)|
| RUN-fd7b8e36-ed51-4252-873c-2a4a63265226 | completed | 2026-10-09T23:28:00.608Z |[Record](backend/agent-runtime/ai-tasks/runtime/RUN-fd7b8e36-ed51-4252-873c-2a4a63265226.md)|
| RUN-c95e450d-09ec-48b4-9c1d-6cfceee77040 | completed | 2026-10-09T23:33:33.606Z |[Record](backend/agent-runtime/ai-tasks/runtime/RUN-c95e450d-09ec-48b4-9c1d-6cfceee77040.md)|
| RUN-b54bb7c5-440a-471f-b676-648954aa393a | completed | 2026-10-09T23:35:23.988Z |[Record](backend/agent-runtime/ai-tasks/runtime/RUN-b54bb7c5-440a-471f-b676-648954aa393a.md)|
| RUN-5adfe97c-9a20-4937-a4a5-e9f3964395b3 | completed | 2026-10-09T23:54:07.415Z |[Record](backend/agent-runtime/ai-tasks/runtime/RUN-5adfe97c-9a20-4937-a4a5-e9f3964395b3.md)|
| RUN-06545c99-d3dc-4e80-90c9-15034bd62523 | interrupted | 2026-10-09T23:58:08.805Z |[Record](backend/agent-runtime/ai-tasks/runtime/RUN-06545c99-d3dc-4e80-90c9-15034bd62523.md)|
| RUN-0d1503e9-ac49-47a6-b2e9-313bd7583eb2 | completed | 2026-10-09T23:59:34.964Z |[Record](backend/agent-runtime/ai-tasks/runtime/RUN-0d1503e9-ac49-47a6-b2e9-313bd7583eb2.md)|
| RUN-e98d1a81-ce81-4fb8-9948-f2063bca3ae6 | completed | 2026-10-10T00:45:30.489Z |[Record](backend/agent-runtime/ai-tasks/runtime/RUN-e98d1a81-ce81-4fb8-9948-f2063bca3ae6.md)|
| RUN-5808773e-cabe-4546-990f-566e5e7ea3b1 | completed | 2026-10-10T00:47:24.333Z |[Record](backend/agent-runtime/ai-tasks/runtime/RUN-5808773e-cabe-4546-990f-566e5e7ea3b1.md)|
| RUN-f2d0b875-fd2e-42dc-84af-076ae2367816 | completed | 2026-10-10T01:05:22.358Z |[Record](backend/agent-runtime/ai-tasks/runtime/RUN-f2d0b875-fd2e-42dc-84af-076ae2367816.md)|
| RUN-b9ce8ecf-141b-40ca-86b1-c9ea30e18ef7 | completed | 2026-10-10T01:09:35.487Z |[Record](backend/agent-runtime/ai-tasks/runtime/RUN-b9ce8ecf-141b-40ca-86b1-c9ea30e18ef7.md)|
| RUN-full-access-7f724285-1fc9-4ca3-9a74-e27698167ed5 | completed | 2026-10-10T01:29:48.760Z |[Record](backend/agent-runtime/ai-tasks/runtime/RUN-full-access-7f724285-1fc9-4ca3-9a74-e27698167ed5.md)|
| RUN-2e86dcbf-a2b1-43c9-8ed5-f81e3593d463 | interrupted | 2026-10-10T01:41:37.638Z |[Record](backend/agent-runtime/ai-tasks/runtime/RUN-2e86dcbf-a2b1-43c9-8ed5-f81e3593d463.md)|
| RUN-48ab9450-11a0-4fd7-bff4-0bab72c0798c | completed | 2026-10-10T01:46:33.009Z |[Record](backend/agent-runtime/ai-tasks/runtime/RUN-48ab9450-11a0-4fd7-bff4-0bab72c0798c.md)|
| RUN-739dbd93-3614-48b1-ac66-9eea3b695b8f | failed | 2026-10-10T08:38:59.625Z |[Record](backend/agent-runtime/ai-tasks/runtime/RUN-739dbd93-3614-48b1-ac66-9eea3b695b8f.md)|
| RUN-b2233a4d-ca89-48cd-af8c-5c13f50742ad | completed | 2026-10-10T09:54:08.187Z |[Record](backend/agent-runtime/ai-tasks/runtime/RUN-b2233a4d-ca89-48cd-af8c-5c13f50742ad.md)|
| RUN-fafe3cbf-e4f8-4028-acbb-3d059099c80e | completed | 2026-10-10T09:57:53.952Z |[Record](backend/agent-runtime/ai-tasks/runtime/RUN-fafe3cbf-e4f8-4028-acbb-3d059099c80e.md)|
| RUN-953e9707-d46d-4a71-a31b-5a48a6b74bec | completed | 2026-10-10T10:14:28.073Z |[Record](backend/agent-runtime/ai-tasks/runtime/RUN-953e9707-d46d-4a71-a31b-5a48a6b74bec.md)|
| RUN-3c766407-767f-4b84-a946-c1d38ac2235d | completed | 2026-10-10T10:32:47.039Z |[Record](backend/agent-runtime/ai-tasks/runtime/RUN-3c766407-767f-4b84-a946-c1d38ac2235d.md)|
| RUN-cdd3173b-6de6-4f55-be54-b91bdb9de818 | completed | 2026-10-10T10:59:37.110Z |[Record](backend/agent-runtime/ai-tasks/runtime/RUN-cdd3173b-6de6-4f55-be54-b91bdb9de818.md)|
| RUN-19e0a395-6163-41c4-b0ec-6a5f1bdf7ba6 | interrupted | 2026-10-10T22:33:50.822Z |[Record](backend/agent-runtime/ai-tasks/runtime/RUN-19e0a395-6163-41c4-b0ec-6a5f1bdf7ba6.md)|
| RUN-89cd5a9e-02df-49e9-ba82-654d225bb9bb | interrupted | 2026-10-10T22:40:43.545Z |[Record](backend/agent-runtime/ai-tasks/runtime/RUN-89cd5a9e-02df-49e9-ba82-654d225bb9bb.md)|
| RUN-598befa4-ed03-46a8-b160-02aceb3b3903 | completed | 2026-10-11T05:29:08.558Z | [Record](backend/agent-runtime/ai-tasks/runtime/RUN-598befa4-ed03-46a8-b160-02aceb3b3903.md) |
| RUN-a03d2ce2-ac9a-49dc-845c-6fd9728b3388 | completed | 2026-10-11T07:20:35.131Z | [Record](backend/agent-runtime/ai-tasks/runtime/RUN-a03d2ce2-ac9a-49dc-845c-6fd9728b3388.md) |

<!-- seedagent-runtime-tasks:end -->

TASK014 version description: The source code version of this file is main; for details of test/recovery evidence, please refer to docs/git-versions.html. Historical TASK001 to 013 non-Git descriptions do not represent the current repository status.

## TASK015 Candidate Snapshot Description

TASK015 recorded at that time: the authoritative index is located in the original main project.worktrees/coordination/AI_TASKS.md; at that time, the work tree was chore/project/macos-delivery, created from main9271c18. TASK-20261009-015 Codex/root allows you to modify the project macOS installation/login/start/diagnosis, packaging scripts, config/docs/related deployment data and target snapshots; the bounded exit repair of TASK016 has been integrated from the independent service branch 29f84a93d6a4. Other root history records only keep the source, not real-time claim. At present, 42 self-examination items and construction have been passed, and main synchronization has not been approved yet. After freezing, the result only writes back the authoritative coordination record; the recipient package initializes its own goal/task/progress and does not inherit the authorization of this development project.

## English release task snapshot

TASK-20261010-013 through 018 / Codex/root / sequential detached candidate .worktrees/english-release based on main 78ac3a7. Project task 013 owns README, English public rules/distribution attachment, HTML guides, installers/packager, licensing and shared documentation. Service tasks 014/front, 015/agent-runtime, 016/mcp-runtime plus .agents/skills, 017/workspace and 018/app-builder have independent commits and handoff files. Scope excludes private runtime content and external publication. Implementation/self-checks completed; exact frozen SHA, source package and human acceptance remain authoritative in original project .worktrees/coordination. Existing TASK004/005 local coordination changes are preserved.

## TASK-20261011-009 through 014 — Version-compatible restart candidate

2026-10-11, Codex/root, detached .worktrees/branch-restart based on user-saved main07928eb. Runtime manager/gateway, Agent drain, frontend restart/draft/reconnect, workspace/builder drain, launcher/config/human docs implemented and self-checked with isolated tests and browser fixtures. No real inference/data/auth migration. Pending exact-version human test, main synchronization/push and first-adoption local launcher restart. Final test count and frozen SHA are recorded after freeze in .worktrees/coordination/{TODO,AI_TASKS}.md; main merge none. Other branch tips and independent canvas work preserved.

### TASK-20261210-001 — Phone-version README with store link

- Execution AI / authority: Claude Code, main AI_TASKS.md. Owner request 2026-12-10: rewrite README.md for the current phone version and add the store link https://clawtask.xin/.
- Scope: README.md, README.zh-CN.md, TODO.md. Out of scope: release branch README (showcase) and docs pages unless asked.
- Branch / checkout: `main`, root checkout, from `ab8ce80`.
- Status: completed on main (pushed to saplingagent-phone); release branch README unchanged.

### TASK-20261209-004 — Move the phone version to its own repository

- Execution AI / authority: Claude Code, main AI_TASKS.md. Owner request 2026-12-09: manage the phone version in https://github.com/extendmachine/saplingagent-phone.git.
- Done: pushed `main` (`6a1863a`), `release` (`56a4163`) and all 17 local tags (all within main/release history) to the new private repository; local `origin` now points to it, the previous repository stays as remote `saplingagent`; main/release track origin. `feat/kernel-android-termux` is local only (superseded by main).
- Not changed: the old repository's branches, tags and GitHub Releases; 18 tracked files still name github.com/extendmachine/Saplingagent (installer/source downloads, docs); its default branch is `main`. GitHub Release v1.0.4 with the same 10 assets was created there afterwards on owner request and download-verified.
- Status: completed for the push and remote switch.

### TASK-20261226-002 — Fix verified bugs in Android account and runtime helpers

- Execution AI / authority: Antigravity, root `AI_TASKS.md` (no `.worktrees/coordination/` present).
- Source request: owner asked to fix the bugs found in the previous review while checking project history so intentional behaviors stay intact.
- Branch / checkout: `main`, root checkout, starting from `4acdab2`.
- Allowed scope: `kernel/android-app/src/org/saplingagent/android/{Account,AiLink,AccountActivity,StandaloneRuntime}.java`, `kernel/android-app/build.sh` (only if bumping launcher revision), `kernel/manifest.json`, `TODO.md`, `AI_TASKS.md`.
- Out of scope: intentional behaviors confirmed from history (`MainActivity` localhost cookie / `inApp` / `HIDE_AI_CHOICE`, `assign-ai.mjs` outer workspace catch, `link.go` loopback forwarding, `AccountActivity` back/skip/refresh flow), `release` branch, tags, GitHub Releases, server, iOS project.
- Status: implemented and self-checked on host; pending device/human acceptance. Launcher revision 13 (`versionCode` 1000413).

### TASK-20261226-001 — Sign-in with an assigned AI in the Android app

- Execution AI / authority: Claude Code, main AI_TASKS.md. Owner request 2026-12-26: after signing in, the app connects to our AI by itself through its own encrypted link and the AI is assigned without a choice; without signing in, users enter their own API key. Only AI traffic uses the link. Conversations stay on the phone.
- Scope: kernel/android-app, kernel/manifest.json, THIRD_PARTY_NOTICES.md, CHANGELOG.md, TODO.md. Server contract: `services/vpn-gateway/CONTRACT.md` in the owner's sub2api project (read only).
- Out of scope: the server, the iOS project, release branch/tag, GitHub Releases.
- Status: implemented; checks and open points in TODO.md. Human acceptance not performed.

### TASK-20261225-004 — Command line and Clash VPN in the Android app

- Execution AI / authority: Claude Code, main AI_TASKS.md. Owner request 2026-12-25: a command line in the app that the AI may use for its own tests, and a built-in Clash VPN into which users import their profile. Android only.
- Scope: kernel/android-app, backend/mcp-runtime (phone-tools, tests, CONTRACT, SERVICE), kernel/manifest.json, THIRD_PARTY_NOTICES.md, CHANGELOG.md, TODO.md.
- Out of scope: the iOS project, release branch/tag, GitHub Releases.
- Status: implemented; checks and open points in TODO.md. Human acceptance not performed.

### TASK-20261225-003 — Move the iOS edition to its own project

- Execution AI / authority: Claude Code, main AI_TASKS.md. Owner request 2026-12-25: everything for iOS belongs in `../25.3.2 手机版本-ios`; it had been developed here in `kernel/ios-app` by mistake.
- Scope: remove kernel/ios-app and its mentions here; kernel/manifest.json. The history of the folder was taken along; the commits here stay.
- Status: moved; all open iOS work continues in the new project. The removal was pushed on 2026-12-25 together with TASK-20261225-004, before this record allowed it. Nothing was lost: the iOS source is online in https://github.com/extendmachine/saplingagent-ios (checked at e04b32e). Human acceptance not performed.

### TASK-20261225-001 — Clash profiles in the iOS edition's own VPN

- Execution AI / authority: Claude Code, main AI_TASKS.md. Owner request 2026-12-25: merge Clash into the built-in VPN and let users import their profiles, so the proxy and phone control work at the same time. The same request asks for a plan (no code) for commands in the phone edition.
- Scope: kernel/ios-app, kernel/manifest.json, THIRD_PARTY_NOTICES.md, CHANGELOG.md, TODO.md.
- Status: implemented and installed; proxy and phone control worked together on the owner's iPhone. Open checks and test profiles left on the phone: see TODO.md. Human acceptance not performed.

### TASK-20261224-012 — TestFlight build with phone control

- Execution AI / authority: Claude Code, main AI_TASKS.md. Owner request 2026-12-24: publish the latest version to TestFlight.
- Scope: kernel/ios-app, kernel/manifest.json, THIRD_PARTY_NOTICES.md, TODO.md; App Store Connect build upload.
- Status: build 1.0.4 (202612241521) uploaded; the export answer and external review are for the owner to decide; human acceptance not performed.
- Number: commit b797515 calls it 010, which another task already had.

### TASK-20261224-011 — Built-in loopback VPN in the iOS edition

- Execution AI / authority: Claude Code, main AI_TASKS.md. Owner request 2026-12-24: put the loopback VPN into the app, signed with the AuraSound LLC account, and keep the Clash Mi way.
- Scope: kernel/ios-app, kernel/manifest.json, CHANGELOG.md, TODO.md; App IDs and the owner's phone registered in the AuraSound team.
- Status: implemented and installed; both ways worked on the owner's iPhone; human acceptance not performed.
- Number: commit 08e4004 calls it 009, which the Android task already had.

### TASK-20261224-010 — Screenshots reach the model with the Codex engine

- Claude Code, `main`, found in the same phone test. Scope: `backend/mcp-runtime/server.mjs`, its CONTRACT and protocol test, project records.
- Cause, reproduced with the bundled Codex 0.171.0: when an MCP result has structuredContent, only that reaches the model, so image results arrived as `{}`. Results with an image no longer carry structuredContent.
- Floating window (TASK-20261224-004) on the owner's PGKM10, Android 15, APK 1000404 with `grok-4.7`, 2026-12-24: shows the app, step and previous step; Stop cancels the run and closes it in under 1 s (checked on 1000403); closes within 1 s after a run; landscape in Chrome; switch off shows nothing while the AI still works; hidden for about 0.2 s in each of 4 screenshots. Not checked: a fresh install, several conversations at once.
- An installed app keeps its own `backend/` on update; it gets this fix with a fresh install or when its project file is edited.

### TASK-20261224-009 — Android: phone control lost after a background stop

- Claude Code, `main`, found while testing the floating window on the owner's phone. Scope: `kernel/android-app` (`LinuxRuntime.java`, `StandaloneService.java`, `PhoneOverlay.java` colour, `build.sh` revision 4, README), `kernel/manifest.json`, project records. iOS files excluded.
- Cause: after 30 minutes in the background the service stopped but PRoot ignores SIGTERM, so the project kept running; the next start found it and exited, which closed the phone bridge.
- Phone check with a temporary 20-second limit: the runtime ends in under 1 second.

### TASK-20261224-008 — Android preset AI: selectable engine, Grok test connection

- Claude Code, `main`, owner request. Scope: `kernel/android-app/seed-ai.mjs`, its README, `kernel/manifest.json`, project records. iOS files excluded.
- The preset script accepts `SAPLING_AI_ENGINE` / `SAPLING_AI_PROTOCOL`. Private test APK: Codex, Responses, `grok-4.7` at openmiao.cn. The key is only in ignored `local-secrets/api-keys/grok-openmiao.json` and inside that APK.
- Checks: with Claude Agent the gateway returns 502 after a tool call (thinking blocks replayed); Codex with Responses completed a shell tool and an image tool. Both presets save correctly.
- Phone (PGKM10, Android 15), 2026-12-24: 1000403 installed over 1000401 with data kept; Grok added in the app's AI settings (an update keeps the old AI settings, so the preset itself was not exercised). Codex with `grok-4.7` answered after a shell command and `phone_status`, no 502. The settings page shows the floating window switch.
- Status: the floating window, Stop and landscape are not tested: phone control (accessibility) is off and the owner must turn it on. The owner will say when to remove the connection before a release.

### TASK-20261224-007 — iOS phone control without a Mac

- Execution AI / authority: Claude Code, main AI_TASKS.md. Owner request 2026-12-24: build Pinky's approach into the iOS edition instead of installing Pinky, and set up everything on the owner's phone.
- Scope: kernel/ios-app, kernel/manifest.json, THIRD_PARTY_NOTICES.md, CHANGELOG.md, TODO.md; on the phone: Saplingagent, its pairing, and an override in Clash Mi.
- Status: implemented, installed and set up; a read-only AI task worked on the owner's iPhone; human acceptance not performed.

### TASK-20261224-006 — Turn iOS phone control on again after the volume buttons stop it

- Execution AI / authority: Claude Code, main AI_TASKS.md. Owner request 2026-12-24: phone control lost its rights after the volume buttons were held; turn it on from the app and add the accessibility entry to Settings.
- Scope: kernel/ios-app, kernel/manifest.json, CHANGELOG.md, TODO.md.
- Status: implemented; Simulator and unit checks pass; installed on the owner's iPhone; the real volume-button case is for the owner to try; human acceptance not performed.

### TASK-20261224-005 — iOS TestFlight build

- Execution AI / authority: Claude Code, main AI_TASKS.md. Owner request 2026-12-24: publish a test version with the AuraSound LLC account, with the test key built in.
- Scope: kernel/ios-app, kernel/DEPLOY.md, kernel/manifest.json, TODO.md, CHANGELOG.md.
- Status: build 1.0.4 (202612240953) signed and uploaded to App Store Connect; submitted for Apple's beta review with owner confirmation, result pending; human acceptance not performed.

### TASK-20261224-004 — Android floating window while the AI operates other apps

- Execution AI / authority: Claude Code, main AI_TASKS.md. Owner request 2026-12-24: while the AI controls pages outside the app, show in a transparent window what it is doing; only while the AI is running; the user can turn the window off in settings and let the AI run without it. Android only; another session owns the iOS edition.
- Scope: kernel/android-app, kernel/services/runtime-manager/status-page.mjs, kernel/localization/runtime-messages.mjs, backend/mcp-runtime (phone tools, test, contract), kernel/manifest.json, CHANGELOG.md, TODO.md.
- Out of scope: kernel/ios-app, release branch/tag, GitHub Releases, installing on the owner's phone.
- Branch / checkout: `main`, prepared in detached worktree `.worktrees/android-overlay` from `3edecaf`, rebased on `6198911`.
- Status: implemented; computer checks pass; not run on a phone (see TODO.md); human acceptance not performed.

### TASK-20261224-003 — iOS floating progress window

- Execution AI / authority: Claude Code, main AI_TASKS.md. Owner request 2026-12-24: show the conversation in a small transparent window while the AI works outside the app.
- Scope: kernel/ios-app, kernel/manifest.json, TODO.md, CHANGELOG.md.
- Status: implemented with Picture in Picture (opaque, an iOS limit); iPad Simulator checks pass; not run on an iPhone; human acceptance not performed.

### TASK-20261224-002 — iOS layout like Android; Grok connection for test builds

- Execution AI / authority: Claude Code, main AI_TASKS.md. Owner request 2026-12-24: make the iOS layout similar to the Android edition, and build in the supplied Grok service for testing, to be removed at release.
- Scope: kernel/ios-app, kernel/manifest.json, CHANGELOG.md, TODO.md; local-secrets (local only).
- Decision: main is pushed to a public repository, so the key is injected by run.sh from local-secrets instead of being written in source.
- Status: implemented; Simulator and unit checks pass; not run on an iPhone; human acceptance not performed.

### TASK-20261224-001 — Native iOS edition (Swift): chat, editable pages, phone control

- Execution AI / authority: Claude Code, main AI_TASKS.md. Owner request 2026-12-24: start the iOS version with native Swift; keep AI chat, page modification and phone control; no on-phone packaging if it is troublesome or unstable; open source, not for the App Store.
- Scope: kernel/ios-app (new), kernel/CONTRACT.md, kernel/DEPLOY.md, kernel/REFERENCES.md, kernel/manifest.json, README.md, README.zh-CN.md, CHANGELOG.md, TODO.md.
- Out of scope: Android and desktop code, release branch/tag, GitHub Releases, installing on the owner's phone, packaging apps on the phone.
- Branch / checkout: `main`, root checkout, from `bb8244a`.
- Status: implemented; unit and Simulator checks pass; not yet run on an iPhone or with a real model service (see TODO.md).

### TASK-20261222-001 — Start after a forced stop when the old process ID was reused

- Execution AI / authority: Claude Code, main AI_TASKS.md. Owner request 2026-12-22: the phone app refuses to start ("Stop this application before kernel maintenance…") because a saved process ID now belongs to another program; implement the agreed plan locally, then push main.
- Scope: kernel/contracts (process-owner.mjs new, kernel, mcp-access), kernel/scripts/dev.mjs and launcher/cli.mjs, kernel/launcher (manager, dependencies), kernel/worker.mjs, handoff.mjs, recover.mjs, kernel/android-app/build.sh revision, tests, contracts, kernel/manifest.json, records.
- Out of scope: release branch/tag, GitHub Releases, installing on the owner's phone, install locks and configuration-page locks.
- Branch / checkout: `main`, root checkout, from `c77006d`.
- Status: implemented; host, Linux and container checks pass; not yet installed on a phone (see TODO.md).

### TASK-20261220-001 — Choose the icon of a derived app while packaging on the phone

- Execution AI / authority: Claude Code, main AI_TASKS.md. Owner request 2026-12-20: change the app icon only when packaging; the user picks the new app's icon in the phone packaging dialog.
- Scope: kernel/android-app (AppPackager, AxmlPatcher, MainActivity, resources and strings, host derive test, README), kernel/manifest.json, TODO.md.
- Out of scope: changing the icon of an installed app at runtime, desktop native apps, release branch/tag, GitHub Releases.
- Branch / checkout: `main`, root checkout, from `57f6ec0`.
- Status: implemented; host derive test passes, icon seen on the phone's install screen; dialog not yet used on a phone (see TODO.md).

### TASK-20261216-001 — Resident or on-demand services, auto frontend, phone memory tiers

- Execution AI / authority: Claude Code, main AI_TASKS.md. Owner request 2026-12-16: implement the agreed plan (slow-starting parts stay resident, fast ones start on use; share common parts). This task covers plan phases 0–3; phase 4 (one main app hosting several projects) and phase 5 (shared application dependencies, needs a rule change) are not started.
- Scope: kernel/services/runtime-manager (on-demand.mjs, front-auto.mjs, manager, gateway, server, services, static-frontend, status, status page, tests, CONTRACT/SERVICE), kernel/scripts/dev.mjs and launcher/cli.mjs, kernel/localization/runtime-messages.mjs, kernel/android-app (start.sh, StandaloneService, MainActivity, strings, README), kernel/manifest.json, docs/project-services.html, records.
- Out of scope: phase 4/5, application services under backend/ (unchanged), release branch/tag, GitHub Releases.
- Branch / checkout: `main`, root checkout, from `e92a283`.
- Scope added during the task: front/features/page-context/PageContextBridge.tsx (stop while hidden), backend/app-builder/CONTRACT.md (note).
- Status: implemented and phone-checked (`ea6394e` … `4b6eeed`); host tests pass apart from failures that already existed; details and unverified points in TODO.md. Phase 4/5 not started.

### TASK-20261215-004 — Styled picker on every page, plus phone fixes on the chat page

- Execution AI / authority: Claude Code, main AI_TASKS.md. Owner request 2026-12-15: give every page (chat page included) the same styled dropdown, and fix whatever else needs fixing.
- Scope: kernel/ui/setup/select-sheet.mjs, kernel/control-page.mjs, kernel/localization/help.mjs, kernel/android-app (bundle and inject the picker; build and host-test scripts; README), front/ (application copy of the picker, touch-sized controls, duplicate status texts), kernel/manifest.json, front/SERVICE.md, records.
- Out of scope: replacing unchanged application files on APK update (ownership decision left to the owner), the kernel maintenance worker page (runs from a copied file set; covered on the phone by injection), release branch/tag, GitHub Releases.
- Branch / checkout: `main`, root checkout, from `3d4a43e`.
- Status: implemented and pushed (`4517ce2`); host tests, browser preview and phone check pass (see TODO.md).

### TASK-20261215-003 — Styled picker instead of the system dropdown list

- Execution AI / authority: Claude Code, main AI_TASKS.md. Owner request 2026-12-15: tapping a dropdown still opens the plain system list; replace and style it.
- Scope: kernel/ui/setup/select-sheet.mjs (new, shared), kernel/ui/setup/main.tsx and styles.css, kernel/services/runtime-manager/status-page.mjs, kernel/manifest.json, records.
- Out of scope: chat UI selects (front/, application-owned and not refreshed on the phone by KernelRefresh), release branch/tag, GitHub Releases.
- Branch / checkout: `main`, root checkout, from `3381b38`.
- Status: implemented and pushed (`ffb633a`); host tests, browser preview and phone check pass (see TODO.md); dark mode not checked on the phone.

### TASK-20261215-002 — Phone-friendly settings and AI configuration pages

- Execution AI / authority: Claude Code, main AI_TASKS.md. Owner request 2026-12-15: redesign the runtime settings page and the AI configuration page for phones (less wrapping, not the desktop layout), add waiting states to buttons and make the app feel smoother; free design, owner reviews the result.
- Scope: kernel/services/runtime-manager/status-page.mjs, kernel/ui/setup (styles and button states), kernel/localization strings, kernel/android-app (refresh kernel-owned files of an extracted project after an APK upgrade, so the phone gets the new pages), kernel/manifest.json, docs and records.
- Out of scope: chat UI (front/), release branch/tag, GitHub Releases.
- Branch / checkout: `main`, root checkout, from `783ffe0`.
- Status: implemented; host tests pass and both pages checked on the phone (see TODO.md); dark mode not checked on the phone.

### TASK-20261215-001 — Package a derived APK on the phone

- Execution AI / authority: Claude Code, main AI_TASKS.md. Owner request 2026-12-15 with five decisions: rebuild from the installed APK on the phone; always remove `local-secrets/` (AI credentials), keep everything else the user put in; derived name contains the original (`appv1` → `appv1.01-<suffix>`); package everything the project uses (no engine left outside the package); third-party licensing confirmed by the owner, user-made packages are not for sale.
- Scope: kernel/android-app (Java packager, manifest provider, strings, build.sh apksig inclusion, host test, README, REFERENCES), standalone start page entry, kernel/manifest.json, TODO.md.
- Out of scope: GitHub Releases, release branch/tag, installing derived APKs on behalf of the user, store publication.
- Branch / checkout: `main`, root checkout, from `1b1aaa0`.
- Status: implemented; phone packaging verified on 2026-12-15 after fixing the `/seed` key leak and ZIP modes (see TODO.md); derived-app install not yet verified.

### TASK-20261212-001 — Simple MiniMax chat APK with a build-time API key

- Execution AI / authority: Claude Code, main AI_TASKS.md. Owner request 2026-12-12: a simple version with the MiniMax API written in.
- Scope: new `kernel/android-simple/` (manifest, Java source, chat page asset, resources, build script, README); local-secrets key file and ledger entry (ignored); TODO.md; build into ignored `dist/`.
- Out of scope: the standalone/Termux APKs, the Agent runtime, GitHub Releases, release branch/tag. The key is never committed: the build reads it from `local-secrets/api-keys/minimax.json`.
- Branch / checkout: `main`, root checkout, from `d56c04f`.
- Continued 2026-12-12: owner wants the full standalone APK with MiniMax preset; scope extended to kernel/android-app (seed-ai.mjs, build-standalone.sh, README) and kernel/engines/providers/claude.mjs (root fix).
- Continued 2026-12-12: start-page startup log (kernel/android-app MainActivity, StandaloneRuntime, StandaloneService, StartupLog, strings, build.sh revision 1).
- Status: implemented; MiniMax APK 1000401 built and verified in an ARM64 container (see TODO.md). Phone start failure cause not yet known; log panel not verified on a phone.

### TASK-20261209-003 — Publish v1.0.4 GitHub Release with APK; APK required in every release

- Execution AI / authority: Claude Code, main AI_TASKS.md. Owner request 2026-12-09: upload the APK to GitHub Releases; from now on every release carries the source packages plus the APK.
- Scope: GitHub Release `v1.0.4` (tag already at release `56a4163`) with macOS/Linux/Windows/Android-Termux source ZIPs and the standalone APK, each with `.sha256`; contracts/release.md, docs/release-checklist.html, docs/android-install.html, AGENTS.md note, TODO.md.
- Out of scope: moving or creating tags, release branch changes, app-store or cloud publication.
- Branch / checkout: `main`, root checkout, from `4156897`.
- Status: published and download-verified; release rule documented on main (see TODO.md).

### TASK-20261209-002 — Standalone APK with pre-installed dependencies

- Execution AI / authority: Claude Code, main AI_TASKS.md. Owner request 2026-12-09 ("package the APK and get it ready; no new phone yet").
- Scope: kernel/android-app (build-standalone.sh, standalone/start.sh prepare mode, README), kernel/manifest.json, TODO.md; build the 1.0.4 standalone APK into ignored `dist/`; verify the first launch offline in an ARM64 container.
- Out of scope: credentials in the APK, GitHub Releases assets, installing on a phone, release branch/tag changes.
- Branch / checkout: `main` (worktree `.worktrees/main`, then the root checkout for the signing key), from `b6a9e7d`; change `00c8d3c`.
- Status: implemented; APK built and verified offline in an ARM64 container (see TODO.md). Phone install pending (no new phone yet). Pushed to main; release/tag unchanged.

### TASK-20261209-001 — Phone bridge stale port and idle-connection fixes

- Execution AI / authority: Claude Code, current checkout's root AI_TASKS.md. Owner request 2026-12-09 after the read-only review.
- Scope: kernel/android-app PhoneBridge/StandaloneService/StandaloneRuntime (clear the bridge port file when the bridge is not running; bound request read time and widen the connection pool), its README, kernel/manifest.json, TODO.md; then a read-only pre-release review.
- Out of scope: prompt-injection hardening (owner accepts model judgement), the other low review items, main/release synchronization, push.
- Branch / checkout: `feat/kernel-android-termux`, current checkout, from `6d508b3`; fix commit `600d1c3`.
- Status: implemented and host-checked; published as Kernel 1.0.4 on owner request — main `c74b0cf`, release `56a4163`, tag `v1.0.4`. On-device bridge check and GitHub Releases assets not done (see TODO.md).

### TASK-20261208-004 — Android phone control (accessibility) for the Agent

- Execution AI / authority: Claude Code, current checkout's root AI_TASKS.md. Owner request 2026-12-08.
- Scope: kernel/android-app (accessibility service, loopback bridge, manifest, strings, README), backend/mcp-runtime (phone-tools.mjs, server registration, tests, CONTRACT/SERVICE), kernel/CONTRACT.md, kernel/manifest.json, TODO.md.
- Out of scope: Termux launcher, desktop MCP catalog, granting the accessibility permission on the owner's behalf, main/release synchronization.
- Branch / checkout: `feat/kernel-android-termux`, current checkout, from `c2ec948`.
- Status: implemented; host checks and on-device end-to-end browser control verified 2026-12-08 (see TODO.md). Not pushed; no main/release sync.

### TASK-20261208-003 — Ask for battery-optimization exemption on Android

- Execution AI / authority: Claude Code, current checkout's root AI_TASKS.md. Owner request 2026-12-08.
- Scope: standalone Android manifest permission, first-launch exemption dialog and strings in kernel/android-app, its README, kernel/manifest.json, TODO.md.
- Out of scope: Termux launcher behaviour, notification permission, main/release synchronization.
- Branch / checkout: `feat/kernel-android-termux`, current checkout, from `acb2487`.
- Status: implemented; on the phone the owner granted the exemption and the app kept running with the screen off during the 2026-12-08 end-to-end run (see TODO.md). Not pushed; no main/release sync.

### TASK-20261208-002 — Open AI settings and sign-in automatically on Android

- Execution AI / authority: Claude Code, current checkout's root AI_TASKS.md. Owner request 2026-12-08.
- Scope: when the runtime cannot open a browser, the status page opens the AI configuration page itself; AI-only setup returns to the app page that opened it; the Android WebView handles `window.open`/`target=_blank` (local pages in the app, sign-in sites in the system browser). Files: kernel/services/runtime-manager/status-page.mjs, kernel/localization, kernel/ui/setup, kernel/android-app, related contracts/docs and kernel/manifest.json.
- Out of scope: a new Grok in-app sign-in (Grok Build still uses its CLI or account-file import), main/release synchronization.
- Branch / checkout: `feat/kernel-android-termux`, current checkout, starting from `4fb7891`.
- Status: implemented; on-device Configure AI auto-open and Finish AI setup return verified 2026-12-08 on a fresh install (see TODO.md). Not pushed; no main/release sync.
