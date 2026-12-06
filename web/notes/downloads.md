---
title: Downloads
status: stable
updated: 2026-12-05
---

Pictures: `streams.jpg` (the ⬇ button on a stream), `downloads.jpg`, `my-list.jpg`, `settings-automatic.jpg`
(smart downloads and the SD card), `handoff-notification.jpg` and `continue-download-rest.jpg` (the two places to start
"Download the rest"), `downloads-rest.jpg` (a saved rest, "From 6:15"), `settings-alerts-wifi.jpg` (Download on Wi-Fi
only).

## Using it

- Every stream in the stream sheet has a ⬇ button: it saves that movie or episode to the phone.
- Downloads keep going in the background, with a progress notification, and a second one when a title is ready to
  watch offline.
- They live in the **Downloads** tab of the bottom bar (since 0.14.2; before, My list → Downloads), whose icon
  shows how many are downloading, with progress, speed and size while downloading, the space used and free on
  the phone, and a menu per title to pause, resume, cancel or delete. A download shows "Waiting for Wi-Fi" when it
  is held back by the Wi-Fi-only setting.
- **Wi-Fi only** by default (Settings → Downloads).
- **On another device:** since 0.14.0, signed in to Stremio, the button asks where: this phone or one of the
  account's other devices (see "Download on another device" in `stremio.md`).
- **Offline:** a downloaded title plays from the phone with no connection; in a series, the next episode also plays
  from the downloads.

## Download the rest

Since 0.13.0, something half watched can be saved from where it was left, without the part already seen:

- **From the notification:** the "Keep watching here?" notification (something left on another device, see
  `stremio.md`) has a **Download the rest** button. It starts the download right away, without opening the app; the
  usual progress notification follows. Tapping the notification itself still opens the player at that point.
- **From Continue:** each title's menu has **Download the rest**, while it isn't downloaded or downloading.
- **What is saved:** from `rest_margin_pct`% of the file before the place where it was left to the end, plus the
  file's first `rest_head_mb` MiB (its headers, which the player needs). When less than `rest_whole_below_pct`% would
  be left out, the whole video downloads. It uses the stream that was being watched (on the other device too), or
  the best one by the automatic rules when there is none.
- In Downloads it says where it starts ("From 1:02:00") and the size of what was actually saved.
- **Playing it** starts where it was left and works offline. The seek bar doesn't go back before the saved part; if
  the file still can't play from there, the player switches to the stream online at the same point.
- **How:** the file keeps its full size with a hole in the middle that takes no space (a sparse file). Torrents
  download only the pieces of the parts that are read; direct links use HTTP range requests and resume where they
  stopped.

## A whole season

The download button next to "Episodes" on a series page queues every released episode of the selected season that
isn't downloaded yet, after a confirmation. Each one gets the best stream within the limits set for automatic
choices (`streams.md`), keeping the same release from one episode to the next. It keeps going if the page is closed,
and says how many it queued and for how many it found nothing.

## Smart downloads

An option in Settings → Downloads. When an episode watched from a download counts as watched, the app downloads the
next one (with the same release when it can) and deletes the one just watched. The player keeps reading the file it
has open, so deleting it doesn't cut the credits.

## SD card

With a card in the phone, Settings → Downloads offers where new downloads go: the phone or the SD card. It uses the
app's own folder on the card, which needs no permission (and Android removes it with the app). Downloads already
saved stay where they are. Torrents finish in the engine's cache on the phone and are copied to the card; on the
phone itself they are moved instead.

## How it works

- One download per video, run in a foreground service (`dataSync`), which Android lets keep going while the app is
  in the background.
- **Direct links** are downloaded over HTTP.
- **Torrents** are downloaded by the same engine that streams them. A downloading torrent is "pinned" so closing the
  player doesn't pause it, and when it completes the file is moved (renamed on the same storage, not copied) into
  the app's downloads folder.
- **Subtitles** are downloaded first, while there is internet: the one the user picked for that title, if any, plus
  up to three in the title's subtitle language (four files at most), so they work offline too.
