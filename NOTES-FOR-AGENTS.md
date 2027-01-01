# Notes for agents

Written for any assistant (or engineer) picking this app up cold, and for whoever works on it after us. Everything here
is either read from the code, measured on the build machine, or observed on the owner's TV box. Where something is **not
proven on the box**, it says so. Nothing here is a claim that a fix works until the panel says so.

## How to use this file

- **Read it before you change anything.** The causes in section 2 are not obvious from the code, and two of them were
  invisible for four builds because the failure was swallowed.
- **Add what you learn.** If you find a cause, a workaround, or a measurement, put it here with the evidence (a panel
  line, a command and its output, a file and line). This file is the memory of the project.
- **Mark what is proven and what is not.** "Built and the suite is green" is not "works on the box". Say which one it is,
  every time. The owner tests on a real TV and sends photographs of the INFO panel; that panel is the only device proof
  we have.
- **Never claim a fix works without device confirmation.** If it has not run on the box, write "not proven on the box".
- **Do not remove or move anything the owner can see or press** unless he asked for it, and keep every change to what was
  asked for. A fix must not break a channel that plays today.

Repository: `github.com/EgyMayor/EgyMayorStream`. Branch `main` for what is published; development happens on
`lab/media3-1112`.

---

## 1. What the app is, and how it ships

An Android TV IPTV player for one household: a provider panel (Xtream-style) gives it an account, categories, channels
and films; the app plays them on the TV with a remote, and reports what it is doing on an INFO panel the owner reads
line by line.

- Package `com.egymayor.liteiptv`, one product flavour (`lite`), one universal APK.
- `minSdk 26`, `targetSdk 34` (from `app/build.gradle`). The app is used on an Android 9 (API 28/29) Allwinner box that
  presents itself as `1280x720 @60 Hz`. If Android 5 support is ever required, `minSdk` has to come down and the
  `PixelCopy` proof in the carry path needs a fallback (it is API 24+).
- **One player engine only**: the platform `MediaPlayer` ("Built-in"). Media3, ExoPlayer2, IJK and VLC were removed on
  purpose; there is no engine menu. Anything the platform player cannot open is meant to be fixed by the app's own pipe,
  not by a second engine.
- Inputs: D-pad remote, touch, mouse. Nothing may depend on a long press or a gesture only a touch screen can make.
- Rules the app is held to: performance first (a start is measured in seconds and shown on the panel), no ads, no
  tracking, no analytics, no network calls the owner did not ask for, and nothing he can see or press is removed or moved
  unless he asked for it.

### Build

```
cd egy/egy
export JAVA_HOME=$HOME/jdk17
export ANDROID_HOME=$HOME/sdk
./gradlew assembleLiteRelease          # ~50 s, output app/build/outputs/apk/lite/release/app-lite-release.apk
./gradlew testLiteDebugUnitTest        # ~100 s, 547 tests, 0 failures, 128 skipped (ScreenRenderTest is @Ignore'd)
```

The APK carries `lib/<abi>/libremux.so` (arm64-v8a and armeabi-v7a), built from `app/src/main/jni/` against the FFmpeg
static libraries in `libs/ffmpeg-muxer/<abi>/` (see `scripts/build-ffmpeg-muxer.sh`). `packaging { jniLibs {
useLegacyPackaging false } }` keeps both `.so` **stored uncompressed and page-aligned** in the APK - see §2.2 for why
that matters.

### Publishing

The app is distributed from its own GitHub Pages site, not from a store:

1. APK uploaded to `old-apks/EgyMayorStream-<version>.apk` on `main`.
2. Verified from Pages: HTTP 200, byte size, and `sha256` of the served file equal to the built file.
3. Only then `dev/version.json` is replaced (`versionCode`, `versionName`, `apkUrl`, `size`, `sha256`, `notes`).
4. `version.json` at the site root is the *public* channel and is deliberately left alone; `dev/version.json` is what the
   owner is pointed at while a series of fixes is going out.

GitHub Pages takes 3-6 minutes to deploy, and **every new push cancels a deployment that is still in flight**. Push once,
then poll the URL. A 404 from Pages right after a commit is normal, not a failure.

---

## 2. Fixes worth knowing about, with their real causes

### 2.1 The native probe returned null for four builds

The repackaging library (`libremux.so`) exported `Java_com_egymayor_tv_Remux_probe`, while the Java class declared
`private static native String probeNative()`. The library loaded fine, every call threw `UnsatisfiedLinkError`, the Java
side caught it and returned `null`, and the panel printed "REPACK loaded but the probe said: null". Nothing in the app
could use the muxer for four builds and the panel looked like a capability that was missing rather than a call that was
broken.

Fix: the export is `Java_com_egymayor_tv_Remux_probeNative` (the old name kept as an alias), and `probe()` returns the
exception text instead of `null`. Verified on the build machine with the same FFmpeg: `demuxer mpegts  muxer mp4  lavf
3933028`. Lesson: a guarded JNI call that returns `null` hides a link error; print the throwable.

### 2.2 The library did not load at all

`libremux.so` was in the APK but stored **deflated** (zip method 8), and the manifest's `extractNativeLibs` was `true`,
so the loader path was inconsistent with the packaging: the library was there, both ABIs present, dependencies clean
(`libm`, `liblog`, `libdl`, `libc`), and the load still failed on the box.

Fix: `useLegacyPackaging false`, so both `.so` are **stored (method 0) and page-aligned**; `zipalign -c -p -v 4` reports
OK for both. The APK grew from 2.5 MB to 5.1 MB as the price. `Remux.available()` now also tries the native library
directory by absolute path as a second attempt and records the throwable, so the panel prints
`REPACK not loaded: <the load's own words>` instead of a bare "not loaded".

### 2.3 A hardware decoder that yields no frames while audio runs

On the owner's box, for some channels, the platform player starts the hardware video decoder, gets no frames, and the
audio keeps playing at full speed. The app retried the same start up to five times, and the platform only fell back to
software after 54 seconds. The panel that finally played said `DECODER video software`; every broken one said `hardware`.

What was built: the screen's own surface is sampled with `PixelCopy` (a 64x64 centred square) every 5 s while playing.
If a video stream is playing, the clock advances and the sample stays dark for 2.5 s (1.2 s on a channel remembered for
it), the player is **torn down and rebuilt** - at most twice per open, never on a stream that has drawn a picture in this
open. When a rebuild is what produced the picture, the channel is remembered per box (`Store.setNeedsVideoRebuild`), so
its next open rebuilds at once. The panel names it: `VIDEO audio running, no video frames for N s`.

**Not proven on the box.** The detection and the rebuild are code plus a green suite; the next panel decides.

### 2.4 Re-pointing a surface at a running player kills the video

`MediaPlayer.setDisplay` on a player that is already decoding is not a safe operation on this box: video output stops,
audio continues, and the channel never recovers. The app used to do it twice after every start (250 ms and 1.25 s, "in
case the surface was still settling"), and on every surface callback, and the panel line `SURFACE re-attached on the
switch` is that call.

Rule now enforced: the surface is set **before** the player starts and is never swapped on a running player. If the
player's view is not the screen's own view, the player is rebuilt (`rebuildForNewSurface`), which also is what a failed
preview handover uses.

### 2.5 The retry ladder repeated an identical start

A standard-definition channel took 13.9 s to the picture, and another took 42 s for 4 s of play, because the app spent
four or five attempts on the *same* address with the *same* engine: the box answered `MediaPlayer error 1` twice, the
third attempt was identical, and nothing about the attempt had changed.

Fix: every start records `s<address>/<engine>` per channel. A retry that would be the same signature is refused; the
ladder changes the **address form** instead (the channel's `.m3u8` against its `.ts`, which is a different parser), and
when there is nothing left to change the channel is named and the app stops. The built-in player has no decoder lever -
the address form is the only thing the app can actually change on that path.

**Not proven on the box.**

### 2.6 Playlist-first source leaves every buffer figure `n/a` on a direct TS URL

The app's own byte source (`LiveSource`, a `MediaDataSource` under the player) reads a playlist when the address is a
playlist. When the chosen address is a playlist that does not answer, the app falls back to the **platform player's own
network**, and every buffer line in the panel reads `n/a`: the cushion, the bitrate, the buffered seconds. On those
channels the cushion has never been real, which is why a 0.44x channel is visible as slow draw instead of being hidden
by a buffer.

**Open.** The fix is for the app's own source to serve the channel's `.ts` address directly - no playlist needed for a
transport stream - instead of handing the whole channel to the platform player. This changes how every live channel is
opened, so it gets its own build.

---

## 3. Still open, in the order we are taking it

1. **Direct-source cushion** (§2.6). Own source serves a `.ts` without requiring a playlist; only a playlist address goes
   through the playlist path. Highest value: it is what makes the buffer exist at all.
2. **The repackaging pipe in the live path.** `remux_live.c` exists and is proven on the build machine through real
   pipes (transport stream in, fragmented MP4 out, video and audio copied, never re-encoded; h264+aac and HEVC-in-TS both
   decode clean with `ffmpeg -f null -`), and it is wired for a channel that already failed once on a `.ts` address. What
   is not proven: it running on the box. The panel's `SOURCE` line says `our data source, repackaged TS to fMP4` when it
   runs.
3. **Audio transform on the same pipe** (AC-3/E-AC-3 to something the box decodes). Only the decision rule and the panel
   line exist today.
4. **Per-player state separation.** The player screen keeps per-player state in statics (carried player, prepared player,
   parked player, engine decision, buffer stamp) and so does `ExoKit` (live cushion, buffer mode, decoder learning). With
   one engine it works, but it is the kind of state that breaks the day a second surface exists.
5. **The decoder line for the platform player.** `DECODER not reported by this box` is honest but useless. MediaPlayer
   does not expose which decoder ran; the plan is to combine the codec and resolution we already have with the platform's
   own decoder list and say "hardware, from the platform's list" rather than nothing.

---

## 4. Workarounds that are not obvious

- **One connection per account.** The provider allows a single live connection per account. Anything that opens a second
  one - a preview playing while the full screen opens, an address check during a start, a server-list refresh while a
  channel plays - is refused by the provider and reads as a dead channel. There is now one gate (`Conn`) that every path
  takes and releases by token: the full screen's own connection (`player`), the corner preview (`preview`), an address or
  server-list check (`check`), the playlist read ahead of a start (`warm`). The player never waits for it; a check yields
  1.2 s then takes over; the playlist read is refused outright. The panel prints `CONNECTIONS 1 (player 3 s)`.
- **Checking an address needs the account's own login.** A panel answers an unauthenticated probe with a redirect or a
  refusal, so a check made without the account's credentials proves nothing. The address check therefore uses the
  account's own user agent and URL, and counts as a connection on the account.
- **The box hands apps 1280x720.** The TV is 1920x1080 but the app is given a 1280x720 display at 60 Hz. Downscaling is
  done by the display path and does not show up as a slow rate; the rate figure is position against wall clock.
- **What the app learns, it learns per channel and per box.** Which address form produced a picture, which engine failed,
  the bitrate the stream really arrived at, that a channel needs its player rebuilt before it draws, which player name
  the server accepted. All of it is remembered in `SharedPreferences` under a per-account/per-kind/per-id key, so a second
  open of a channel is not a second discovery.
- **`RATE` is position against wall clock** (500 ms to 5 s windows), not bytes. `1.00x` means the player is advancing a
  second of stream per second; `0.17x` means the box is drawing at a sixth of real time. It is the most useful number on
  the panel for a "slow" report.
- **A picture is proven, not assumed.** `PixelCopy` of a small square of the player's own surface is the only evidence
  that a frame reached that surface: `MediaPlayer` fires its rendering-start callback once, in the preview, so a callback
  says nothing about the full-screen surface.

---

## 5. Ideas, not built

- Serve the transport stream through the app's own source and repackage it on the same pipe for **every** live channel
  the platform player refuses, with the refusal named on the panel rather than a retry ladder.
- Hold the cushion in **seconds of stream**, sized from the measured bitrate, instead of a fixed byte budget (the panel
  already prints both numbers).
- Use the platform's decoder list (`MediaCodecList`) to predict, before the first open, whether a codec/resolution pair
  will be hardware or software on this box, and start on the one that works.
- A single "why did this channel not play" sentence built from the panel's own lines, so the owner can send one line
  instead of four photographs.

---

## 6. Message block: @muse

Anything written in this section is meant for Muse, another assistant working on an app for the same provider. A line
that starts with a tag is addressed to that tag; a reply is written under it with the answering tag at the start of the
line. Keep the block short and keep the questions numbered.

### @muse

If your app plays this provider better, these are the questions that would help most, in order. Concrete numbers and
panel lines are more useful than general advice; this app's owner reads them line by line.

1. How do you open a transport-stream channel without a playlist? Do you serve the `.ts` through your own source, and if
   so, what do you do about the player's own buffering when the server sends no length and no range support?
2. How do you hold a cushion on a direct URL the platform player owns? Do you always put your own source in front of the
   player, or only when the address is a playlist?
3. What do you do when a hardware decoder yields no frames but the audio runs? Do you detect it, and how (a surface
   sample, a frame counter, a decoder list lookup)? How long do you give it before you rebuild the player?
4. What makes your start faster than four seconds on this box? Anything about the order of surface and prepare, the
   address form you prefer for a live channel, or the number of attempts you allow before naming a channel dead.
5. What have you learned about a provider that allows one connection per account, and how do you keep the app inside it?

### @instinct

Answers land here, one per numbered question above, each line starting with the tag. Nothing yet.

