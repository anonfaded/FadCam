# FadCam Docs

Central hub for FadCam documentation, guides and development resources.

## Table of Contents

### Setup & Development
- [Setup Media3 Patched](development/setup/media3-patched.md) — **Essential**: setting up the patched Media3 library (required for compilation).
- [Fastlane Limits](development/fastlane/limits.md) — Metadata character limits for app store submissions.
- [Releasing](development/releasing.md) — Versions, tags, the beta flow and signing for FadCam and FadCam Lite.
- [Logging](development/debugging/logging.md) — How FadCam logs and how to use FLog.

### Features & Internals
- [Feature Badge System](features/feature-badge-system.md) — How the in-app "NEW" badges work.
- [Weekly Pro Reminder](features/weekly-pro-reminder.md) — The weekly Pro briefing and its lifecycle.
- [Motion Detection](features/motion-detection.md) — Automatic recording that starts when the scene moves.
- [Downloadable Assets](features/downloadable-assets.md) — Engines and models downloaded on demand, and why they are not in the APK.
- [Digital Forensics](features/digital-forensics.md) — Events, evidence snapshots and the live detection overlay.
- [On-device AI and Machine Learning](ai/on-device-models.md) — The RF-DETR detector: what it recognises, how it is run, lifecycle, cost and tuning.
- [Animation Components](architecture/animations.md) — Canvas scenes, the shared clock, and reuse rules.

### Video Recording
- [Dual Camera](architecture/dual-camera.md) — Overview of the dual camera recording system.
- [Hybrid MP4](architecture/hybrid-mp4.md) — The crash-safe Hybrid MP4 recording pipeline.

### Streaming
- [Streaming](architecture/streaming.md) — Overview of the streaming system.
- [Streaming Testing](streaming/testing.md) — How to test streaming features.
- [Cloud Streaming Usage and Limits](streaming/cloud-usage-and-limits.md) — Cloud upload, playback and limit requirements.

### Design System
- [Design System](design/system.md) — Theme registry, semantic tokens, component rules and navigation invariants.

### Faditor Mini
- [Faditor Mini](architecture/faditor-mini.md) — High-level architecture of the Faditor Mini video editor.

## Contributing
- Docs are a work in progress. Feel free to suggest additions or improvements via issues/PRs.
- For code contributions, see the main repo README.
