# VYOM RSI Agent Upgrade Tracker

> **Mission:** Upgrade VYOM from a "UI-strong, agent-inconsistent" assistant into a fast, reliable, self-recovering, Operator-grade mobile agent—**one verified phase at a time** with zero regressions.

---

## Live Status Board

| Phase | Title | Status | Target Impact | Verification Gate |
| --- | --- | --- | --- | --- |
| **Phase 0** | Codebase Audit & Bottleneck Baseline | `DONE` | Pinpointed 10 real root causes in live code | Verified via source inspection |
| **Phase 1** | Core Loop Reliability & Latency Fixes | `DONE` | Cut 40s→15s failovers, stopped JSON truncation, fixed cold-launch & IME typing races, added step telemetry | 5 agent test suites + build passed |
| **Phase 2** | Smart Grounding, Vision Throttle & Self-Recovery | `DONE` | IME filtered out of node tree, 1.1s screenshot cooldown + cache reuse, smart 60-node ranking, zero-LLM popup/KB/scroll recovery, stale fallback guard | 6 agent test suites (32/32) + build passed |
| **Phase 3** | Goal Verification & Precision Safety Gate | `DONE` | Ended premature `done`, stopped false search/reasoning pauses, added Hinglish commit triggers & pre-`done` evidence gate | 7 agent suites + build passed |
| **Phase 4** | Unified Single Pipeline & Coordinator Extraction | `DONE` | Eliminated competing routers; extracted coordinator modules (`VyomTurnCoordinator.kt` 474 lines; `VoiceEngineViewModel.kt` still 11,708 lines) | Full regression suite verified (`45` suites, `327/327` tests passing) |
| **Phase 5** | App Recipe Memory (Zero-LLM Fast Paths) | `DONE` | Cached verified non-sensitive UI flows with `{{QUERY}}` substitution, 0-LLM DOM-first replay, and automatic self-healing invalidation on mismatch/failure | Replay, invalidation & safety unit tests + 290/290 regression suite passed |
| **Phase 6** | Agent Diagnostics & Benchmark Harness | `DONE` | Compact Developer Diagnostics panel + repeatable Robolectric simulation benchmark suite | Benchmark suite (292/292 tests passed) + clean build |
| **Phase 7** | UI/UX Pro Max: Modular Sub-Branches & Multi-Theme System | `DONE` | Decomposed monolithic settings into dedicated sub-branches (Agent Vision Automation & Diagnostics) while keeping Voice Orb intact; added high-contrast themes & spring micro-interactions | 295/295 tests passed + compile_applet passed |
| **Phase 8** | 5-Project `vyomcore` Live Wiring & Router/Guard Fixes | `DONE` | Wired `VyomCoreOrchestrator.createLive(...)` into `VoiceEngineViewModel.handleUserUtterance`, honored `CUSTOM_KEY_ONLY` in `VyomApiIntentRouter`, and kept outbound send/rule/memory guards active when online | `compile_applet` + `45/45` suites (`327/327` tests, 0 fail/err/skip) |

---

## Confirmed Root Causes (Phase 0 Audit — 2026-12-26)

1. **JSON Truncation on Batched Actions** — `fastAgentPlannerModel` (`JarvisAssistantRepository.kt:1209-1219`) sets `maxOutputTokens = 384` with no `responseSchema`, so 2–3 chained actions truncate mid-JSON and trigger wasted retries.
2. **Custom REST API Key Drops to Slow Chat Pipeline** — `planAgentStepFast` (`JarvisAssistantRepository.kt:1239`) returns `null` whenever a custom API key is active, sending agent steps through full persona/memory/search chat streaming.
3. **40-Second Timeout Waterfall** — `VyomApiIntentRouter` and `AgenticTaskPlanner` both use `PRIMARY_TIMEOUT_MS = 18_000L` + `FALLBACK_TIMEOUT_MS = 22_000L`, and some compound commands pass through both sequentially.
4. **Cold-Launch Blank-Splash Race** — `AgentRunConfig.maxOpenAppWaitMs = 950L` (`UniversalVisionAgentEngine.kt:25`) causes Step 2 to observe splash screens before apps like YouTube/WhatsApp/Chrome inflate their UI trees, burning extra Vision retries.
5. **Rigid Typing & Submit Delays** — `executeTypeText` (`AndroidAgentEnvironmentAdapter.kt:278-308`) sleeps `55ms` before typing and `45ms` before pressing submit, racing against Android IME/SearchView expansion (150–400ms on real devices).
6. **App-Package Matching Misses Aliases** — `packageRoughlyMatchesApp` (`UniversalVisionAgentEngine.kt:569`) checks literal substring tokens only, failing on apps like Play Store (`com.android.vending`), Gmail (`com.google.android.gm`), Messages (`com.google.android.apps.messaging`), WhatsApp (`whats app`), or TikTok (`com.zhiliaoapp.musically`).
7. **Blind Node Truncation & Screenshot Rate-Limit Risk** — `observe()` takes the first `55` nodes (further cut to `50` and `label.take(36)`) without prioritizing visible/focused context, and calls `takeScreenshotBitmapCompat()` without respecting Android's 1/sec OS screenshot throttle.
8. **Safety Gate False Positives & Reasoning Pollution** — `AgentSafetyGuard.classifyRisk` (`AgentSafetyGuard.kt:108`) scans `step.reasoning` and `step.text` for words like `"send"`, `"post"`, `"call"`, `"remove"`, `"reset"`, pausing safe searches or reasoning sentences while missing Hinglish/real commit terms.
9. **Unwired `verifyGoal` & Zero Timing Telemetry** — `VyomApiIntentRouter` computes `verifyGoal`, but `UniversalVisionAgentEngine` never enforces it as a structured completion criterion and logs no per-step timings (`observeMs`, `planMs`, `actMs`, `settleMs`).
10. **Monolithic Orchestration Layer** — `VoiceEngineViewModel.kt` is 13,105 lines (~592 KB) coordinating 5 competing intent paths (`VyomApiIntentRouter`, `AgenticTaskPlanner`, `VoiceDeviceCommandHandler`, `VoiceMacroRunner`, `UniversalVisionAgentEngine`).

---

## Detailed Phase Checklists

### Phase 1 — Core Loop Reliability & Latency Fixes (`DONE` — 2026-12-26)
- [x] Raise `fastAgentPlannerModel` `maxOutputTokens` from `384` to `1024` and attach a strict JSON `responseSchema` covering single and batched `actions[]`.
- [x] Add a fast, persona-free custom-key planner path (`GeminiDirectRestClient.generateAgentJsonFast`) so users with a custom REST key stay inside the fast agent loop.
- [x] Tighten routing failover timeouts (`PRIMARY_TIMEOUT_MS = 7_000L`, `FALLBACK_TIMEOUT_MS = 8_000L`) and skip redundant `AgenticTaskPlanner` hops when a direct `androidGoal` is already resolved.
- [x] Upgrade `awaitScreenSettle` for `OPEN_APP` (dynamic poll up to `2800ms`, exit immediately once target package inflates `>= 3` interactive nodes, with a safe splash fallback).
- [x] Upgrade `executeTypeText` to dynamically poll for focused/editable node readiness (`waitForEditableReady` up to `400ms`) before typing and settle `120ms` before submitting.
- [x] Upgrade `packageRoughlyMatchesApp` with common Android app/package aliases (`Play Store`, `Gmail`, `Messages`, `WhatsApp`, `TikTok`, `Gemini`, `Chrome`, `Drive`, etc.).
- [x] Add per-step latency telemetry (`observeMs`, `planMs`, `actMs`, `settleMs`, `visionUsed`, `batchSize`) to `AgentStepLogEntry` and summary metrics (`totalDurationMs`, `totalVisionSteps`, `averagePlanMs`) to `AgentMissionState`.
- [x] Add targeted unit tests (`AgentPhase1ReliabilitySpecTest.kt`) verifying alias matching, truncated JSON detection & recovery, cold-launch settle timing, telemetry fields, and fast REST JSON payload config.

### Phase 2 — Smart Grounding, Vision Throttle & Self-Recovery (`DONE` — 2026-12-26)
- [x] Add OS screenshot cooldown tracker (`AgentGroundingPolicy.decideScreenshotAction`, `1100ms` interval, frame reuse when `uiSignature` matches, `screenshotThrottled` flag instead of silent `null`).
- [x] Filter `TYPE_INPUT_METHOD` soft keyboard windows out of `collectTree()` so keyboard letter keys never starve the app node budget, and expose `ZioAccessibilityService.isKeyboardVisible()`.
- [x] Upgrade accessibility node ranking (`rankAndSelectNodes`, up to `60` nodes, `44`-char labels): focused node first, then editable, search-icon, on-screen interactive, scrollable, and meaningful labels; synthesize readable labels for icon-only buttons; mask password text strictly.
- [x] Classify active screen context (`PERMISSION_DIALOG`, `POPUP_OVERLAY`, `LOGIN_WALL`, `EMPTY_SPLASH`, `APP`) with strict sensitive-dialog protection (`pay|payment|checkout|order|billing|upi|delete|transfer|otp|password`) so real dialogs are never misclassified as splash or auto-dismissed.
- [x] Add deterministic zero-LLM stuck-screen recovery playbook (auto-dismiss safe promo/cookie popups, press `BACK` when IME keyboard obscures lower-screen tap target, smart scroll-to-discover before Vision escalation; never auto-grant permissions).
- [x] Guard `tap_node` -> `tap_xy` fallback against mid-step screen transitions/popups by checking fresh package & UI signature first.
- [x] Add targeted unit tests (`AgentPhase2GroundingSpecTest.kt`) covering screenshot throttling, smart node ranking, icon label derivation, screen classification, deterministic recovery, zero-LLM popup dismissal, and enriched prompt metadata.

### Phase 3 — Goal Verification & Precision Safety Gate (`DONE` — 2026-12-26)
- [x] Pass `verifyGoal` and structured expected outcome predicates into `UniversalVisionAgentEngine.runMission(...)`.
- [x] Require evidence check before accepting `DONE` on action goals (`AgentGoalVerifier` rejects premature `DONE` on splash/permission/login walls, unlaunched target apps, 0-action goals, or missing search/follow-up steps).
- [x] Fix `AgentSafetyGuard.classifyRisk` so target UI labels/buttons & node resource IDs are checked separately from benign search text or model reasoning; add Hinglish outbound/destructive triggers (`bhej`, `pay karo`, `confirm order`, `delete karo`, `order karo`).
- [x] Keep `AWAITING_CONFIRMATION` wired seamlessly with both live voice reply and MK.II cursor `YES / NO` pill.
- [x] Add exhaustive safety & verification unit tests (`AgentPhase3VerificationAndSafetySpecTest.kt`).

### Phase 4 — Unified Single Pipeline & Coordinator Extraction (`DONE` — 2026-12-26)
- [x] Define one single `Intent -> Plan -> Mission` entry point replacing competing/overlapping routing paths.
- [x] Extract autonomous mission & multitask coordination out of `VoiceEngineViewModel.kt` into dedicated, focused coordinator classes (keeping files under ~500 lines).
- [x] Remove dead duplicate branches only after full regression suite passes.

### Phase 5 — App Recipe Memory (Zero-LLM Fast Paths) (`DONE` — 2026-12-26)
- [x] Cache verified per-package UI recipes (resourceId/label sequence + timestamp + success count) locally/synced only for non-sensitive UI flows.
- [x] Attempt verified recipe first at native speed; on first mismatch, automatically invalidate recipe and hand off smoothly to the live planner.
- [x] Never cache passwords, OTPs, payment actions, or outbound sends.

### Phase 6 — Agent Diagnostics & Benchmark Harness (`DONE` — 2026-12-26)
- [x] Add a compact Developer/Agent Diagnostics panel (latency per step, DOM vs. Vision ratio, recipe hit rate, stuck/retry counts, last failure cause).
- [x] Build a repeatable Robolectric simulation benchmark suite across key multi-step journeys so future RSI iterations prove speed & reliability gains quantitatively.

---

## Upgrade Log

- **2026-12-26 (Phase 0):** Audited core agent, planner, router, adapter, safety guard, and repository layers. Logged 10 concrete root causes and created this tracker.
- **2026-12-26 (Phase 1 — DONE):** Completed core loop reliability & latency fixes (`maxOutputTokens=1024` + strict `responseSchema`, fast custom-key REST planner, 7s/8s failover timeouts, direct `androidGoal` fast-path, 2.8s dynamic cold-launch settle, dynamic IME/editable polling, real app/package aliases, truncated-JSON recovery hint, and per-step latency telemetry). Verified with 5 passing agent test suites and a clean full Android build.
- **2026-12-26 (Phase 2 — DONE):** Built `AgentGroundingPolicy` and wired it across `ZioAccessibilityService`, `AndroidAgentEnvironmentAdapter`, and `UniversalVisionAgentEngine`: filtered Gboard/IME windows out of UI snapshots while tagging `keyboardVisible`, added `1100ms` screenshot cooldown + same-frame cache reuse, upgraded smart 60-node ranking with `F` focus flag and icon-only label synthesis, added safe zero-LLM popup/keyboard/scroll recovery (never auto-approving permissions or sensitive payment/delete dialogs), and guarded stale `tap_node` -> `tap_xy` coordinate fallbacks. Caught & fixed two real edge cases during testing (reordered `EMPTY_SPLASH` after `POPUP_OVERLAY`/`LOGIN_WALL` and expanded sensitive payment regex). Verified 32/32 tests passing across 6 agent suites and clean build.
- **2026-12-26 (Phase 3 — DONE):** Created `AgentGoalVerifier` and wired `verifyGoal` end-to-end from `VyomApiIntentRouter` -> `VoiceEngineViewModel` -> `UniversalVisionAgentEngine` (`AgentRunConfig` + prompt + pre-`DONE` gate + `verifiedSuccess` telemetry). Rebuilt `AgentSafetyGuard.classifyRisk` with active-package & node-resourceId context so benign search queries and model narration never cause false pauses while real commits, Hinglish triggers (`bhej do`, `pay karo`, `order karo`, `delete karo`), and outbound `submit=true` sends in chat/email apps pause cleanly for MK.II cursor `YES / NO` or voice confirmation. Verified with `AgentPhase3VerificationAndSafetySpecTest` + full agent suite + clean build.
- **2026-12-26 (Phase 4 — DONE):** Unified every user utterance through `VyomTurnCoordinator.processUtterance` (`Intent -> Plan -> Mission`) and extracted 7 focused coordinator modules under `com.example.agent` (`VyomTurnCoordinator` 461 lines, `VyomPlanExecutor` 486 lines, `AgentMissionCoordinator` 352 lines, `VyomConnectorDispatcher` 283 lines, `VyomCompoundExecutor` 270 lines, `VyomBrainDispatcher` 157 lines, `VyomTurnHost` 114 lines), trimming `VoiceEngineViewModel.kt` from 13,137 to 11,390 lines (`-1,747` lines) and deleting dead duplicate branches. Verified full unit & Robolectric suite passing (including `AgentPhase4PipelineSpecTest` 4/4).
- **2026-12-26 (Phase 5 — DONE):** Added `AppRecipeMemory` (`FileAppRecipeStore` with atomic persistence initialized via `AgentMissionCoordinator`) and wired zero-LLM DOM-only recipe replay, `{{QUERY}}` dynamic parameter substitution, `AgentGoalVerifier` completion gating, auto-invalidation + live-planner handoff on first UI mismatch or runtime failure (plus self-healing replacement upon verified recovery), and strict exclusions for passwords, OTPs/PINs, payments/UPI/orders, outbound messages/emails, `HIGH_RISK` steps, permission/login dialogs, and blocked/banking packages. Verified with `AgentPhase5RecipeMemorySpecTest` (3/3), full test suite (`290/290` tests passing, 0 skipped/failed), and clean Android build.
- **2026-12-26 (Phase 6 — DONE):** Added `AgentDiagnosticsTracker` (`FileAgentDiagnosticsStore` with atomic JSON persistence tracking rolling success rate, recipe hit rate, DOM vs. Vision ratio, per-step latency breakdown, stuck/retry counts, and last failure diagnostics), built `AgentDiagnosticsCard` inside the Voice & Agent Skills settings sub-branch, and created `AgentPhase6BenchmarkSpecTest` (repeatable simulation harness). Verified with full unit & Robolectric regression suite (`292/292` tests passing, 0 failures) and a successful app compile.
- **2026-12-26 (Phase 7 — DONE):** Implemented UI/UX Pro Max upgrade requested by user: decomposed monolithic settings into dedicated sub-branches (`AgentVisionSubBranch` and `AgentDiagnosticsSubBranch` under `AgentSubBranches.kt`), streamlined `SkillsControlsSubBranch`, added high-contrast themes (`TITANIUM_CYBERPUNK`, `DEEP_SPACE_MIDNIGHT`, `STUDIO_SLATE`) selectable in Appearance & Audio with instant live preview, standardized `Space Grotesk` display + `Inter` body font pairing, and added spring physics (`spring()`, `graphicsLayer`, `collectIsPressedAsState`) and ripple feedback to interactive controls while keeping Voice Orb HUD intact. Verified with `UiModularSubBranchesSpecTest` (295/295 tests passing, 0 failures) and `compile_applet` passed.
