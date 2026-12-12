# EgyMayor Stream

A TV app for watching live channels, movies and series from your own IPTV provider. It works with Xtream Codes servers and with M3U playlists, keeps the channel and film lists on the device so they open fast, and plays with the player built into the box or with ExoPlayer.

There is no account to create here and no service to buy. You point the app at the provider you already have.

## Requirements

- Android 4.4 (API 19) or newer. Built against targetSdk 29.
- A 32-bit (armeabi-v7a) or 64-bit (arm64-v8a) box. Both are in the same APK.
- An Xtream Codes account (server, username, password), or an M3U playlist address or file.
- A remote or a mouse.
- A network connection to your provider, and to this repository for the update check.

## Install

1. Download the newest `EgyMayorStream-vX.Y.Z.apk` from this repository.
2. On the TV, allow installs from unknown sources for the app you use to open the file. On most boxes this is under Settings, then Security.
3. Open the file and confirm the install.
4. Start the app, add your account, and pick a channel.

A newer version installs over an older one and keeps your accounts, history and favourites. The package is `com.egymayor.liteiptv` and every release is signed with the same certificate, which is what allows the update to install over the build you already have.

## Accounts

- Any number of accounts, either Xtream Codes or M3U. An M3U account can point at a URL or at a file kept on the box.
- One account at a time, or All accounts at once. With all accounts selected the sections are merged in account order and each row carries its account name.
- Add, edit and remove accounts. Removing an account also clears its cached lists, its history and its favourites.
- Accounts import from a JSON file, including from the first-run screen.
- The stored account list is sealed with the device's own keystore where the box has one, with a plain fallback on boxes where that is not possible.

## Browsing and search

- Three sections: live, movies and series.
- A category pane on the left, with a count on every category.
- A search field over the list, and a Sort button that cycles default, A to Z, Z to A, channel number and newest first. The order is remembered per section.
- Each section shows when its list was last brought in, and says nothing when it never was.
- While a section loads, the wait line names the phase: downloading channels, movies or series, then inserting them with the real count.
- A small preview in the corner keeps a live channel playing while you look through the live list.

## Players and engines

- The built-in player (Android's own MediaPlayer) and ExoPlayer 2.18.6. The engine menu only lists what the build on the box actually has.
- Hand the stream to another player installed on the box, such as VLC or MX Player, instead of playing it in the app.
- The engine can be set per section, so live, movies and series can each use a different one.
- The engine is remembered per channel and per server: a channel that worked on ExoPlayer opens there next time.
- Video decoder per channel: automatic, hardware only, or software only.
- Picture mode, speed, audio track and subtitles from the player overlay. The picture mode you choose and the audio and subtitle language are remembered for that channel or title.
- On the remote, up and down change channel in live whether the controls are up or hidden. In movies and episodes all four directions move through the controls and the panes.

## Buffering

- Three buffer sizes, small, normal and large, with a byte target as a guard.
- On Auto a stream starts on the small profile and steps up one profile after a real stall, at most twice, without restarting the stream or losing the picture. A profile you pick by hand is never overridden.
- An endless live buffer option that fills as much as it can within a byte limit.
- Live has no position on screen and no seeking, so the delay a buffer adds is not visible.

## Lists, history and favourites

- Watch history and resume positions per section, and favourites per section.
- Continue watching and recently watched rows.
- Clear history or clear favourites for the section you are on, without touching the other two sections. Each asks first and names the count.
- Categories you do not use can be hidden.

## Export and import

- Watch history and favourites export to a JSON file, through the system file picker, or through a folder browser built into the app on boxes that have no picker.
- Accounts import from JSON.
- An exported history file carries a keyed fingerprint of server and user instead of the credentials themselves, so it holds no server host, username, password or token.

## Updates

- The app reads `version.json` from this repository on open and when it comes back to the foreground, at most once every 15 minutes.
- Below the minimum version, the login screen shows the update instead of the login form, with Update now and Exit. Back does nothing on that screen.
- A check that fails, or takes longer than eight seconds, lets the app open rather than trapping you outside it.
- The downloaded APK is checked for package name, signing certificate, version code and SHA-256 before the system installer is asked to install it. A cancelled install leaves the update screen in place.

## Diagnostics

- The INFO panel shows the buffer held, the target asked for, the peak held on this stream, bitrate against the rate actually arriving, resolution and decoder, rebuffers, seconds spent buffering, dropped frames, engine and container, reloads and playback state.
- It opens with the INFO key on the remote or the INFO button in the top bar. The Diagnostics setting decides whether it starts on.

## How the update check works

The app reads one fixed address:

```
https://EgyMayor.github.io/EgyMayorStream/version.json
```

Only that address, and the APK link inside the file, are accepted. The reply is capped at 16 KB and no cached copy is used.

Fields the app reads:

| Field | Meaning |
| --- | --- |
| `versionCode` | Integer. Compared with the installed code. A higher number is a newer version. |
| `versionName` | Text shown in the update prompt, for example `1.1.53`. |
| `apkUrl` | Full address of the APK to download. |
| `sha256` | Lowercase hex SHA-256 of that APK file. The download is rejected if it does not match. |
| `notes` | Short text shown before installing. |

Unknown fields are ignored. `size` is written by whoever publishes the file and is informational; the app does not use it.

The published file looks like this:

```json
{
  "versionCode": 78,
  "versionName": "1.1.53",
  "apkUrl": "https://EgyMayor.github.io/EgyMayorStream/EgyMayorStream-v1.1.53.apk",
  "size": 2340763,
  "sha256": "c7ae75e9360df736f169a450126038637e930b5b9b0ea0068c6bf2d7e688cd62",
  "notes": "Short text shown in the update prompt."
}
```

`version.json` must always point at the newest APK. An older file leaves the app checking for a version it cannot get.

## What is in this repository

- The APK of each release, named `EgyMayorStream-vX.Y.Z.apk`.
- `version.json`, the file the app reads to find an update.
- `README.md` and `CHANGELOG.md`.

Nothing else is needed to install or update the app. There is no other server and no configuration file.

## Not in this version

No EPG, no recording, no multiview, no parental control, and no bundled software video decoder. The decoder choices are the ones the box itself provides, and the bundled FFmpeg extension is audio only.
