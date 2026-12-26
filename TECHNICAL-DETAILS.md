# Technical details

What this app is made of, how the parts fit, and what has not been verified. Written from the tree in this repository.

## Module layout

One module, `app`, package `com.egymayor.liteiptv`, in one source set under `app/src/main/java/com/egymayor/tv`. There is
no library module and no native source in this repository: the only `.so` files in the APK arrive from the
`org.jellyfin.media3:media3-ffmpeg-decoder` dependency.

The files that carry the weight:

| File | What lives there |
| --- | --- |
| `MainActivity.java` | The list screen: accounts, categories, search, the rows, the corner preview |
| `PlayerActivity.java` | The player screen: starting a stream, the overlay, the information panel, the fail card, the stall watchdog |
| `Eng.java` | Both engines (`BuiltinEng` on `android.media.MediaPlayer`, `ExoEng` on Media3) and the engine interface |
| `LiveSource.java` | Our own byte supply: an HTTP reader feeding the built-in player through `MediaDataSource` |
| `Store.java` | Every remembered value: accounts, settings, per-channel engine and buffer, source and range marks |
| `Api.java` / `Servers.java` | The provider API, the address probing and the failover between addresses |
| `Updater.java` | The update check and the manifest |
| `Trace.java` / `Zap.java` / `ReportLog.java` | The instrument: the event list, the per-zap timings, the report file |
| `U.java` | Shared UI helpers, including the URL scrub every surface passes through |

## The two engines, and when each is chosen

- **Built-in (`MediaPlayer`)** is the default for live channels. It starts faster on the boxes this is built for.
- **Media3 (ExoPlayer 1.3.1)** is chosen for films and series, and for anything the built-in player refuses.

The choice is `engineAtOpen`: his own pick for that channel first, then the engine that last worked for that server and
account, then the default. A pick he makes by hand sticks. The built-in player cannot decode HEVC, and it cannot decode
AC3, EAC3, DTS or TrueHD audio; it says so and stops rather than playing on with no sound.

`LiveSource` is our own byte supply between the server and the built-in player. It is remembered per channel address, and
only its own faults put it off for that address, for two minutes. The platform player's own error is not evidence about
the feed and never switches it off.

## The server list

The list of servers the app offers is `app/src/main/assets/servers.json.enc`, encrypted with `Vault.java`. It is the same
file the app downloads, so a box with no connection offers the same servers as one that has just fetched it. Nothing in
this repository decrypts it in a test.

## The update path

`Updater.java` reads `version.json` from the download page and compares its `versionCode` with the running build. The APK
is downloaded from `old-apks/` on the same site, checked against the `sha256` in the manifest, and installed through the
package installer. Nothing is installed silently.

## The information panel and the trace

The INFO button opens the panel; the remote's INFO key opens a shorter window. Both are built from the same fields, and
both fit between the top and bottom bars with no scrolling. Every line is scrubbed of addresses before it is drawn.

`Trace` keeps a rolling list of events with timestamps, `Zap` records where the time went on one channel change, and
`ReportLog` writes a report file on the box. The panel prints them; nothing is estimated, and a number the platform does
not report is printed as "not reported" rather than filled in.

## Known limits

- **Nothing is tested on a device.** The emulator cannot boot in the environment this is built in, so every check in this
  repository is a Robolectric test on the JVM: it runs the real activities and asserts on views, but it proves nothing
  about a real decoder, a real network or a real remote. Anything about how the app behaves on a television is read from
  the code, not measured on one.
- The built-in player reports no frame counters and no separate audio clock, so the panel cannot separate a slow decoder
  from a surface that stopped receiving frames as far as the platform is concerned. It records what it can measure itself.
- The shipped `libffmpegJNI.so` (both ABIs) has 4 KB ELF segment alignment (`p_align 0x1000`), not the 16 KB alignment
  16 KB-page devices need. Fixing that means a rebuild of the FFmpeg decoder, not an edit here.
- The ranged-request trial and the byte supply are learned per channel address and expire on their own; a channel that
  fails will fall back to the platform player's own connection for a few minutes.
