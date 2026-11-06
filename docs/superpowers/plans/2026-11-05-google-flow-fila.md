# Google Flow Fila de Cenas Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Implement a session-aware Google Flow queue that generates every scene in order, captures only the current session's downloads, and starts one idempotent automatic montage when all scenes are ready.

**Architecture:** `painel.py` owns a small persistent session state and exposes idempotent session/event endpoints. The Chrome extension remains the primary browser integration: it polls the active session, marks generation events, scopes download observation to the active generation, and advances the queue. `web/index.html` renders a compact timeline and recovery actions. Existing `fabrica.py --montar` remains the only renderer.

**Tech Stack:** Python 3.12 standard library HTTP server, JSON files under `saida/flow`, vanilla HTML/CSS/JavaScript, Chrome Manifest V3 content script, existing FFmpeg/OpenMontage pipeline.

**Spec:** `docs/superpowers/specs/2026-11-05-google-flow-fila-design.md`

## Global Constraints

- Use `roteiro.json` as the source of truth for scene order and count.
- Permit one active Flow session at a time; starting a new one replaces only an idle/ended session and returns a clear conflict for an active one.
- Share `session_id` through local HTTP endpoints; do not expose it to external services.
- Accept a video only after two equal size samples 1.5 seconds apart, size at least 30 KB, and duration between 1 and 60 seconds.
- Keep manual capture and manual next-scene controls available whenever DOM automation cannot find a Flow control.
- Do not bypass Google login, CAPTCHA, quotas, or platform controls.
- Do not add frontend dependencies or rewrite the existing montage engine.

## Review Focus

- A stale `.mp4` in Downloads must not be attached to the new session; test the session timestamp and observed-file registry.
- Two events arriving together must not advance or mount twice; test idempotency and the single-session lock.
- A file that is still growing must remain pending; test the two-sample stability rule.
- Refreshing the panel must restore the active session and timeline; test persistence and malformed state recovery.
- Missing or changed Flow selectors must leave a useful manual recovery state; test extension fallback text and retry behavior.

### Task 1: Persistent Flow session domain and endpoints

**Files:**
- Modify: `painel.py` around `_WATCHER_FLOW`, Flow GET routes, and POST routes.
- Create: `fabrica/flow_session.py` for state transitions and persistence.

**Interfaces:**
- Consumes: `roteiro.json`, existing project folders, current watcher state.
- Produces: `FlowSession` helpers and JSON responses for `/api/flow/sessao/iniciar`, `/api/flow/sessao`, `/api/flow/sessao/evento`, `/api/flow/sessao/retry`, and `/api/flow/sessao/encerrar`.

- [ ] Add a session state model with `session_id`, `projeto_id`, `scene_count`, `current_scene`, `states`, `started_at`, `observed_files`, `captured_clips`, `last_error`, and `montage_started`.
- [ ] Implement atomic JSON save/load under `saida/flow` and recover malformed state as an ended session with an explanatory error.
- [ ] Implement allowed transitions for `pendente`, `preparando`, `gerando`, `pronto`, `baixando`, `capturado`, and `erro`; duplicate events must return the current state without side effects.
- [ ] Add the five endpoints with explicit schemas and `session_id` validation; bind the watcher to the active project/session.
- [ ] Keep the existing `/api/flow/tarefa_ativa` response backward-compatible while adding active session metadata.
- [ ] Verify with a small Python smoke script that starts, reloads, retries, advances, rejects a stale session, and ends a session.

### Task 2: Session-aware Download watcher and montage trigger

**Files:**
- Modify: `painel.py` in `_loop_auto_watcher_downloads`, `_WATCHER_FLOW`, and Flow import/montage handlers.
- Modify: `fabrica/flow_api_anything.py` in `verificar_tempo_e_salvar_clipe` integration points if needed.

**Interfaces:**
- Consumes: Task 1 `FlowSession` state and event helpers.
- Produces: validated clip capture events and one `montage_started` transition.

- [ ] Record the candidate file's size and modification time at session start; reject files older than the session or already recorded.
- [ ] Wait for two stable size samples 1.5 seconds apart, enforce the 30 KB and 1–60 second rules, and reject corrupt/unreadable media with a retryable error.
- [ ] Copy each accepted clip into the project's `COLOQUE_OS_CLIPES_AQUI` with deterministic scene numbering from the session, not from the count of arbitrary files.
- [ ] Advance the session only after the clip is persisted and mark the next scene as `preparando`.
- [ ] Start `fabrica.py --montar` exactly once when all expected scenes are captured, and record process completion/error in the session.
- [ ] Keep the existing manual `/api/flow/importar_download` path, but require an active session or explicit manual mode and return the selected filename in the response.
- [ ] Verify with temporary files that stale, growing, duplicate, invalid-duration, and valid clips take the expected paths.

### Task 3: Resilient extension queue controller

**Files:**
- Modify: `extensao_chrome/content.js`.
- Modify: `extensao_chrome/manifest.json` only if an existing permission is required by the implementation.

**Interfaces:**
- Consumes: Task 1 session GET/event endpoints and current project/cena prompt data.
- Produces: generation/download events and a recovery-capable HUD.

- [ ] Add session polling and display the active scene, queue counts, last event, and retry/manual controls.
- [ ] Replace broad generate-button matching with a ranked selector strategy scoped to the visible prompt composer; ignore disabled/hidden controls.
- [ ] On “Injetar & Gerar”, post `geracao_iniciada` with `session_id`, arm a per-generation video registry, and observe only videos added or changed after that event.
- [ ] Use a delayed, bounded retry for the Flow download button and post `download_iniciado`/`download_confirmado` only once.
- [ ] When the scene completes, request the next scene prompt and offer an explicit “Próxima cena”; preserve manual copy/drag fallback when injection fails.
- [ ] Avoid writing untrusted session or product values into HTML without escaping and keep keyboard focus visible for HUD controls.
- [ ] Verify JavaScript syntax and exercise the pure selector/state helpers with a Node smoke harness where possible.

### Task 4: Flow timeline and recovery UX

**Files:**
- Modify: `web/index.html` in the Google Flow studio section and its client-side state functions.

**Interfaces:**
- Consumes: Task 1 session API and `/api/estado` metadata.
- Produces: timeline UI with clear current state, retry, next scene, manual capture, and end-session actions.

- [ ] Add a session header showing project, scene progress, elapsed time, and the last confirmed event.
- [ ] Render one timeline item per scene with text state plus icon; do not rely on color alone.
- [ ] Add disabled/loading feedback for start, retry, next scene, manual capture, and end-session actions with 44px minimum targets.
- [ ] Show actionable errors near the affected scene and keep a link to the existing manual Flow instructions.
- [ ] Respect reduced motion and preserve the existing responsive layout at 375px, 768px, and desktop widths.
- [ ] Verify the extracted inline scripts with Node syntax checking and inspect the rendered layout in the local panel.

### Task 5: Integration docs and end-to-end smoke verification

**Files:**
- Modify: `README.md` and `cofre/25 - Primeiro vídeo Shopee e TikTok.md` with the new Flow queue steps.
- Modify: `docs/superpowers/specs/2026-11-05-google-flow-fila-design.md` if an implementation decision changed.

**Interfaces:**
- Consumes: completed Tasks 1–4.
- Produces: user-facing first-run instructions and a reproducible smoke checklist.

- [ ] Document the exact first run: prepare package, start queue, use the extension, confirm each scene, let the panel mount, and recover manually when Flow changes.
- [ ] Explain that login and CAPTCHA remain manual and that the system never uploads or publishes to social platforms.
- [ ] Run `rtk python -m compileall -q .`, `rtk node --check extensao_chrome/content.js`, inline frontend syntax checking, and `rtk powershell -NoProfile -Command "git diff --check"`.
- [ ] Run endpoint smoke checks for session start/status/event/retry/end using temporary project data and confirm no test artifacts remain.

