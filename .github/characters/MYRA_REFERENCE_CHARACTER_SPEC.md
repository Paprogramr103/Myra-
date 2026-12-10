# MYRA reference character — production specification

Status: visual target approved; final custom 3D asset is not yet present.

## Source of truth
Use the user-provided full-body reference image in the conversation dated 2026-12-10 as the visual source of truth. Do not substitute the current Ara preset's appearance or call a colour-only edit a completed match.

## Required appearance
- Adult woman, natural realistic human proportions; full body visible from crown to both shoe soles.
- Face: friendly, confident, natural expression; match the reference image's facial appearance as closely as the modelling workflow permits.
- Hair: long, dark/near-black, loose wavy hair with volume.
- Outfit: fitted professional navy-blue blazer and matching navy trousers.
- Cyan/turquoise piping along blazer lapels, cuffs, waist/pocket accents and trouser outer seams, matching the reference.
- Small glowing cyan circular MYRA emblem on the upper chest/lapel area; do not add unrelated logos.
- Dark inner top; blue high heels with cyan highlights.
- No sunglasses, no white/cream blazer, no purple outfit, no handbag.

## Required model deliverable
A custom, textured, rigged humanoid GLB (glTF 2.0), not a rendered still image:
- embedded PBR textures/materials; coherent hair and cloth geometry;
- humanoid skeleton with hips, spine, neck, head, arms, hands/fingers, legs and feet;
- facial blend shapes for blink, smile and speech visemes (or compatible ARKit/VRM equivalents);
- neutral standing rest pose, feet on floor, facing forward;
- optimized texture sizes and mesh complexity suitable for Android.

## Animation and Android acceptance
- Import/retarget idle, walk/locomotion and expressive hand/upper-body gestures.
- Verify blink and speech mouth movement; preserve MYRA's existing Gemini/Aoede voice pipeline unchanged.
- In the Android portrait stage, show head, hands, legs and both shoes at once. Do not crop at waist, knees or ankles.
- Check portrait and landscape layouts, smaller screens and stage resizing.
- Validate GLB header, embedded textures, skeleton, animation clips and facial morph targets before packaging.

## Integration rule
Ara 3D CLI presets can only approximate the look. The final asset must be made in a separate image-reference 3D modelling workflow, exported as a rigged GLB, then imported/retargeted with Ara using its documented `--model <file>` flow. Do not replace the existing model with an unrigged image or a static 2D render.

## Current status
The current `myra.json` preset and tint are only a temporary approximation. This specification does not claim that the exact model has been generated or integrated. The Android build and on-device full-body framing must be verified after the custom GLB is supplied.
