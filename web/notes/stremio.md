---
title: The Stremio account and sync
status: stable
updated: 2026-12-05
---

Pictures: `home.jpg` (the sign-in card), `settings-account-addons.jpg`, `home-handoff.jpg` (the "Pick up where you
left off" card), `handoff-notification.jpg` (the "Keep watching here?" notification with Download the rest),
`streams-download-on.jpg` ("Download on" a stream), `devices-received-notification.jpg` (a download sent from the
computer), `settings-devices.jpg` (the account section with "Take downloads from your other devices").

## Signing in

Email and password of a Stremio account, in Settings or from the card on Home. The password is used once to open
a session; the app keeps the session key, never the password. Signing out forgets the key. Everything works without
an account too, with the data kept only on the phone.

## What comes from the account

- **Addons**, in the account's order (stream and subtitle addons; the account's metadata addons are used for
  episode lists, below).
- **Continue watching:** the newest titles in progress on any device, with the episode and position.
- **The library**, shown as "My list".
- **Watched episodes and movies.**
- **The per-series bell** ("notify me about new videos"), kept in step with the app's own.

## How the sync works

Stremio keeps one record per title (a "library item", keyed by IMDb id) in its datastore, with the playback state:
the video in progress, the position, and the watched marks. The app reads and writes those same records through
Stremio's API, the way Stremio does.

- **Pull:** when the app opens or comes back, at most once a minute; offline is normal and stays quiet.
- **Push:** when the player pauses, exits or finishes (bursts are collapsed into one write), when a title is added
  to or removed from My list, and when something is marked watched.
- **Merge rules:**
  - Newer wins, per title.
  - A title finished or removed from Continue watching on another device is dropped here too.
  - Something added to the list elsewhere comes in; something removed elsewhere after it was added here goes away.
  - Titles added on the phone before signing in are uploaded.
- **Removing from Continue watching** sets the position back to 0 in the account, which is how Stremio takes a
  title out of its own Continue watching.
- **Finishing an episode** sets its watched mark and moves Continue watching on to the next episode from the start,
  like Stremio.

## Watched marks in Stremio's format

In the app, "watched" is simply progress at the end. In Stremio, a series' watched episodes are a bitfield over its
list of videos: `{anchor video id}:{length}:{base64 of the zlib-compressed bits}`. The bits only mean something
against the same video list, sorted the same way (season, episode, release date), taken from the account's first
metadata addon, usually Cinemeta, just as Stremio does.

- If the order were different, marks would land on the wrong episodes; so the app builds the list the same way and
  has unit tests that decode and encode stremio-core's own examples.
- Marks can be set per episode, per season, or for a movie, from the title page and from Continue.

## Other devices

Stremio on any device uses the same account data, so the phone and Stremio see the same Continue watching, list and
watched marks.

## Keep watching on another device

Since 0.11.0, something stopped on another device signed in to the same account (Pierr for Windows, or Stremio)
can be picked up on the phone, and the other way around. There is no server of Pierr's own: it is the account's
library records.

- **On the phone:** when a pull brings a newer position for a title from elsewhere, Home shows a card ("Pick up
  where you left off", with Keep watching and Not now), for `handoff_window_hours` hours. With the app closed, a
  background job checks every `handoff_check_min` minutes and shows a notification (with any connection since
  0.13.1; before, only on Wi-Fi); it only downloads the library when the account says something changed. The notification can be turned off in Settings (the switch
  shows when signed in). Since 0.13.0 it has a **Download the rest** button (`downloads.md`).
- **Sending:** the player's devices button pauses and writes the position at once, so it is on the account before
  the other device looks. Stopping the player the usual way also writes it, as before.
- **The stream travels too:** Stremio's records drop fields they don't know, so the stream (a torrent or a link,
  with its addon's name and title) goes in a separate hidden record of the same library, which Stremio doesn't
  show. The other device continues from the same stream without asking; Pierr for Windows reads and writes the same
  record. Files from the phone's storage are not shared.
- Stremio itself shows the new position in its Continue watching, but doesn't send notifications for it.

## Download on another device

Since 0.14.0, a stream can be downloaded on another device signed in to the same account (another phone with Pierr
0.14.0, or Pierr for Windows 0.4.0), from the phone and the other way around. Like Keep watching, there is no server
of Pierr's own: the request is a hidden record in the account's library.

- **Choosing:** signed in, a stream's download button opens a menu: "Download on" this phone, or one of the others
  by name (a phone or computer icon). With no other devices yet, the menu has this phone and a note on how they show
  up (since 0.14.1; in 0.14.0 the button then downloaded here without asking). Signed out, it downloads here.
- **Arriving:** the other device starts it the next time it checks the account: within a minute with Pierr open (the
  app looks every `foreground_check_s` seconds while on screen), or at the background check every
  `handoff_check_min` minutes on a phone. A request older than `send_window_days` days is not started.
- **With Pierr closed on the phone:** Android doesn't let an app start a download by itself from the background, so a
  notification says what came in ("Living room PC sent you a download · Tears of Steel · Tap to start downloading");
  tapping it starts the download, with the usual progress notification. Pierr for Windows starts it on its own and
  shows a Windows notification.
- **The devices:** each install writes a card in the account (a name, phone or computer, and when it was last seen),
  at most once a day or when its name or switch changes. Devices not seen for `device_shown_days` days drop out of
  the menu. The name is the phone's own until changed in Settings → Stremio account, where **Take downloads from
  your other devices** (on by default) also takes the phone out of the others' menus.
- **What travels:** the title, the episode and the stream (a torrent or a link), not files from the phone's storage.
  The download follows the receiving device's own settings (Wi-Fi only, storage).
