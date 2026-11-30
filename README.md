# Capcut Free 5.0 — Android

An independent Android video subtitle and dubbing workspace inspired by the workflow of [CapCap](https://github.com/notepower2k1/CapCap). This project is not affiliated with CapCut, ByteDance, or the CapCap project.

> **Status: development preview.** This repository is not yet a verified production release. Build, lint, unit tests, and real-device export checks must pass before publishing a production APK.

## Current Android capabilities

- Local video playback and subtitle preview.
- Import and export SRT, WebVTT, and ASS subtitle files.
- Basic subtitle timeline: add, edit, delete, move, and resize cues.
- Video subtitle OCR and still-image OCR using ML Kit.
- Online speech transcription using the OpenAI Whisper API.
- AI subtitle translation through OpenAI or Gemini, with:
  - multiple API keys pasted one per line (commas and semicolons are also accepted);
  - sequential key rotation when a key is rate-limited, unavailable, or rejected;
  - configurable cross-provider fallback;
  - 12-cue batches and a rolling three-cue source/translation context;
  - partial-result preservation so completed translations remain and untouched source cues are not discarded when a later batch fails.
- On-device ML Kit translation after its language model is downloaded.
- OpenAI TTS and Android-installed offline Vietnamese TTS voices, with a selectable 0.75x–1.25x reading-speed control in Voice Studio.
- Manual multi-character voice profiles for AI WAV/MP4 and Android offline TTS WAV/MP4: each speaker has independent cloud-AI voice and optional installed Vietnamese offline TTS voice; the offline renderer switches Android TTS voices per cue without modifying SRT/VTT/ASS text. Older version-1 profile metadata remains readable and defaults to the selected device-wide offline voice.
- Voice export retries a too-long cue at a bounded higher synthesis speed; it rejects audio that still cannot fit instead of silently resampling it and changing pitch.
- WAV voice rendering, audio extraction, audio replacement/mixing, and MP4 export using Android media APIs. The direct audio-replacement/remux path currently requires an AAC audio track; app-generated PCM WAV is encoded to AAC first. Other audio codecs and video codecs unsupported by the device's Android `MediaMuxer` must be transcoded before they can use this path.
- Local named projects and ZIP project bundles; named projects record a schema version, save time, subtitle count, video URI, subtitle data, and serialized speaker profiles/assignments. ZIP bundles also include `voice-profiles.properties` as companion metadata, and can be imported in-app to restore the video, subtitles, and speaker assignments. Restore validates subtitle content and handles expired video-file permissions without discarding the subtitles.

## Current limitations

- Whisper transcription is online; a complete bundled offline ASR pipeline is not yet implemented.
- The timeline is currently subtitle-focused, not a complete multi-track NLE.
- Dedicated source separation (Vocals/BGM), automatic speaker diarization/character detection, and a full offline neural TTS engine are not yet implemented. Offline per-character voices depend on compatible Vietnamese voices already installed in Android TTS; unavailable voices are rejected with a clear prompt to reselect rather than silently substituting another speaker.
- AI translation and cloud TTS send the selected text/audio to the configured provider. If a fallback provider is configured, subtitle text may also be sent to that provider.
- Android TTS offline voice availability depends on the speech engines and Vietnamese voice data installed on the device.
- Named projects currently use Android SharedPreferences and are capped at 1.5 MB of UTF-8 subtitle text per project; a dedicated database/file-backed project library with autosave history is still future work.
- A successful GitHub commit is not proof of a working APK. Production release requires CI and device verification.

## Build and verification

The repository includes an Android GitHub Actions workflow that runs:

```bash
gradle :app:assembleDebug :app:lintDebug :app:testDebugUnitTest
```

It then runs a basic Android Emulator smoke test. Architecture-specific development APKs (ARMv7, ARM64, x86, and x86_64) are uploaded as workflow artifacts; install the APK matching the device CPU architecture. A preview release can be requested through the workflow's `publish_preview` input after the build and smoke jobs pass; it attaches each architecture-specific APK and a SHA-256 checksum manifest.

## API key handling

- API keys are entered at the time of the operation and held in memory for the translation request.
- The translation helper does not persist or log API keys.
- To rotate keys, paste one key per line in the primary provider field. You may also separate keys with commas or semicolons.
- An optional fallback field accepts multiple keys for the other provider. Configure a fallback only if you consent to sending subtitle text to that provider.
- Never commit API keys, signing files, passwords, or keystore data to this repository.

## Project comparison

See [CapCap feature gap analysis and Android roadmap](docs/capcap-gap-analysis.md).

## License and attribution

Review the repository's license and all third-party dependency licenses before redistribution. This application is an independent project and must not imply endorsement by CapCut or CapCap.
