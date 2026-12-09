# MYRA realistic avatar asset generation

The real model is generated from the MIT-licensed Ara 3D Gen / MakeHuman pipeline, whose character source assets are CC0 1.0. This avoids bundling Renderpeople models whose terms prohibit making the raw model extractable/available to third parties inside non-game applications without written consent.

## Generate

Run the GitHub Actions workflow **Generate MYRA realistic human avatar** manually on `feature/myra-realistic-3d-avatar`. It downloads the CC0 MakeHuman data, generates a medium-detail adult female-presenting MYRA character, and commits:

`app/src/main/assets/models/myra_avatar.glb`

The export is configured for a 65-bone game rig, face bones, facial expression shapes, speech visemes, and only three required clips (`idle`, `wave`, `talk`) to keep the asset smaller. It uses the Female Executive preset as a starting point and keeps the model's geometry and textures in one GLB.

## Important status

This workflow generates the model asset; it does not by itself wire SceneView/Filament into the Home screen or synchronize visemes with Gemini playback. Those steps must be implemented and tested after inspecting the actual GLB's morph target names, skeleton, clips, and size. Do not claim the 3D avatar or live lip-sync is complete until that runtime integration and on-device test pass.

Gemini Live currently exposes streamed PCM chunks and output-transcription text as separate callbacks. It does not provide word/phoneme timestamps in the app's current callback contract, so accurate real-time viseme alignment still needs a timed alignment stage; driving the jaw from amplitude alone is only approximate.

## Source and licences

- Generator code: MIT, `Jijjy/humanoid-maker`
- Character data: MakeHuman, CC0 1.0
- Exported character: generator states that user exports are free for commercial and non-commercial use.
- Do not use Renderpeople's photorealistic scans in this app bundle without written permission for this application distribution model.
