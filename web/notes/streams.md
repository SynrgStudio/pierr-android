---
title: Streams, addons and torrents
status: stable
updated: 2026-11-27
---

Pictures: `streams.jpg`, `settings-automatic.jpg` (the limits for automatic choices), `streams-live-seeds.jpg` (live
seed counts), `streams-try-another.jpg` (the "Try another stream" card).

## Where streams come from

- **Addons on the Stremio account**, in the account's order, once signed in.
- **Addons added by URL** in Settings (a `manifest.json`, a `stremio://` link or a bare base URL).
- **`stremio://` links** opened from a browser or another app.
- The app itself only adds OpenSubtitles v3, for subtitles. It ships no stream addons (`bundled_stream_addons`).

Each addon can be turned off or removed in Settings without touching the account.

## Asking the addons

Every enabled addon that serves streams for that kind of title is asked at the same time, and each one's results
appear as soon as it answers; a slow or broken addon shows its own error and doesn't hold the others back.

## Reading and sorting the results

Addons describe streams in free text. The app reads it into:

- **Quality:** 4K, 1080p, 720p, SD or unknown, from the name, description or file name.
- **Size**, **seeds**, **source** and **language flags** when the text has them.
- **Tags:** DV, HDR, HEVC, AV1, 10bit, Atmos, REMUX, BluRay, WEB, Multi, CAM.
- **Debrid cache:** whether a debrid service already has it (shown with a lightning mark).

Order within each addon: already cached on a debrid service first, CAM recordings last, then by quality, then by
seeds. Chips filter by quality (All, 4K, 1080p, 720p, Other).

## Live seed counts

The seeds an addon shows are what it saw when it indexed the torrent, sometimes months ago. Since 0.12.0, as the
list loads, the app asks `scrape_trackers` large public trackers how many seeds each torrent has right now (a UDP
"scrape", up to `scrape_per_request` torrents per request, about half a second for a whole list) and shows both:
"20 → 0 seeds". A torrent with no seeds now is faded, and the automatic choice goes by the live count.

- A tracker only counts the peers that announce to it, so a 0 is almost always a dead torrent, but not always.

## Play the best stream right away

An option in Settings → Playback. "Watch now" (and tapping an episode) then skips the list and plays the best
stream within the user's limits: highest quality (4K, 1080p or 720p) and largest file (any, 2, 5 or 10 GB). It never
takes a CAM recording, an external link or a torrent the engine can't play; it keeps the same release as the episode
before (Stremio's `bingeGroup`); and then prefers cached on a debrid service, the higher quality, enough seeds, and
the smaller file. Ties keep the addons' order. Seeds are the live count where a tracker answered (since 0.12.0).

- It waits for every addon, or `auto_pick_wait_s` s once it has a good stream, and never more than `auto_pick_max_s`
  s. Meanwhile the list is on screen with "Choosing the best stream…" and a **Let me choose** button.
- Nothing within the limits: the list stays, as without the option.
- A downloaded episode plays from the phone instead.
- Season downloads and smart downloads choose with the same rules.

## Continue with the same stream

If a title was started in the app, the sheet starts with "Continue with the same stream" and the minute it stopped
at, and resuming from anywhere else skips the sheet entirely. The title page keeps a **Streams** button to pick
another one.

## Kinds of stream

- **Direct links** play as they are.
- **Torrents** play through the built-in engine (below).
- **External links** (an addon that points to a website) are listed but can't be played in the app.
- **From other apps:** "Open with" or "Share" on a magnet link, a `.torrent` file or a video file plays it in the
  app's player, without a title page.

## The torrent engine

- librqbit, a Rust torrent engine, compiled for arm64-v8a and x86_64 and started through a thin JNI
  layer. It serves the chosen file over HTTP on 127.0.0.1, and the player streams from there while it downloads;
  librqbit fetches first the pieces the player is asking for.
- Results without trackers get public trackers added, as Stremio does. Since 0.12.0 they come from
  ngosang/trackerslist's "best" list (trackers that answered its daily check), fetched when the engine starts and
  kept `tracker_list_days` days; until then, or if it can't be fetched, the list built into the app is used.
- **Nobody sharing it:** when a torrent finds no peer in `no_peers_s` s, the player offers **Try another stream**
  (or keep waiting). It picks one from the same addons: the same quality first, never one already tried, a CAM
  recording or a torrent with no live seeds. New in 0.12.0.
- Right after the engine starts, it waits until the DHT has found some peers (at most `dht_wait_s` s, usually well
  under a second) before adding the first torrent; before 0.11.0, a torrent opened in that moment, for example from
  the "keep watching" card, could stay on "Connecting".
- A torrent opened again later reuses what was already downloaded. After the app was closed, that data is checked
  first (a few seconds for a large file); nothing is downloaded again. Its torrent file is kept too, so it skips
  fetching the metadata from peers (about 3 s).
- The cache is capped: folders untouched for 2 days are removed, then the oldest above `torrent_cache_gb` GiB.

## Mobile data

The app watches whether the current network is metered (mobile data, or a hotspot Android marks as metered):

- **Before playing** off Wi-Fi it asks ("Watching this can use several GB of your data plan"). The question can be
  turned off in Settings.
- **Torrents upload at `metered_upload_kib_s` KiB/s** while metered, the smallest limit librqbit accepts without
  dropping peers' requests; download speed isn't limited. Back on Wi-Fi the limit is lifted.
- Downloads wait for Wi-Fi unless the user allows mobile data.
