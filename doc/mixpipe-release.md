# MixPipe 0.29.3-mix5

Modified on 28 December 2026. Based on [TeamNewPipe/NewPipe v0.29.3](https://github.com/TeamNewPipe/NewPipe/tree/8e15d04efea1285839c9e1f9fcd0792d8476770b). This is an independent fork. TeamNewPipe and NewPipe e.V. are unaffiliated with MixPipe and do not endorse it.

## What changed

| Area | MixPipe changes since the upstream release |
| --- | --- |
| Audio | Start preloading as the current song begins. Keep the next player ready across seeks within the same song, with a standby buffer target of 18 seconds. Overlap two players, with independent fade lengths for automatic transitions and skips. |
| Volume | Adjust the gain of each player independently before the crossfade. Limit peaks and cap the boost at 20 dB. The switch in Video and audio defaults to on. |
| Playback | Play progressive YouTube video and audio directly to reduce HTTP 403 interruptions between segments. Live, post-live, HLS and native DASH streams keep their existing playback paths. For retired music IDs, check for a canonical replacement or one matching release on the same Topic channel. Try another audio format of the same track on a 403 when available. Renew expired sources on resume and limit retries for failed streams. Hold the queue on HTTP 429 or repeated server errors. |
| Library | Filter the local playlist picker by name. Measure playback while history is enabled. Show recent and all-time statistics. |
| Transfer | Detect the official Android app and guide the user through a ZIP import. Confirm replacement, with settings optional. |
| Distribution | Separate application ID, version code 1021, adaptive icon, fork attribution and local error reports. Original GitHub templates and workflows are preserved as inactive references under `doc/upstream-github/`. Translated NewPipe READMEs document the upstream project. |
| Extractor | Updated from v0.27.1 to [v0.27.2](https://github.com/TeamNewPipe/NewPipeExtractor/tree/v0.27.2), including the upstream fix for parsing Shorts view counts in channel feeds. |

## Build and distribute

1. Use the [build requirements](../README.md#build-for-android). Run the Gradle wrapper from the extracted source root. No Git checkout is needed. Dependency declarations and versions are in the project build scripts and [version catalog](../gradle/libs.versions.toml). The wrapper, source resources, schemas and tests belong in the source distribution.
2. For the release build used here, run `./gradlew :app:assembleRelease -x :app:lintVitalRelease --max-workers=2 -Pkotlin.compiler.execution.strategy=in-process`. The exclusion skips the separate release lint task. Run lint independently when available.
3. Check alignment and sign `app/build/outputs/apk/release/app-release-unsigned.apk` with Android SDK Build Tools. Verify with `apksigner verify --verbose --print-certs`. Keep your private signing material outside the project. A different certificate cannot update an existing installation.
4. Publish `MixPipe-0.29.3-mix5.apk` and `MixPipe-0.29.3-mix5-source.zip` together, with the source freely accessible wherever the APK is offered. Keep the license, copyright notices, modification date and build instructions available. Make corresponding source available for each distributed build. Keep dependencies and third-party notices intact.

## Playback maintenance

When multiple tracks fail, compare the same public links on the current upstream release. Check [extractor releases](https://github.com/TeamNewPipe/NewPipeExtractor/releases) and [open playback reports](https://github.com/TeamNewPipe/NewPipe/issues). Test the dependency change on ordinary videos, a known redirected music link, a Shorts channel tab, a playlist, and a pause/resume before distributing an update. Recheck playback beyond the first minute. MixPipe does not download or execute replacement player code from a remote server.

Use the focused tests in `app/src/test` for fade timing, recovery, audio format selection, normalization, URL selection, playlist search and statistics. On a disposable emulator, run `CrossfadePlaybackTest` with local audio and a simulated 403 and `LevelAudioProcessorTest` for gain and bypass. To test longer playback, run the instrumented method `CrossfadePlaybackTest#youtubeVideoPlaysPastOneMinuteAndSeeks` with `-e youtubeId VIDEO_ID` for a public video longer than 135 seconds. Repeat with `-e startMs 59860` to test resuming near the first minute. Check the old [Kora by Night](https://www.youtube.com/watch?v=sFSrfQmnPqk) link against the [reissued track](https://www.youtube.com/watch?v=bJycjNdQLek). Use a disposable test profile for backup and restore checks.

## License

Original work © NewPipe contributors and NewPipe e.V. Changes © 2026 MixPipe contributors. MixPipe is licensed under [GPL-3.0-or-later](../LICENSE), without warranty. Third-party components retain their own notices. The original project and trademark belong to their respective owners.
