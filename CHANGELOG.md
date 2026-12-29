# 1.1.228 - 30 December 2026

- The playlist form plays on the built-in player from our own byte source: the cushion, the bytes held and the
  arrival rate are measured numbers now, and the panel prints them.
- A segment is handed to the player as it arrives, and the playlist is read ahead of the start, so the picture comes
  sooner on the form most of his live channels use.
- The INFO panel asks the player nothing while it is being drawn, so opening and closing it no longer holds the
  picture. It is full width with three columns and a trace of the rate and the cushion at each step from the tap.
- A SURFACE line says whether the player had a surface and what size picture it decoded: the built-in player attaches
  its surface before it starts and re-attaches it when it comes back.
- An error from an attempt that is over comes off the panel with the first frame, and Media3 prints its own error
  code and message instead of a question mark.
- A channel is marked dead only when every address it carries has failed, the mark clears on the first frame, and
  Next no longer skips a marked channel.
- The handover between the two players waits out the old connection, and the status line names the player that can
  play a channel when the one that failed is not it.

# 1.1.227 - 29 December 2026

- One counter, one place: stalls and reloads are drawn in the two tiles and no longer repeated in the body, so the
  panel cannot say 'stalls 1' in one column and 'STALLS 3' in another.
- FREEZES is spelled right.
- A number that cannot exist says why: BITRATE reads 'n/a (the player reports no bitrate for this stream)' and HEALTH
  ahead reads 'n/a (the platform player reports no buffered duration)' instead of a question mark.
- The cut list is applied field by field, so the settings and echoes he asked to have cut are gone from the body
  (level match, volume, speed, mode, worst, under 2s, pick, mute, the trace watch clock, 'asked nothing') while every
  number he reads stays.
- The panel fits at 1280x720 with nothing dropped: the six lines that fell off the bottom of his screen are back.

# 1.1.224 - 29 December 2026

- Media3 is the default player for every section except Quran radio. Your own pick for a section, what a channel has proved it plays on, and the playlist and high-rate rules still outrank it, and nothing switches engine while a channel plays.
- The information panel sits between the top line and the transport row: its top edge comes from what the top bar really draws, so the channel name, the LIVE mark and the resolution stay readable, and its bottom edge stops above the transport row while that row is up.
- Four ways out of the panel: OK, BACK, the remote's OK wherever the focus is, and a press anywhere on the panel.
- The surface is black from the moment a channel opens until that channel draws its own frame, so a dead channel can no longer show the previous channel's picture.
- A channel whose engine was marked failed can try that engine again after a fresh open.
- The panel records the video track, whether this box can decode it, and the player's own error.

# 1.1.226 - 29 December 2026

- The buffer's allocator is sized from the stream's own bitrate and the target, so it can hold what the panel says it is filling to. The cushion is floored by the bitrate, so a small heap costs bytes, not seconds.
- One line owns everything drawn over the picture: bottom of the screen, cleared by the first rendered frame, and the recovery line says the channel reopened.
- The corner preview starts the built-in player on its surface and tries the other engine once before failing. Live stays on the built-in player.
- The INFO panel is rebuilt with four headings - Player, Buffer, Health, Start - settings cut, and it fits at 1280x720 with nothing dropped.

# 1.1.225 - 29 December 2026

- The Player menu is as you photographed it: Media3, Built-in, External, then Apply Media3 to Live only and Apply Media3 to Live, Movies, Series, with the engine name following your pick; a second press takes it back.
- A live channel no longer waits for a buffer it cannot hold. The panel prints the target it can reach beside the one it wants, and says in words when even that is under a second of media.
- One line at a time over the picture: a new message replaces the old, and the starting line goes the moment the channel draws its first frame.
- The surface is black from the moment a channel opens until that channel draws its own frame.
- The panel sits between the top line and the transport row and prints its own rectangle; it also records the video tracks the extractor found and whether this box can decode them.
- A channel whose engine was marked failed can try it again after a fresh open.
- Held: the three-column rebuild of the INFO panel.

# Changelog

## 1.1.223 (versionCode 248)

- INFO: OK closes the panel on the remote, a mouse and a touch, and BACK closes it as well. The button is a child of the
  screen positioned from the panel's geometry and brought to the front, so nothing drawn over it can take the click.
- INFO: width, height and position come from one function and are centred on the screen; the panel cannot draw past an
  edge.
- The player's message lines wrap inside the screen, and the recovery line has its own lane above the transport row.
- A channel that delivered nothing on Media3 is remembered and opens on Built-in next time.
- The player name is remembered per server and rotates before the address form changes; a live channel no longer pays
  the server probe, and an attempt with another one behind it gives up in two seconds.

## 1.1.222 (versionCode 247)

- The category column is 35 percent of the width on every screen with the two panes, so counted and Arabic names are
  not cut. The selected category carries a thin accent bar on its left edge and the channel count sits in a quiet chip.
- One INFO window: the remote's INFO key opens the same panel the on-screen button does, and the Player, Buffer and
  List menus cannot be on screen with it. Closing it leaves nothing behind.
- The player row applies to the section you are in, and says so: inside Live it sets every live channel on every server
  and account and leaves Films, Series and Quran untouched. It no longer clears other sections' choices.
- A channel that delivered nothing on Media3 is remembered and opens on Built-in next time, chosen before the start.
- The panel says "NOTHING ARRIVING" with the time waited and the loader's own words when zero bytes have arrived,
  instead of calling it buffering. The "platform player owns the connection" line only appears on the built-in player.

## 1.1.221 (versionCode 246)

- The header buttons take a minimum height from the line they draw and grow when they need it, so no label can be
  drawn past the bottom of its own button whatever font the box reports. The two picture buttons draw their art inside
  the button, so the icons cannot be cut either, and a one-letter account name keeps a 40 dp box instead of drawing as
  a narrow pill. The row keeps a 12 dp inset at both ends.
- The INFO panel counts the rows it cannot fit honestly and hides them completely, so no half row and no stray
  characters are drawn at its edges. The volume and brightness readouts step aside while the panel is open.
- The player bar fits a 640 dp screen, so "List: Auto" is whole.

## 1.1.220 (versionCode 245)

- Sorting a large section folds each name once and sorts on the folded keys. Measured on 97,798 names, about two
  seconds became about a quarter of a second. Default order is untouched.
- Search reads the name where it is stored, so a keystroke no longer builds and folds a string for every row.
- Live channel numbers are one number per row instead of a map entry with two strings each, which takes tens of MB
  off the Live list.
- The server check is skipped on a server that already answered and whose player name is remembered: one less round
  trip before a film starts on a known server. A server with no memory still gets the check, and a refusal still says
  so in the same words.
- The header row carries the four icons with every label whole, and Settings on the screen at 42 px.

## 1.1.219 (versionCode 244)

- A live channel that has not produced a picture tries its other address form after four seconds instead of twelve;
  a channel that was playing and then stopped still gets twelve before anything is torn down.
- The start lines say "Starting (12 s)..." and carry no advice to switch player while the app is still working; that
  advice appears only when the channel is finally dead.
- A channel whose address is a playlist opens on ExoPlayer, on the playlist address itself.
- The Built-in player tries the channel's other address form itself and remembers the one that failed, so it no longer
  needs Media3 to have played the channel once.

## 1.1.218 (versionCode 243)

- A channel whose address is a playlist opens on ExoPlayer whatever the Player menu says, and opens on the playlist
  address itself rather than the first address the channel lists. That was the first attempt spent and the thirty
  seconds before a picture on those channels.
- The stop line appears only when the channel is finally dead: while a retry or a reopen is in flight the screen says
  the ordinary opening line, and the line clears itself the moment the picture arrives.

## 1.1.217 (versionCode 242)

- A live channel that hiccups is no longer torn down on the first short stall: the picture has 12 seconds to recover,
  and the reopen is skipped if it came back during the wait, so the buffer it had built is kept.
- A channel that has actually stalled here starts with a deeper cushion - four seconds more, never past the top live
  tier - and goes back to the short start after two clean starts.
- INFO shows which cushion was used and why.

## 1.1.216 (versionCode 241)

- The failure card is gone. A stream that stops is reported by the one line that says what happened, with Retry, Next
  and Back still on screen.
- The info panel is measured with no limit, so it trims its own text instead of pushing OK off the edge.
- A live match in the preview is no longer called "not a live channel": the preview and the adopted player both set
  the live hint.
- The 1.1.215 cover is off the fresh-open path.
- The stall watchdog is alive again; it had been dead since 1.1.214.
- Leaving the screen no longer releases the prepared next player.
- The dead-channel X is out of both lists.
- A row prints its category only where the rows come from more than one category: All, Recently watched, Favourites
  and search.
- Header labels are no longer vertically clipped.
- The header icons are not in this build.


One entry per release, newest first. The version code is the number the app and the update check compare, and it goes up with every release.

Releases before 1.1.22 are not listed. The app existed in earlier builds, but there is no record of what changed in them, so nothing is claimed here.

## 1.1.215 (240)

- Pressing OK on the corner preview carries the preview's own player into full screen again: no reload, no loading gap, on the built-in engine included.
- Opening a different channel covers the previous channel's picture until the new stream paints its own first frame. That is the old scene, and it is the only place it happens.
- The panel still says when a player was carried, so the two paths can be told apart.

## 1.1.214 (239)

- Our own byte supply is no longer switched off because the platform player stopped without a reason. That memory is kept per channel address, lasts two minutes instead of thirty, and only our own source failing can set it.
- The ranged request is remembered the same way: per address, with a cooldown, never for good.
- While the supply is off, the panel names the figures that cannot exist on the platform player's own connection instead of printing question marks, and the source line counts down live.
- The remote's INFO window updates about once a second while it is open, from its own tick.
- Both info surfaces fit between the top and bottom bars with no scrolling.
- The worst rebuffer measures stalls after the picture only; every counter starts again with each stream; a rebuffer older than the current start is discarded.
- A live channel is never carried over from the corner preview on the built-in player, so coming back to a channel shows the live edge, not the old scene.
- The decoder line says hardware, software or not reported. The panel records the frames, the time since the last frame and the position when a stall happens.
- The zap line names its two clocks: the picture from the press, the phases from the last start.

## 1.1.213 (238)

- The information panel is filled with the app's own background instead of a see-through black, so the picture no longer shows through the text.
- It has an OK button on every surface it can open on, so it can be closed with the remote from any of them.
- A TRACKS line says what the stream carries, from what the engine reports.
- The summary lines the Muse panel shows are added: the stream's formats, the playing time with speed and buffer fill on one line, the worst rebuffer and when it happened, the lowest buffer and the time spent under 2 seconds, the network rate against the stream's, how far behind live it is, the display refresh rate, and how long a trace has been watching.
- Everything fits the panel with no scrolling at 1280x720.

## 1.1.212 (237)

- Switch account: Up and Down move between the rows, so an account is reachable with the remote without landing on an arrow first.
- Left and Right step out to that row's two arrows and back into the row. The arrows are in the same place and still work with a mouse.
- A direction press that cannot move the focus is handed to the system instead of being swallowed, so no key press dies on this screen.
- One line at the bottom of that dialog says how to reorder.

## 1.1.211 (236)

- A channel that stops now says so in a card with three buttons: Retry, Next for the next channel, and Back. The yellow line keeps its words and still starts the channel again when pressed.
- The count in the header has its own slot on the right, so the search field no longer changes width when the count changes.
- An opening names its three steps - the saved list, the provider, the section - and marks the one that is running. A failure appears in the same place, with a Retry button under it.
- The information panel leads with four numbers: the attempt, the buffer ahead against its target, the decoder, and the stalls. Every line it carried before is still under them.
- Size and Columns: the chosen value is the one filled with the accent colour, and a line under both groups says what is set.
- A save of the accounts can no longer be read back as the previous list when the device's keystore is unavailable.
- A dialog's text is cleaned of addresses like every other surface, so a provider error cannot show an address with the account in it.
- A poster that will not decode is deleted and fetched once more, instead of being fetched again on every scroll.

## 1.1.210 (235)

- The server list carried inside the app is now the same list the app downloads, so a box that starts with no connection offers the same servers as one that has just fetched it.
- The native decoder library is stored uncompressed in the APK and loaded from the archive instead of being unpacked on install. Playback and every other behaviour are unchanged; the download is about 1.3 MB larger.
- The page, this file and the README now name the build that is actually published.

## 1.1.53 (78)

- A refresh now fetches only the part that is out of date. The stream list and the category list each have their own cache and their own time stamp, per account and per section.
- A part with no usable cache falls back to the full import for that part, so a refresh never brings back an empty list.
- The merge keeps the order you already have, adds new entries at the end in the server's order, drops what the server no longer lists, and never doubles an entry. Channel numbers do not change.

## 1.1.52 (77)

- The INFO button moved out of the control row, which scrolls, into the top bar immediately left of Player.
- It is in the same place every time the controls come up, in live, movies and episodes.

## 1.1.51 (76)

- The seek bar now hides with the rest of the controls instead of staying on screen after they go.
- An INFO button in the control row opens the same panel the INFO key opens.
- The byte limit on the endless live buffer now actually limits it, and a player kept across a reconnect no longer holds on to an old buffer size after you change it.
- The panel shows the buffer the app is aiming for and the most it has held on that stream.

## 1.1.50 (75)

- Each section shows when its list was last brought in, and shows nothing when it never was.
- While a section loads, the wait line says what it is doing: downloading channels, movies or series, then inserting them with the real count.
- A Sort button cycles default, A to Z, Z to A, channel number and newest first, remembered per section. The category counts follow the order.
- INFO works in movies and episodes too, and the panel names the real container instead of calling everything .ts.

## 1.1.49 (74)

- A video decoder choice per channel: automatic, hardware only, or software only.
- Hand the current stream to another player installed on the box, such as VLC or MX Player.
- Set the player for all live, or for all movies and series, in one go.
- On live, an endless buffer option that fills up to 120 seconds within a byte limit.

## 1.1.48 (73)

- An INFO panel for measuring playback: buffer held, the target, bitrate against the rate actually arriving, decoder with resolution and codec, rebuffers, seconds spent buffering, dropped frames, engine and container, reload count.
- Three real buffer sizes for live, small, normal and large, with a step up after a real stall.
- The Diagnostics setting decides whether the panel starts on.

## 1.1.47 (72)

- The update check moved inside the login screen, so it no longer runs in a separate start-up screen. On the TV that separate screen had kept the app from opening in 1.1.44 and 1.1.45.
- Below the minimum version the login screen is replaced in place by the update screen, with Update now and Exit, and Back does nothing there.
- Any error, or a check that takes longer than eight seconds, lets the app open.
- Accounts can be imported from a file on the first-run screen.

## 1.1.46 (71)

- A fallback build with the update gate taken out of the launch path, for the box where the gate kept the app from starting.
- Everything else is the same as 1.1.45.

## 1.1.45 (70)

- Hotfix for the update gate: it now runs on the same base as every other screen, and every part of it is guarded, so an error opens the app instead of closing it.
- The check gives up after eight seconds.

## 1.1.44 (69)

- A hard update gate. The app checks the published version before anything else is usable, and below the minimum version it refuses to open and offers the update instead.
- A cancelled or failed install leaves the update screen in place.

## 1.1.43 (68)

- An export can be saved to a folder you pick, using a folder browser built into the app for boxes that have no system file picker.
- targetSdk 29 and the storage permission that goes with it, used only on Android 10 and below. On Android 11 and newer the folder browser is not offered and the system picker is used.

## 1.1.42 (67)

- HLS streams play again: the player went back to its standard HLS source.
- The switch away from ExoPlayer when no picture appears now waits 10 seconds and only happens before playback starts.
- A stall watchdog on both engines reopens the stream when the picture stops moving.
- Clearing a section now clears its saved playback positions too.

## 1.1.41 (66)

- A Clear button in the header with Clear history and Clear favourites for the section you are on.
- Each one asks first and names the count, and nothing on the other two sections is touched.
- Settings keeps its clear-everything entry.

## 1.1.40 (65)

- Live channels open on the built-in player again by default, and movies and episodes stay on ExoPlayer.
- A channel or a server that has worked on ExoPlayer is remembered and opens there next time.
- Transport stream flags, so channels that do not send access unit delimiters still play.
- If ExoPlayer draws no picture within four seconds, the channel switches to the built-in player and remembers that.

## 1.1.39 (64)

- Built with the transport stream flags and the four-second switch, and replaced by 1.1.40 before it was sent to the TV.

## 1.1.38 (63)

- New buffer numbers for live and for files: one target instead of a minimum and a maximum, 30 seconds on a normal box and 25 on a low-memory box, and 5 seconds in hand after a rebuffer.
- Playback still starts after 1.5 seconds.

## 1.1.37 (62)

- A backup that cannot be built now fails and says why, instead of writing an empty file and reporting success.
- That empty file was what made the app's own export unreadable on import.

## 1.1.36 (61)

- Only one section's catalogue is held at a time, and each account's list is released as soon as its items are merged into the one on screen.
- A section too big to hold now shows "Not enough memory for this section. Try one account at a time." and keeps what is already on the screen, instead of closing the app.

## 1.1.35 (60)

- Export writes into the app's own folder when the box has no file picker, or when the chosen file cannot be written, and shows the full path. Nothing fails silently.
- A centred wait message for real waits, in place of the thin progress bar.

## 1.1.34 (59)

- Switching back to a section reuses the rows it already had, instead of walking the whole catalogue and rebuilding the list.
- History, favourites and hidden categories are read once and kept, so a section switch is a comparison instead of three reads.

## 1.1.33 (58)

- Closed the remaining open files and connections on every path, and moved the episode cache off the database to a small file per account and series.
- The two calls that blocked the screen, reading track information and reading the episode cache, now run in the background.
- The player's top bar is two lines, about half the height of the one before, with a larger title and a technical line under it.
- Fixed the selected tab showing the wrong colour.

## 1.1.32 (56)

- The player's top bar is one compact line: channel number and name, resolution, video codec, audio track, clock and category, dropping the least useful item first.
- A file name that only repeats the title is dropped.
- Settings uses the main screen's background, and the settings grid fits at any density.
- A per-series episode cache, and no loading spinner when a cached list is already there.

## 1.1.31 (55)

- The channel playing in the corner is marked in the list again, in the app's blue, and the mark survives a return from the player with a remote or a mouse.
- The favourite star and the watched progress bar repaint again.

## 1.1.30 (54)

- Watching something no longer invalidates the catalogue, which was what made the way back from the player and the section switch slow.
- The counts on recently watched and favourites update in place, and a refresh that brings the same list back no longer touches it.
- The loading spinner comes down as soon as there is a list to show.

## 1.1.29 (53)

- Coming back from the player only drops the rows whose marks changed.
- A section switch hands the list to the adapter once instead of twice.
- Watch history and favourites export to a JSON file and import back, and the file holds no server name, username or password.

## 1.1.28 (52)

- A section switch no longer throws the posters away, which was what made it look slow.
- Posters start loading as soon as rows exist, three at a time, and one download serves every row that asks for the same poster.
- A section you already opened keeps its rows, its counts and its category list.

## 1.1.27 (51)

- The last database dependency is gone; the channel lists come from the file cache.
- Row text is built once per item, posters are decoded at the size they are drawn, and nothing is decoded while the list moves.
- Accounts are fetched in parallel, and the player takes the catalogue by reference instead of copying it.
- A new adaptive icon, a new banner, and a safe margin for the edges of the screen on five screens.

## 1.1.26 (50)

- Adaptive buffer: every stream starts on the smallest profile and steps up one profile after a real stall, at most twice, without restarting the stream or losing the picture.
- The step costs no extra memory.

## 1.1.25 (49)

- The remote walks all four directions in the player, and live keeps up and down for changing channel.
- Switching between live, movies and series is instant: each section keeps its own catalogue, category and scroll position.
- Settings fits on one screen at any density, in three columns.
- Back steps up one stage, and the mouse wheel no longer changes the volume in the player.

## 1.1.24 (48)

- The player is remembered per server, so switching servers never inherits another one's player, and a server known to work skips the check. It is forgotten after two failures, or from the player menu.
- The server check is one round instead of three, with a Cancel button, so a bad server costs seconds instead of minutes.
- Catalogue requests retry twice on their own before an error is shown, and the poster cache now trims itself while the app is in use.
- Movies and Series open from the saved list on a manual refresh, and the next episode's connection is warmed while the current one plays.

## 1.1.23 (47)

- Player focus is granted after the overlay is visible and works with a mouse or an air pointer, and the skip buttons and centre play/pause show focus again.
- OK presses the focused button instead of only toggling the overlay, and up and down walk the control row for movies and episodes while live keeps its channel keys.
- A key handler that throws now shows the key and the error on screen instead of swallowing the press.

## 1.1.22 (46)

- Fixed the crash when opening the Movies catalogue in grid view.
- Every label that could be empty is passed as empty text instead of nothing, across the lists, both side panes, seasons and episodes, the account list, settings and the dialogs.
