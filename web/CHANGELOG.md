# Changes to Pierr for Android's corpus

## 2026-12-06 (0.14.2)

- For Pierr for Android 0.14.2: Downloads becomes a tab of the bottom bar, between My list and Settings, with the
  number of active downloads on its icon. My list keeps only the stats button. Download notifications open the tab.
- `facts.toml`: version; APK sizes of the published release (21.1 and 22.9 MB, unchanged when rounded).
- `downloads.md`: where downloads live. `metadata.md`: the tab bar's six tabs. `rules.md`: rule 7 says 0.14.2.
- What stops being true: "Downloads is in My list" (a button there), and "the tab bar has five tabs".
- Pictures: those with the tab bar show the old five tabs, and `downloads.jpg` shows the old header with a back
  button and no tab bar. Not retaken yet.

## 2026-12-06 (0.14.2 pictures)

- Retaken with 0.14.2's six-tab bar, in the same state as before (no Stremio account, the demo addon, Tears of Steel
  halfway and downloaded, Percy Jackson and Blade Runner 2099 in My list): `home.jpg`, `continue.jpg`, `search.jpg`,
  `my-list.jpg`, `downloads.jpg`, `settings-account-addons.jpg`.
- `my-list.jpg` now has only the stats button; `downloads.jpg` is the tab (no back button). `facts.toml`: their
  descriptions. `downloads.md`: `my-list.jpg` is no longer one of its pictures.
- Other pictures with the tab bar (title pages, player, settings sections) still show five tabs.

## 2026-12-05 (0.14.1)

- For Pierr for Android 0.14.1, a fix release.
- `facts.toml`: version; APK sizes of the published release (21.1 and 22.9 MB, unchanged when rounded).
- `stremio.md`, `downloads.md`: signed in, the download button always asks where; with no other devices yet the menu
  has this phone and a note on how they show up. `rules.md`: rule 7 says 0.14.1.
- What stops being true: "with no other devices, the download button downloads here" (only signed out now).
- The picture `streams-download-on.jpg` (with a device in the menu) is still right.

## 2026-12-05 (credits)

- `rules.md`, rule 6: `streams-download-on.jpg` and `devices-received-notification.jpg` show Tears of Steel (its
  artwork, or its title in the notification) and carry its credit. `settings-devices.jpg` shows neither movie.

## 2026-12-05 (0.14.0)

- For Pierr for Android 0.14.0: "Download on another device".
- `facts.toml`: version; APK sizes of the published release (21.1 and 22.9 MB); new behavior facts
  `foreground_check_s`, `device_shown_days`, `send_window_days`; `handoff_check_min` also covers downloads sent here.
- `stremio.md`: a "Download on another device" section. `downloads.md`: the download button can ask where.
  `privacy-and-content.md`: what the account now also holds (each install's name and the downloads sent to it, as
  hidden records). `rules.md`: rule 7 says 0.14.0; rule 8 says how the three new pictures were taken with an account.
- New pictures: `streams-download-on.jpg`, `devices-received-notification.jpg`, `settings-devices.jpg` (an account
  signed in, its address shown as you@example.com, made-up device names; see the note above them in `facts.toml`).
- What stops being true: "a download can only be started on the device you're using"; "with the app open, something
  left on another device is only picked up when the app opens or comes back" (now also every minute while on screen).

## 2026-12-05 (0.13.2)

- For Pierr for Android 0.13.2, a fix release: the update card's short notes no longer list headings ("### New").
- `facts.toml`: version; APK sizes of the published release (21.0 and 22.8 MB, the same bytes as 0.13.1).
- `install-and-updates.md`: the update card shows the notes in short. `rules.md`: rule 7 says 0.13.2.

## 2026-12-05 (pictures)

- New pictures of 0.12.0 to 0.13.1 (same emulator and conditions as the others, no account; see the note above them
  in `facts.toml`): `home-handoff.jpg`, `handoff-notification.jpg`, `continue-download-rest.jpg`,
  `downloads-rest.jpg`, `streams-live-seeds.jpg`, `streams-try-another.jpg` (landscape), `settings-alerts-wifi.jpg`.
- `facts.toml`: their `media` entries. The notification was posted by the app's own code for an entry marked as left
  on another device, since the background check needs an account.
- `stremio.md`, `downloads.md`, `streams.md`, `continue-and-alerts.md`: the pictures in their "Pictures" lines.
- `rules.md`: rule 6 credits Tears of Steel and Sintel in the new pictures.

## 2026-12-05 (0.13.1)

- For Pierr for Android 0.13.1.
- `facts.toml`: version; APK sizes of the published release (21.0 and 22.8 MB, unchanged when rounded); the
  `handoff_check_min` and `episode_check_hours` facts say the checks run with any network, or only on Wi-Fi with the
  new setting.
- `stremio.md`: the handoff check no longer waits for Wi-Fi.
- `continue-and-alerts.md`: the "Check only on Wi-Fi" setting.
- `rules.md`: rule 7 says 0.13.1.
- What stops being true: "the handoff notification only comes on Wi-Fi".

## 2026-12-05 (0.13.0)

- For Pierr for Android 0.13.0.
- `facts.toml`: version and date; new behavior facts `rest_margin_pct`, `rest_whole_below_pct`, `rest_head_mb`.
- `downloads.md`: "Download the rest" (the handoff notification's button and Continue's menu): only from a little
  before where it was left, the seek bar's floor, the online fallback, the sparse file.
- `stremio.md`: the handoff notification's new button.
- `rules.md`: rule 7 says 0.13.0.
- APK sizes of the published release: 21.0 and 22.8 MB (unchanged when rounded).
- No pictures of the button or the menu item yet.

## 2026-12-04 (0.12.0)

- For Pierr for Android 0.12.0.
- `facts.toml`: version and date, APK sizes (21.0 and 22.8 MB, unchanged when rounded); new behavior facts
  `scrape_trackers`, `scrape_per_request`, `no_peers_s`, `tracker_list_days`.
- `streams.md`: live seed counts ("20 → 0 seeds"), "Try another stream" after 20 s without a peer, and the public
  trackers now fetched from ngosang/trackerslist; the automatic pick uses the live seed count.
- `rules.md`: rule 7 says 0.12.0.
- No pictures of the live counts or the "Try another stream" card yet.

## 2026-12-03 (0.11.0)

- For Pierr for Android 0.11.0.
- `facts.toml`: version, APK sizes; new behavior facts `handoff_window_hours`, `handoff_check_min`, `dht_wait_s`.
- `stremio.md`: "Keep watching on another device", including the stream that travels in a hidden library record.
- `player.md`: the media card's 10 s buttons, artwork and clean file names; the player's devices button.
- `streams.md`: the torrent engine waits for the DHT before the first add.
- `rules.md`: rule 7 says 0.11.0.
- No pictures of the new card, notification or button yet.

## 2026-12-03 (0.10.0)

- For Pierr for Android 0.10.0.
- `facts.toml`: version and date, APK sizes.
- `player.md`: media controls now include the media notification, quick settings and the lock screen (0.9.0 had
  only the headphone and Bluetooth buttons). No picture of them yet.
- `rules.md`: rule 7 says 0.10.0.
- Not in the corpus on purpose: the one-time Home card that points to Pierr for Windows (it links to the page's
  `#windows` section).

## 2026-12-03

- `media/`: every screenshot taken again with 0.9.0 (they were of 0.7.0 and 0.8.0, and said Harbor), plus
  `player-subtitle-file.jpg`. The comment and `what` fields in `facts.toml` follow them.
- `player.md`: media controls are only the headphone and Bluetooth buttons. 0.9.0 shows no controls in the
  notification shade or on the lock screen, as its release notes first said.
- `rules.md`: rule 7 says 0.9.0.

## 2026-12-02

- For Pierr for Android 0.9.0, the first release with the name Pierr inside the app.
- `facts.toml`: version and date, APK sizes. The counts (strings, lines, files, tests) are still those of 0.8.0.
- `overview.md`: "Open with".
- `player.md`: subtitle files from the phone, media controls.
- `streams.md`: playing from other apps; what happens to a torrent's data after the app is closed.
- The app is now called Pierr (it was Harbor until 0.8.0):
  - `facts.toml`: `name`, `short_name`, and the repo, download and releases links (the repo is now
    `SynrgStudio/pierr-android`); `inspired_by` is gone; `site` is now `https://pierr.synrgs.tech`.
  - Every note says Pierr. `overview.md`, `decisions.md`, `streams.md` and `stremio.md` no longer mention the
    Harbor desktop app.
  - `rules.md`: rule 3 is only about Stremio now; rule 4 says the page uses only the name Pierr.

## 2026-11-27

- For Harbor for Android 0.8.0.
- `facts.toml`:
  - project version and date, APK sizes, languages (3), translated strings, lines and files of Kotlin, unit tests;
  - new behavior facts: `saga_max_parts`, `volume_boost_max_pct`, `intro_jump_min_s`, `intro_jump_max_s`,
    `intro_learn_window_min`, `auto_pick_wait_s`, `auto_pick_max_s`, `widget_titles`, `unit_tests`;
  - the phone measurements are still those of 0.1.0 and 0.2.0.
- New notes: `cast.md` (Play on a TV) and `stats-and-backup.md`.
- Updated notes:
  - `overview.md`: the new features, and three languages;
  - `metadata.md`: people pages, sagas, where to watch;
  - `player.md`: subtitle style, second subtitle, sound (night mode, dialogue, boost), skip intro;
  - `streams.md`: "Play the best stream right away";
  - `downloads.md`: whole seasons, smart downloads, SD card;
  - `continue-and-alerts.md`: the home screen widget;
  - `languages.md`: Brazilian Portuguese;
  - `decisions.md`: Wikidata without a key, two ways to the TV, intros learned from the user, one set of rules for
    automatic choices, the second subtitle drawn by the app, three languages;
  - `limits.md`: casting is no longer missing, its own limits, three languages, where to watch needs a key;
  - `privacy-and-content.md`: Wikidata, TVs on the network, Google's Cast library (only started from the TV list),
    backups without secrets;
  - `build.md`: Cast, the widget, the tests, the fake TV and the series demo.
- `rules.md`: the TV in the pictures is a pretend one; "Where to watch" credits JustWatch.
- `media/`: screenshots of 0.8.0's new screens (listed in `facts.toml`).

## 2026-11-26

- First version of the corpus, for Harbor for Android 0.7.0.
- `facts.toml`:
  - project, links, signing certificate, the phone the numbers were measured on, and the app's colors and font;
  - the release: APK sizes, minimum Android, languages, translated strings, lines of code, bundled addons, API keys;
  - behavior from the source: mobile data upload limit, next-episode prefetch, autoplay countdown, skip and swipe
    seek, episode check interval, New episodes / Coming soon windows, torrent cache, shortcuts, "watched" threshold;
  - phone measurements of 0.1.0 and 0.2.0: cold start, janky frames, frame time percentiles.
- `notes/`: overview, decisions (why it is built this way), metadata, stremio (account and sync), streams (addons and
  torrents), player, continue-and-alerts, downloads, install-and-updates, languages, performance,
  privacy-and-content, build, limits.
- `data/phone-measurements.csv`: the raw phone numbers.
- `media/`: the icon and 24 screenshots of 0.7.0 taken on 2026-11-26 (English, plus two in Spanish).
- `rules.md`.
