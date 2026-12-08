# MYRA 3D Avatar Asset Contract

The Home screen now has a guarded SceneView/Filament rendering slot. Until a real avatar asset is present, it keeps the existing orb UI; it does not show a static image and call it 3D.

## Required asset

Place the production model at:

`app/src/main/assets/models/myra_avatar.glb`

Before shipping, verify that the GLB contains:
- A full-body, realistic adult character mesh with optimized textures and sensible mobile polygon/texture budgets.
- A deforming humanoid skeleton with skin weights.
- Facial morph targets or equivalent facial controls for blink, eye gaze, jaw and visemes.
- Authored clips for idle, listening, thinking and speaking (plus optional greeting/hand gestures).
- A documented commercial-use license and provenance.

## Integration notes

- Rendering uses SceneView (Filament) inside Jetpack Compose.
- The current guarded stage auto-plays the model's default embedded animation.
- State-specific clip selection and phoneme/viseme lip-sync are intentionally not claimed yet: they require a validated model with named clips and facial morph targets, plus a reliable Gemini audio timing signal.
- Existing orb remains the fallback when the model is absent or not yet packaged.
- Keep the Gemini/Aoede voice configuration unchanged.
