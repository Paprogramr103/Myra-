# MYRA canonical working baseline

This repository's canonical MYRA working branch is `myra-original-baseline-2026-12-19`.

## Source of truth
- Repository: `Paprogramr103/Myra-`
- Baseline commit: `2b3b2be55b34799d010be351e213406c975cbd44`
- All MYRA changes must be based on this branch and its descendants.
- Do not switch to, merge from, cherry-pick from, or build from another MYRA branch unless the user explicitly authorizes it.
- Before every edit or build, verify the checked-out branch and HEAD commit. If they do not match this branch lineage, stop and report the mismatch.

## Preserve existing voice
- Keep the existing voice implementation and voice settings unchanged.
- Do not replace the existing voice, voice model, audio pipeline, or voice behavior while implementing other features.

## Explicit exclusions
- Do not add Termux or a Termux Development Bridge.
- Do not add NetHunter, Kali, or any security-lab integration.
- Do not add Voice Guardian / voice-guarding features.

## Main Brain architecture — one unified integration
- Implement exactly one central Main Brain as the single orchestration and routing layer.
- Connect all eight existing MYRA systems/modules to this one Main Brain; do not create eight separate brains, eight separate voice assistants, or eight duplicated voice-entry points.
- The user should interact through one existing MYRA voice interface and one unified conversation flow. The eight systems work behind it as coordinated capabilities.
- Preserve the existing voice and voice pipeline unchanged; connect capabilities through internal interfaces/adapters without duplicating or replacing voice components.
- Keep one shared conversation context and permission/consent policy across the eight systems.

## Remaining requested work
- Implement real conversation memory with explicit consent, reliable storage, and consent-aware recall; do not fabricate memories or claim recall when data is unavailable.
- Implement live news/search with genuine source attribution and clickable article links; do not merely open a browser or invent headlines/URLs.
- Implement full automation only through available Android APIs and explicitly granted permissions; show actual execution results and failures, never fake success.
- Audit and complete the remaining UI and functionality requested in prior MYRA discussions.
- Audit the baseline first, make focused changes on this branch only, then run tests, lint, and build checks.
- Report verified results; never claim a feature or test succeeded without evidence.
