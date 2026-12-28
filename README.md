<p align="center">
  <img src="assets/mixpipe.svg" width="112" alt="MixPipe's two crossing audio tracks">
</p>

<h1 align="center">MixPipe</h1>
<p align="center"><strong>Let the next track come in before the last one ends.</strong></p>
<p align="center">Android 6+ · Crossfade · Volume normalization · Local listening statistics</p>
<p align="center">
  <strong><a href="https://github.com/magination7/MixPipe/releases/download/v0.29.3-mix5/MixPipe-0.29.3-mix5.apk">Download MixPipe mix5 for Android (APK)</a></strong><br>
  <a href="https://github.com/magination7/MixPipe/releases/latest">Release notes and checksums</a> · <a href="https://github.com/magination7/MixPipe/releases/download/v0.29.3-mix5/MixPipe-0.29.3-mix5-source.zip">Matching source ZIP</a> · <a href="LICENSE">GPL-3.0-or-later</a>
</p>

MixPipe is an independent Android fork of [NewPipe 0.29.3](https://github.com/TeamNewPipe/NewPipe/tree/v0.29.3). It blends the last twelve seconds of a song into the next one during background playback. Prefer an instant skip? You can set the two transitions separately.

**Start with low phone volume.** Volume normalization is on by default and can boost quiet recordings by up to 20 dB.

<p align="center">
  <img src="assets/audio-settings.png" width="36%" alt="Audio settings with normalization on, a 12-second automatic crossfade and instant manual skips">
  &nbsp;
  <img src="assets/listening-week.png" width="36%" alt="Seven-day listening statistics with sample playback time, plays, channels and active days">
</p>

**MixPipe is unaffiliated with TeamNewPipe and NewPipe e.V. Neither endorses it.** NewPipe is a [trademark of NewPipe e.V.](https://newpipe-ev.de/policy/trademark/)

## Try a mix

1. Open a playlist and start **Background** playback.
2. Go to **Settings → Video and audio**.
3. Set the two sliders independently. A value of **0** switches off that transition.

| When the track changes | Default | Range |
| --- | ---: | ---: |
| The current song reaches its end | 12 seconds | 0–15 seconds |
| You skip to another track | Off | 0–15 seconds |

For a softer skip, try 2 seconds on the second slider. MixPipe starts preloading the next eligible track as soon as playback begins. Seeking within a song keeps that preload. If you jump into the last few seconds, the fade can only use the time left. As one player fades out, the other fades in. Pause the music and both players pause together. Slow connections and very short songs can shorten or prevent a fade. Crossfade applies to background audio only. Preloading may use extra data.

## What we added with Codex

We used OpenAI Codex to implement and test the crossfade player and the features below. NewPipe contributors built the streaming client, player, library, downloads and subscriptions that make this possible.

- **Volume normalization.** MixPipe raises quiet speech and music and softens loud passages by default. The gain adjusts as you listen, with up to 20 dB of boost and a peak limiter on each player. Start with the phone volume low. Switch it off under **Settings → Video and audio** to hear the original levels. The effect works on decoded PCM audio and leaves the phone's volume setting alone.
- **Listening statistics.** Open **Statistics** in the side menu for 7, 30 or 90 days, or all time. See playback time, plays, active days, top channels and most-played tracks. Watch history must be enabled. The overlap between tracks counts once.
- **Playlist search.** Choose **Add to playlist** and type part of a local playlist name. Searching for `lodz` finds `Łódź`. The existing duplicate indicators still work.
- **Old music links.** MixPipe follows a replacement supplied by YouTube Music. If an unavailable auto-generated track still points to itself, MixPipe can search YouTube once using the public track title and artist. It accepts a single match from the same Topic channel after checking the title, album, release date and duration. A new "(Instrumental)" suffix is allowed. The original playlist link stays intact. Matching metadata cannot guarantee identical audio.
- **Playback recovery.** MixPipe plays progressive YouTube video and audio directly, so the player can keep reading each response without requesting a new segment every few seconds. It refreshes stale playback links and limits retries. After a YouTube audio request returns HTTP 403, the retry can use another available format of the same track. Access restrictions and outages can still stop playback. A rate limit or persistent server failure holds the queue so you can retry later.
- **Guided transfer.** If the official NewPipe app is installed, MixPipe offers to open it and import a backup you choose.

### Bring your library

In NewPipe, choose **Settings → Backup and restore → Export database**. Save the backup, return to MixPipe and tap **Choose ZIP**. You can also import it later through **Settings → Backup and restore → Import database**.

> [!WARNING]
> Import replaces your MixPipe playlists, subscriptions, history and statistics. Back up MixPipe first if you already use it. Settings are optional. Use only trusted backups. Your original NewPipe installation stays unchanged.

The two apps have separate storage. Media files are outside the database transfer. Older history includes play counts and the last play date for each item. Earlier repeats count toward all-time totals. Exact listening time starts when MixPipe measures playback.

## Install and update

Open [Releases](https://github.com/magination7/MixPipe/releases/latest) on your phone, download the file ending in `.apk` and open it to install. The matching source ZIP is for anyone who wants to inspect or build the app.

MixPipe installs alongside NewPipe using `org.schabi.newpipe.mixpipe`. To keep your library when updating, install a newer MixPipe APK signed with the same key over your existing copy. Upstream NewPipe updates do not update MixPipe.

The release signing certificate has this SHA-256 fingerprint. You can verify a download with `apksigner verify --print-certs <file.apk>`.

```text
F1:47:F6:AD:ED:44:30:EC:82:15:12:30:EF:D3:B8:10:37:AC:DE:9C:D0:CB:29:0A:31:F5:98:12:BC:65:4C:61
```

## Build for Android

Use JDK 21, Android SDK Platform 37.0 and Android SDK Build Tools 37.0.0. Set `ANDROID_HOME` to the SDK folder or configure the SDK in Android Studio. Accept the SDK licenses and allow network access on the first build. The Gradle wrapper downloads the dependencies, including [NewPipeExtractor v0.27.2](https://github.com/TeamNewPipe/NewPipeExtractor/releases/tag/v0.27.2).

```sh
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease
```

On Windows, use `.\gradlew.bat` in place of `./gradlew`. The debug APK under `app/build/outputs/apk/debug/` is installable alongside the release. Release output is unsigned. Sign your own distribution with your own key. See [release notes and build details](doc/mixpipe-release.md).

## When playback breaks

YouTube and other services can change how they deliver media. A fresh link can fix an expired URL. A change in the service response can require an extractor update and a new MixPipe build.

Please [report MixPipe issues here](https://github.com/magination7/MixPipe/issues). Include the app version, Android version, playback mode, steps to reproduce and a public example if available. Check copied reports for private URLs and personal details. Keep backup ZIPs, cookies and private links out of public reports.

## Credits and license

Thank you to [NewPipe contributors](https://github.com/TeamNewPipe/NewPipe/graphs/contributors), [NewPipe e.V.](https://newpipe-ev.de/) and the [NewPipeExtractor project](https://github.com/TeamNewPipe/NewPipeExtractor). The community discussed [crossfade](https://github.com/TeamNewPipe/NewPipe/issues/1959), [long pauses](https://github.com/TeamNewPipe/NewPipe/issues/5730) and [playlist search](https://github.com/TeamNewPipe/NewPipe/issues/13154) before these MixPipe changes. You can [support the original NewPipe project](https://newpipe.net/donate/).

Original work © NewPipe contributors and NewPipe e.V. MixPipe modifications © 2026 MixPipe contributors, dated 20 December 2026. MixPipe is free software under the [GNU General Public License, version 3 or later](LICENSE). You may use, study, modify and redistribute it under those terms. It comes without warranty. Third-party components retain their respective notices and licenses. See **About & FAQ → Licenses** in the app.
