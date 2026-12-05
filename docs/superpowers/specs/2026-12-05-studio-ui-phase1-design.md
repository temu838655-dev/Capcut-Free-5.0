# Studio UI, phase 1

## Intent
Make the Android app work like CapCap: one project screen with preview, timeline, subtitles and a five-step run.

## Approaches considered
- A (chosen): new Kotlin + Compose UI, reuse the existing Java engines.
- B: extend the programmatic Java screen. Faster, but a timeline editor there is hard to maintain.
- C: rewrite in Flutter. Media processing would need new platform bridges.

## Phase 1 scope
Project library (Room), legacy import, five steps on WorkManager, run all / cancel / retry,
loading / empty / error states, encrypted API keys, removal of the unused ONNX Runtime code.

## Non-goals
Blur / logo / mask layers, pronoun analysis, offline speech models, source separation, batch queue.

## Decisions
- Subtitle tracks are SRT files per project; Room holds metadata.
- Tools not yet rebuilt stay on the previous screen, reached from the editor menu.
- Editing is disabled while a project is processing; heavy runs execute one at a time.
