<div align="center">

<img src="docs/images/icon.png" width="112" alt="hReader icon">

# hReader

**A calm Android reader for your own FreshRSS or Miniflux server.**<br>
Full articles, offline, read aloud. No ads, no tracking, no hReader account.

[![CI](https://github.com/Hiosdra/hReader/actions/workflows/ci.yml/badge.svg?branch=master)](https://github.com/Hiosdra/hReader/actions/workflows/ci.yml)
[![License: AGPL-3.0-only](https://img.shields.io/badge/license-AGPL--3.0--only-E0C295)](LICENSE)
![Android 10+](https://img.shields.io/badge/Android-10%2B-A4D388)

<img src="docs/images/list.webp" width="24%" alt="Unread articles grouped by day">
<img src="docs/images/reader.webp" width="24%" alt="An article open in the reader">
<img src="docs/images/listen.webp" width="24%" alt="An article being read aloud">
<img src="docs/images/travel.webp" width="24%" alt="Travel mode with every article ready offline">

</div>

## Why hReader

- **The whole article, not the teaser.** When a feed carries only a summary, hReader shows the full
  text fetched by your server.
- **Really offline.** Text and images are stored as articles arrive. Before a trip, Travel mode
  downloads up to 1,000 articles, with the original web pages if you want them.
- **Listen instead.** Use the system voice or a neural voice that runs on your phone, with the
  screen off.
- **Less noise.** Mute topics you never open, and see how many of your sources carry the same story.
- **Yours.** The app talks directly to your server. AI is optional, can run on the phone, and one
  switch turns all of it off.

Also: search, OPML import and export, subscribing from the browser's share menu, adjustable text
size, Bionic Reading, and an interface in 11 languages.

## Get started

You need Android 10 or newer and a running [Miniflux](https://miniflux.app) or
[FreshRSS](https://freshrss.org) server. hReader is a client, not an RSS service.

**Install.** There is no stable release yet. The first one will appear in
[GitHub Releases](https://github.com/Hiosdra/hReader/releases) and on Google Play.

**Connect.** Choose your server, enter its address, for example `https://rss.example.com`, and your
credentials. Then select **Test connection** and **Start reading**.

| Server | What to enter | Where to find it |
| --- | --- | --- |
| Miniflux | API token | **Settings → API keys** |
| FreshRSS (experimental) | Username and API password | **Profile → API management** |

The server must use HTTPS, with a certificate from a public authority or from your own authority
installed in Android settings.

**Add feeds.** Paste a feed or website address in the subscriptions panel, or import an OPML file.
Feeds already on your server appear after the first sync.

## Learn more

<details>
<summary><b>Reading</b></summary>
<br>

hReader shows which copy of the content is currently being displayed. Depending
on the server and available data, you may see:

- content carried by the RSS feed;
- the full article text downloaded from the server;
- a locally saved page for offline reading;
- the original web page loaded from the internet.

If the full article is unavailable, the app shows the content carried by the
feed and makes that fallback clear in the reader. You can open the original
article in Chrome, share its link, or optionally open it through a selected
third-party paywall-bypass service. Those services are not part of hReader.

</details>

<details>
<summary><b>Offline reading and Travel mode</b></summary>
<br>

Choose **Download for offline reading** in the article list menu, or open **Settings → Travel mode**
to decide what to download:

- unread articles only, or up to 200, 500, or 1,000 articles;
- article content and optionally images;
- original web pages as an additional download.

The app shows progress and estimates network and storage usage. Original pages are saved only when
you turn on **Download full pages**.

A saved page is a static snapshot. Without an internet connection, JavaScript, logins, cookies,
paywalls, forms, live updates, embedded frames, and streaming media may not work. Refreshing and
changing subscriptions require a connection to the server.

</details>

<details>
<summary><b>Read aloud</b></summary>
<br>

Open the menu in an article and select **Read aloud**. Besides the system voice, you can download:

- Supertonic 3 — a multilingual voice, including Polish;
- Coqui M-AILABS — a Polish female voice;
- Kokoro — English and Chinese voices.

You can adjust reading speed, choose a voice for a specific language, and tune advanced parameters.
If a downloaded voice cannot start, hReader automatically tries the system voice.

</details>

<details>
<summary><b>AI features and how to turn them off</b></summary>
<br>

AI is optional. hReader provides:

- short article summaries;
- **verification signals**, an AI analysis of sourcing, tone, and balance;
- automatic pre-generation of summaries for unread articles from selected feeds.

You can choose between:

- **OpenRouter** — add your own API key and select a model from the list fetched from OpenRouter;
- **on-device Gemma 4 E2B** — download the large model to your device so article text is processed locally and can work offline once installation is complete.

hReader asks for confirmation when you manually start a cloud analysis.
Automatic pre-generated summaries require you to enable the option separately
for the selected feed. AI analysis is not fact-checking: the model cannot
browse the internet or verify claims.

Grouping the same story from several sources uses a small model on the phone, downloaded
over an unmetered network. Mute rule suggestions use on-device Gemma.

To use hReader without any of this, turn on **No AI or content matching** in
**Settings → Privacy & diagnostics**. It turns off all AI features, story grouping, and mute rule
suggestions, and hides their settings. Mute rules you have already accepted keep working. A Gemma
model you have already downloaded stays on the device until you remove it in **Settings → Storage**.

</details>

<details>
<summary><b>Synchronization</b></summary>
<br>

Synchronization runs automatically in the background. You can restrict it to Wi-Fi, allow or block
syncing while roaming, set quiet hours, and choose a safe or fast mode. **Data freshness** shows
when feeds were last checked and whether the most recent synchronization completed successfully.

hReader works with one server at a time. Switching to another server removes the previous account's
downloaded articles, feeds, and images from the device, then starts a fresh sync. Nothing is
deleted from the previous server.

</details>

## Privacy

hReader does not create user accounts, operate its own backend, show ads, or
use behavioral trackers. The app connects directly to the RSS server you
configure.

- Server credentials and the OpenRouter key are stored in the app's private storage and excluded from backups and device transfer.
- Articles, reading state, and settings are stored locally so offline reading works.
- Article text is sent to OpenRouter when you use cloud AI features; manual analysis requires confirmation, while automatic summaries require that you enable them for a feed first.
- When you use local Gemma, article text is not sent to a cloud provider.
- Optional diagnostics may send technical crash reports to Sentry and can be disabled in Settings.
- Downloading pages, images, voice models, and AI models may connect to the servers that host those resources.

Read the full [privacy policy](PRIVACY_POLICY.md).

## Good to know

- FreshRSS support is currently experimental.
- AI results are useful for getting oriented in an article, not proof that its claims are true.
- Opening an article through a paywall-bypass service is optional and subject to that service's
  privacy policy.

## Help and contributing

Report problems and suggestions in [GitHub Issues](https://github.com/Hiosdra/hReader/issues) with
your phone model, Android version, and server type. Never include passwords, tokens, or complete
server credentials.

To build the app or send a change, read [CONTRIBUTING.md](CONTRIBUTING.md).

## How AI is used in this project

I am a software developer, and have been since before Covid. I started hReader when the best AI
could offer was an ordinary chat, before the age of agents. I build it with AI, always going one
step further than I currently do in my commercial work.

I designed the architecture myself. I read part of the code, not all of it, and I keep improving my
harness based on the mistakes found along the way.

I am a technical person, not a marketer, so AI also helps me with marketing materials, including
this page. They still say what I think: it starts with a need and then I reach for AI, not the other
way around.

## License

The hReader project code is licensed under [GNU AGPL-3.0-only](LICENSE). See
the [third-party notices](NOTICE.md), the [versioned notices inventory](docs/third-party-notices-inventory-2026-12-29.md),
the [bundled runtime licenses](app/src/main/assets/licenses/README.md), and the
[TTS model notice](app/src/main/assets/tts/NOTICE) for the current
attribution and release-gate status.

For maintainers preparing a Google Play release, see the
[Google Play release guide](docs/google-play-release.md).
