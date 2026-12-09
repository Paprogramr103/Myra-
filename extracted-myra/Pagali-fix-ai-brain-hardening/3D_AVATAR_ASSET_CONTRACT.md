# MYRA 3D Avatar Asset Contract

The production avatar is not yet complete. Do not label the current Home UI or a static GLB as a realistic animated human. The existing orb remains the safe fallback until a validated model is packaged and rendered.

## Required model

Place the production model at:

`app/src/main/assets/models/myra_avatar.glb`

The asset must include:
- A realistic, full-body adult human character with PBR skin, hair, eyes and clothing; mobile-optimized mesh and textures.
- A deforming humanoid skeleton with correct skin weights, including hands and fingers.
- Facial morph targets (prefer ARKit-compatible names) for blink, gaze, jaw and visemes.
- Authored animation clips named `idle`, `listening`, `thinking`, `speaking`, and preferably `greeting` / hand gestures.
- A clear license allowing redistribution inside a commercial Android application, plus provenance.

## Motion controller added

`app/src/main/java/com/myra/assistant/avatar/MyraAvatarMotionController.kt` provides device-independent, normalized motion values for breathing, subtle head/eye movement, blinking, expression and viseme-specific mouth shapes. Unit tests check normalization, distinct viseme output and neutral mouth behavior outside speech.

This is an animation-control foundation, not a rendered avatar. It does not create geometry, rig the model, or infer phoneme timing.

## Integration required before claiming completion

1. Inspect the delivered GLB for skeleton, morph-target names, clips, texture sizes, polygon count and license.
2. Connect the controller frame to SceneView/Filament's actual model instance and map values to the model's morph targets and bone nodes.
3. Feed timed visemes from a speech-alignment source. Gemini output audio chunks alone provide audio bytes, not word/phoneme timestamps; do not claim accurate lip-sync by merely opening the jaw from loudness.
4. Drive named clips from MYRA's real listening/thinking/speaking state and blend transitions without restarting clips every frame.
5. Validate frame rate, memory and battery on the Moto G34 5G, then run unit/build tests and the final device test.

## Compatibility

- Keep the existing Gemini/Aoede voice configuration unchanged.
- Keep the orb fallback when the model is absent, invalid or fails to load.
- Do not ship a fake placeholder or a model whose license is unclear.
