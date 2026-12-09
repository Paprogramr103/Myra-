# MYRA — Quality Gate & PDF Feature Audit

**Source of truth:** `myra tools 2026(1).pdf` (MYRA Complete Tools & Features Guide, 2026 Edition, 12 pages). This document operationalizes the six user-approved quality rules. It does not replace the PDF or silently change its requirements.

## Mandatory six rules

1. **PDF-first specification:** Every tool, command, setting, screen, trigger, connector, and safety rule in the PDF must have a traceable checklist entry. Preserve the PDF's stated caveats and do not promise features marked future/coming soon.
2. **Full baseline audit before implementation:** Assign each item exactly one status: PASS, PARTIAL, FAIL, MISSING, or NOT VERIFIED. Record source paths, tests/evidence, limitations, and device prerequisites. Never infer PASS from a class, button, screen, manifest entry, or successful compilation alone.
3. **End-to-end implementation and verification:** A feature is complete only when voice/text intent parsing, authorization/permissions, execution, success/failure reporting, edge cases, and relevant tests work end-to-end. UI-only/stub behavior is not completion.
4. **Preserve existing behavior:** Work on this feature branch only; keep `main` untouched. Make focused changes, retain backups, and run relevant unit/regression tests. Do not change the existing Gemini Live Aoede voice/audio pipeline without an explicit user request and a proven need.
5. **Separate CI from real-device validation:** Report unit tests, lint, build, instrumentation, and physical-device tests separately. CI success is not proof of real calls, WhatsApp, YouTube playback, background wake word, permissions, or OEM behavior. Device-only items stay NOT VERIFIED until actually tested.
6. **Release gate:** Do not label a release complete or provide a final APK as fully verified until all in-scope checklist items have evidence, required automated tests pass, APK packaging/signature/ABI are checked, and device-only checks are either passed or explicitly disclosed as NOT VERIFIED. No fabricated success claims.

## Status definitions

- **PASS** — end-to-end behavior verified with reproducible evidence.
- **PARTIAL** — some paths work; known missing paths/limits are recorded.
- **FAIL** — feature exists but a required behavior is broken.
- **MISSING** — no implementation found.
- **NOT VERIFIED** — source/build evidence is insufficient or physical-device validation is still required.

## Audit register — PDF sections

Initial status is **NOT VERIFIED** for every item until source inspection and suitable tests establish otherwise. A successful CI build does not change this status.

| PDF section | Required coverage |
|---|---|
| 1. Communication | WhatsApp contact resolution, compose/send flow and send confirmation; SMS; email inbox/compose (user presses Send); emergency SOS with trusted contact and location |
| 2. Calls | Outgoing contact/number call; contact number lookup; incoming answer; reject/end-call 20-second explicit safety guard |
| 3. Media | Music search/autoplay per PDF provider caveat; cross-app play/pause/next/previous/stop; volume percentage |
| 4. Device | Alarm; timer; flashlight; battery/power-save; URL; clipboard; immediate device lock; storage analysis; confirmed cleanup |
| 5. Files & photos | List/search/delete/share; photo deletion; ZIP/unzip/copy/move; open file; code formatting; file/folder CRUD; share-to-app; camera capture; barcode/document vision |
| 6. Smart/generative | Project generation; image generation and required external app; deep research; game coach; system health; app settings; captured content readback |
| 7. Missions | Start/planning/execution/dashboard; pause; resume; cancel; task progress and error recovery |
| 8. Notifications | Read; notification reply; missed calls; explicit-only OTP; clear notifications; notification intelligence settings/modes |
| 9. Maps & My World | Map UI; turn-by-turn navigation; saved-place navigation; current location; distance; parking save/read; nearby search; smart modes. Preserve PDF caveat: live traffic and offline map downloads are future/not working unless later verified. |
| 10. PC Connect | Pair by IP/PIN; authenticated PC command; phone-to-PC file transfer |
| 11. Search/browser/apps | Google search; browser open/search/back/refresh/tabs; app launch; generic intent |
| 12. Screen automation | Task handoff; accessibility screen tree; screenshot visual check; element tap/long-press; text/coordinate search; type/clear; scroll; enter; wait; app switch/back/home; kill task |
| 13. Connectors | Google Calendar; Drive; GitHub; Canva; clearly identify unconfigured/coming-soon integrations and never present them as working |
| 14. Settings/screens | Voice & AI models; voice settings; orb; API/cloud; permission status; voice authentication; wake word; notification intelligence; PC Connect; Call Assistant; subscription/billing; license; profile/account; batch update; chat; notification history; task logs |
| 15. Automation/triggers | Scheduled time; notification; charging; battery; screen; headphones; app launch/close; Wi-Fi; all three action types; habit tracking and consent/controls |
| 16. Safety | OTP/password/bank PIN explicit-only; call reject guard; immediate lock command; honest traffic data; offline map limitation disclosed |

## Required evidence for each checklist row

For every row, record: PDF page/section; implementation file(s); command/intent; permission/role/API prerequisite; unit test; integration/instrumentation test; device test and Android version/device; observed result; known limitations; final status.

## Current CI baseline (2026-12-07)

- Branch: `feature/premium-home-orb`
- Commit: `e30fdd2436e0de8e159af6eb843b55befae3acf0`
- GitHub Actions run #641: success.
- Reported job steps: unit tests PASS; Android lint PASS; debug APK build PASS; optimized arm64 APK build/upload PASS; PC companion syntax/CLI checks PASS.
- Android instrumentation tests: **SKIPPED**.
- Physical Moto G34 5G / Android 15 end-to-end validation: **NOT VERIFIED**.
- Therefore this CI run is a build/test baseline only, not a declaration that all PDF features work.

## Work sequence

1. Inventory source, manifest, dependencies, tests, workflows and feature wiring.
2. Complete the evidence-backed baseline audit.
3. Prioritize safety-critical and frequently used broken features; fix one cohesive feature group at a time.
4. Add/update tests with each change; run regression suite before the next group.
5. Build once after a stable batch; inspect artifact contents and record checksums.
6. Perform device tests and update statuses honestly before calling the release ready.

## Initial source audit — 2026-12-07 (evidence-based, not device validation)

The following is a focused first pass over the critical voice/action path. It is intentionally conservative.

| Feature | Initial status | Source evidence / reason | Next verification |
|---|---|---|---|
| Outgoing SIM call parsing | PARTIAL | Parser tests cover English, Hindi, Roman Hindi, "Myra call home", and honorific examples. Executor resolves a single contact and launches ACTION_CALL only with CALL_PHONE; otherwise it opens ACTION_DIAL. The current success message after startActivity confirms launch, not that the cellular call connected. | Test real contact provider variations, dual-SIM selection, permission-denied path, ambiguous contacts and call-state result on the target phone. |
| Incoming call detection | PARTIAL | CallMonitorService registers TelephonyCallback on Android 12+ and passes null caller number in that callback, so caller-name resolution cannot generally work there for a normal app. It can announce an incoming-call event/unknown caller. | Verify caller alert, voice decision, screen controls and guard on target Android. Do not promise caller identity without the required platform role/API. |
| WhatsApp message flow | PARTIAL | Source includes task-ID confirmation, exact composer verification, single Send tap, and visible bubble check; tests cover selector safety/state transitions. Bubble verification does not prove delivery/read. | Test real WhatsApp and Business UI versions, duplicate-name contacts, accessibility revocation and delivery failure. |
| YouTube play flow | PARTIAL | Executor searches, requires Accessibility, attempts strict result selection and checks for Pause control before reporting playback. | Real-device tests across app versions, ads, search result layouts, Premium/non-Premium and screen lock. |
| Wake word / screen-off | NOT VERIFIED | Foreground microphone service and Hindi Vosk assets are present. README itself says English phrases are best-effort and Android 14/15/OEM battery restrictions require phone validation. | Measure detection/false activation, lock-screen behavior, battery restrictions, reboot and microphone contention on Moto G34 Android 15. |
| Gemini Live / audio | NOT VERIFIED | Source contains WebSocket session resumption, PCM AudioRecord/AudioTrack and interruption paths. Static source presence is not proof of stable live conversations or unchanged voice quality. | Verify Aoede selection, 16 kHz input/24 kHz output, interruptions, AEC, reconnect/session renewal and long-session stability on target phone. |
| CI / APK packaging | PASS (CI only) | Run #642 on commit `33fd43413103c99f46f5df114ab7ffb231311635`: unit tests, lint, debug APK, optimized arm64 APK and artifact upload succeeded. Instrumentation tests were skipped. | Download and inspect the exact artifact; then install and run physical-device tests. |

### Important audit guardrails
- A successful `startActivity(ACTION_CALL)` is not evidence that the call connected; user-facing wording must distinguish call launch from call state.
- Android 12+ `TelephonyCallback.CallStateListener` does not provide the incoming number in its callback. Caller-name announcements must remain capability-limited unless a supported role/API supplies the number.
- WhatsApp visible message bubble is not delivery confirmation.
- YouTube search/result selection and playback must each be verified independently.
- No physical Moto G34 5G test has been performed in this audit.
