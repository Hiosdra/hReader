<img src="docs/images/hero.webp" width="100%" alt="hReader. The whole article. Even in a tunnel. An Android reader for your own FreshRSS or Miniflux server.">

<p align="center">
<a href="https://github.com/Hiosdra/hReader/actions/workflows/ci.yml"><img src="https://github.com/Hiosdra/hReader/actions/workflows/ci.yml/badge.svg?branch=master" alt="CI"></a>
<a href="LICENSE"><img src="https://img.shields.io/badge/license-AGPL--3.0--only-E0C295" alt="License: AGPL-3.0-only"></a>
<img src="https://img.shields.io/badge/Android-10%2B-A4D388" alt="Android 10 or newer">
</p>

<p align="center">
<b>No ads. No tracking. No hReader account.</b><br>
<a href="#get-hreader">Get hReader</a> · <a href="#is-it-for-you">Is it for you?</a> · <a href="#how-it-works">How it works</a> · <a href="#privacy">Privacy</a>
</p>

## Take your feeds with you

You already run your own RSS server. hReader is the part you take with you: it downloads your
articles in full, keeps them on your phone, and tells the server what you have read once you are
back online.

<p align="center">
<img src="docs/images/card-article.webp" width="49%" alt="Teasers become full articles. An article with its picture open in the reader.">
<img src="docs/images/card-offline.webp" width="49%" alt="No signal? Keep reading. The article list without a connection.">
<img src="docs/images/card-listen.webp" width="49%" alt="Eyes busy? Listen. An article being read aloud.">
<img src="docs/images/card-stories.webp" width="49%" alt="Same story, once. An article marked as covered by two more sources.">
</p>

- **Full articles.** When a feed carries only a teaser, hReader shows the full text fetched by your
  server.
- **Offline by default.** Text and pictures are downloaded as articles arrive. Going away? Travel
  mode prepares up to 1,000 articles, with the original web pages if you want them.
- **Read aloud.** Pick the system voice or download a neural one. Reading continues with the screen
  off, and you control it from the lock screen.
- **Fewer repeats.** The list shows how many of your sources carry the same story.
  Tap the number to open the others. Mark one as read
  and the others are marked too.
- **Less noise.** Mute rules mark topics you do not care about as read. hReader can suggest them from
  the titles you keep skipping.
- **AI only if you want it.** Summaries can run entirely on your phone, and one switch turns off
  every AI feature.

It also has search, OPML import and export, adding feeds from the browser's share menu, adjustable
text size, Bionic Reading, support for your own certificate authority, and 11 languages.

## Is it for you?

| hReader fits if you | Look elsewhere if you |
| --- | --- |
| run Miniflux or FreshRSS, or plan to | want an app that works with someone's cloud |
| like your data to stay yours | like your data stolen by advertisers |
| read on trains, planes, or bad Wi-Fi | need several servers connected at once |
| like a dark, quiet screen | need a light theme |
| want to finish your list | want to save articles for later |

## Get hReader

**The first public release is on its way** to
[GitHub Releases](https://github.com/Hiosdra/hReader/releases) and Google Play. To hear about it,
choose **Watch → Custom → Releases** at the top of this page.

Then you need three things: a phone with Android 10 or newer, your server's HTTPS address, and its
API credentials.

1. Choose your server and enter its address, for example `https://rss.example.com`.
2. Enter the credentials:

   | Server | What to enter | Where to find it |
   | --- | --- | --- |
   | Miniflux | API token | **Settings → API keys** |
   | FreshRSS (experimental) | Username and API password | **Profile → API management** |

3. Select **Test connection**, then **Start reading**. Your feeds appear after the first sync.

The certificate can come from a public authority or from your own, installed in Android settings.

## How it works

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
- Kokoro — English, Chinese, French, Hindi, Italian, Japanese, Portuguese and Spanish voices.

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

The app talks directly to your server. There is no hReader backend, no ads, and no behavioral
tracking.

- **On your phone:** articles, reading state, and settings. Server credentials and the OpenRouter
  key are excluded from backups and device transfer.
- **Cloud AI:** article text goes to OpenRouter only when you use it. You confirm each manual
  analysis, and automatic summaries are off until you enable them for a feed.
- **On-device AI:** article text does not leave the phone.
- **Crash reports:** sent to Sentry only if you agree.
- **Downloads:** pages, pictures, and voice and AI models come from the servers that host them.
  Paywall-bypass services are optional and have their own privacy policies.

Read the full [privacy policy](PRIVACY_POLICY.md).

## Help and contributing

Something broken or missing? [Open an issue](https://github.com/Hiosdra/hReader/issues) with your
phone model, Android version, and server type. Never include passwords, tokens, or complete server
credentials.

Want to change something? Open an issue first, unless you only fix a typo. [CONTRIBUTING.md](CONTRIBUTING.md)
says what an issue and a pull request need.

## How AI is used in this project

I started hReader when the best AI could offer was an ordinary chat, before the age of agents. I have
been a software developer since before Covid, and I use AI to build this app one step further than I
currently do in my commercial work.

I created the architecture of this app myself. I read part of the code, and I improve my harness
based on mistakes found earlier.

I am a highly technical person, not a marketer, so I use AI to help me with marketing materials, but
they express what I think: it starts with a need and leads to using AI, not the other way around.

## License

The hReader project code is licensed under [GNU AGPL-3.0-only](LICENSE). See
the [third-party notices](NOTICE.md), the [versioned notices inventory](docs/third-party-notices-inventory-2026-12-29.md),
the [bundled runtime licenses](app/src/main/assets/licenses/README.md), and the
[TTS model notice](app/src/main/assets/tts/NOTICE) for the current
attribution.
