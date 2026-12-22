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

## Remaining requested work
Implement only the previously requested MYRA improvements that do not conflict with the exclusions above. Audit the baseline first, make focused changes on this branch only, then run tests, lint, and build checks. Report verified results; never claim a feature or test succeeded without evidence.
