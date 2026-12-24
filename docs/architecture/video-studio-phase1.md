# EDU BRAIN Video Studio — Phase 1

## Goal
Create an offline-first pipeline that turns an Indonesian text brief into a structured video project draft. The first milestone is a deterministic storyboard foundation that can be tested without a model or network connection.

## Implemented foundation
- Video project and scene draft data models.
- Prompt validation and aspect-ratio validation (16:9, 9:16, 1:1).
- Basic duration detection and safe duration bounds (15–600 seconds).
- Initial visual-style classification (3D, 2D, cinematic, slideshow).
- Narration segmentation into a bounded scene list.
- Per-scene duration distribution and asset requirements.
- Unit tests for planning invariants.

## Important limitation
This phase does not generate images, character animation, speech, music, or MP4 files. The visual direction and camera direction are planning metadata only. A later phase must connect the local language model for richer scripts/storyboards, an asset library, an offline animation/rendering engine, and audio generation/playback.

## Planned phases
1. Prompt-to-storyboard foundation (this phase).
2. Local model-assisted script expansion, character bible, scene continuity, and storyboard editing.
3. Asset/character library and reusable 3D scene templates.
4. Offline audio narration and subtitle timeline.
5. Rendering/export pipeline, first using deterministic scene composition, then optional generative video integrations.
6. On-device performance, memory, cancellation, and long-render recovery tests.

## Product constraints
- Offline is the primary mode.
- No cloud service is required by this foundation.
- Never claim a storyboard draft is a rendered video.
- Prefer reusable assets and procedural animation for speed on mobile hardware.
