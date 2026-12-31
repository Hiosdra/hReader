# hReader Privacy Policy

Last updated: 31 December 2026

## Publisher and contact

hReader is published by Oskar Drozda.

Privacy contact: [oskardrozdadev@gmail.com](mailto:oskardrozdadev@gmail.com) or the [hReader GitHub repository](https://github.com/Hiosdra/hReader).

## Scope of this policy

hReader is a client application for a self-hosted RSS reader. The application does not provide
its own user accounts, does not operate a publisher-owned backend, and does not sell data. We do
not use advertising, behavioral analytics, or additional trackers.

This policy describes the data hReader accesses, stores locally, or transfers to provide features
selected by the user. Data processed by Google Play during installation, updates, or app operation
is processed by Google under the [Google Privacy Policy](https://policies.google.com/privacy).
Google may make the information and statistics visible in Google Play Console available to the
publisher. hReader does not collect this information directly from the device.

## Data stored on the device

hReader may store locally:

- the address and type of the selected FreshRSS or Miniflux server;
- the FreshRSS username and API password, or the Miniflux API token;
- the optional OpenRouter API key;
- app settings, including the crash-reporting setting;
- synchronized feeds, titles, authors, dates, links, article content, images, and read state;
- article summaries and credibility-analysis results;
- reading history, described below;
- mute rules and suggested mute rules, with the feed address, feed title, keywords, and example
  article titles;
- numeric representations of recent articles, used to group articles about the same story.

This data is stored in the app's private storage area. Local data can be removed from the app's
settings, by clearing the app's data, or by uninstalling hReader.

### Reading history

Reading history is on by default and can be turned off in Settings. It records which articles were
shown in a list or opened, when and for how long they were read, how far the user read, and actions
such as marking an article as read, sharing it, opening it in a browser or through an external
service, listening to it, or requesting an AI feature. Records include the article address and
title and the feed address and title when available.

When suggesting mute rules, hReader checks on the device which recent articles the user opened
in the past seven days. It does not send reading history to the publisher, the RSS server,
OpenRouter, or Sentry.

hReader automatically deletes records older than 365 days. The user can export the history to a
file, import such a file, or delete the history in Settings. An imported file is read on the device
and is not sent anywhere. Turning recording off or switching servers keeps existing records.

### Backups and device transfer

If Android backup or device transfer is enabled, Android may copy app settings to the user's Google
account or new device. These settings include the server address and mute rules. The FreshRSS
username, passwords, tokens, the OpenRouter key, downloaded articles and images, reading history,
and downloaded models are excluded.

## Optional settings backups

When you enable daily backups, hReader writes password-encrypted settings to a folder you choose
or to the hReader Backups folder on your Google Drive. The archive includes reading, sync, AI
and voice preferences and feed curation data, which may contain feed URLs, titles and keywords.
It excludes server credentials, API keys, reading history and downloaded articles. The selected
destination and backup password are encrypted locally using Android Keystore and excluded from
Android backup and device transfer.

For Google Drive, hReader uses the drive.file permission to create, list, verify, restore and
rotate backup files directly on your account. The publisher receives no files or tokens.
Each installation keeps seven recent backups in the selected destination. Turning backups off
removes the local backup configuration. Existing files remain until you delete them in your
folder or Drive. You can revoke access in your Google Account.

## Connections to RSS servers

The user chooses the FreshRSS or Miniflux instance to which hReader connects. The application
sends that instance the data required by the selected protocol, including credentials or a token,
sync requests, subscription data, article metadata and content, and read state changes.

On Android 17 and later, hReader asks for access to nearby devices when the configured server is on
the local network. The permission is used only to reach that server and the content it links to.
hReader does not scan the network or look for other devices.

Documentation for the protocols used:

- [FreshRSS Google Reader API](https://freshrss.github.io/FreshRSS/en/developers/06_GoogleReader_API.html);
- [Miniflux API](https://miniflux.app/docs/api.html).

The operator of the configured FreshRSS or Miniflux instance may process and log this data, the
IP address, request time, and other information determined by the server configuration. Oskar
Drozda does not control that instance's retention or logs. Contact the server operator about data
stored by that server.

## OpenRouter

Article summaries and credibility analysis are optional. They use OpenRouter only after the user
saves their own OpenRouter API key and while an OpenRouter model is selected. hReader sends article
text in two cases:

- when the user starts a summary or credibility analysis for an article;
- automatically in the background, in each feed where the user has turned on preloading of AI
  overviews or summaries. This covers unread articles and, for overviews, read articles downloaded
  for offline reading. It continues after each sync until the user turns the option off for that feed.

In these cases hReader sends directly to OpenRouter:

- the article title and text for a summary;
- the article text and limited metadata, such as the title, author, feed name, publisher domain,
  and publication date, for credibility analysis;
- the selected model identifier and technical request data.

OpenRouter may forward a request to the selected model provider under its terms and privacy policy.
See the [OpenRouter Privacy Policy](https://openrouter.ai/privacy). The OpenRouter API key is sent
only to OpenRouter to authorize requests. hReader does not send article content to OpenRouter in any
other case.

The list of available OpenRouter models is fetched when the user opens the cloud AI settings or
refreshes the list there. Once an OpenRouter API key is saved, it may also be fetched when the
settings are opened and at app start, to check that the selected model still exists. It is not
fetched during first-time setup or while smart features are turned off. This request does not contain
article content, but OpenRouter servers may see standard connection data such as the IP address and
request time. If the user selects the local Gemma model,
the article title and content are processed on the device and are not sent to OpenRouter or an
external model provider. The Gemma model itself is downloaded from Hugging Face; that transfer is
the model file, not article content.

## Sentry crash reports and diagnostics

Crash and diagnostic reporting is disabled until the user makes an explicit choice during
onboarding. The user can enable or decline reporting and can change this choice at any time in
Settings. If no choice has been made, hReader does not send reports.

When enabled, reporting may include technical information needed for diagnosis, such as:

- the exception or error message and a Java/Kotlin stack trace;
- native (NDK) crash data, such as the signal, native stack trace, thread or module information,
  and other native crash metadata available from Android and the Sentry SDK;
- the app version and build, Android version, device model and architecture, and app component;
- connection metadata that Sentry may receive when the report is sent, such as the IP address and
  request time.

hReader does not intentionally attach article content, feed content, server credentials, API keys,
screenshots, view hierarchy, or a user profile to Sentry. Error text supplied by Android or a
third-party library can contain data that hReader cannot predict, so reports should be treated as
potentially containing information from the failing operation.

The Android NDK integration is enabled so native crashes from the app's native dependencies can
be diagnosed. Release builds upload native symbol files to Sentry only when the Sentry upload
credentials are configured; these files are used to symbolicate native stack traces, and this
build does not upload native source files. Sentry processes data under its
[Privacy Policy](https://sentry.io/privacy/).

## Other network connections

hReader may directly fetch feeds, article pages, images, and resources needed to display content
from addresses in the configuration or supplied by articles.

It may also download models:

- voice models from GitHub or Hugging Face, when the user chooses to download a voice;
- the Gemma model from Hugging Face, when the user chooses to download it;
- the EmbeddingGemma model from GitHub, automatically on supported devices over an unmetered
  network. The model is about 184 MB and groups articles about the same story on the device.

These downloads do not contain article content or reading history. The source servers may see standard
network-request data, such as the IP address and connection time, under their own policies.
hReader does not create its own user profile from this data.

## Services for opening articles through external sites

The optional paywall-bypass feature opens an article through a service selected by the user. When
used, hReader opens the selected service's address and passes it the original article address. The
available services are:

- Smry.ai (`smry.ai`);
- RemovePaywall.com (`www.removepaywall.com`);
- RemovePaywalls.com (`removepaywalls.com`);
- PaywallBuster (`paywallbuster.com`);
- Archive.ph (`archive.ph`);
- Wayback Machine (`web.archive.org`);
- Archive Buttons (`www.archivebuttons.com`);
- Bypass Paywall Reader (`www.bypasspaywallreader.com`).

These are independent external services, not a hReader publisher-owned backend. Their operators
may receive the article address, IP address, request time, and other standard browser data, and
apply their own privacy and retention policies.

Apart from the configured RSS server, optional OpenRouter and Sentry services, content and model
sources, and the third-party paywall services described above, hReader does not communicate with
any publisher-owned backend and does not collect additional data.

## Sharing data

We do not sell data or share it for advertising purposes. Data is transferred only:

1. to the FreshRSS or Miniflux server selected by the user;
2. to OpenRouter when the user starts an AI feature or has turned on AI preloading for a feed;
3. to Sentry when diagnostic reporting is enabled;
4. to source servers when needed to fetch requested content or a model;
5. to the selected external article service when the user chooses to open an article through it.

## Retention and deletion

Local data remains on the device until the user removes it from the settings, clears the app's
data, or uninstalls hReader. Data stored by an RSS server, OpenRouter, Sentry, an external service,
or a source server is subject to that operator's policies. Disabling Sentry stops future sending,
but does not automatically delete events already delivered to Sentry.

For questions about local data or this policy, use [oskardrozdadev@gmail.com](mailto:oskardrozdadev@gmail.com) or the [hReader GitHub repository](https://github.com/Hiosdra/hReader).
Deleting data from an external server requires contacting that server's operator.

## Security

hReader uses private app storage and excludes secrets from backups and device transfer. Production
builds do not allow unencrypted HTTP. They accept certificates from authorities trusted by
Android and from authorities the user has installed on the device; connections to OpenRouter and
Sentry accept only the former. The HTTP exception is available only in the debug variant for
local test servers. The user is responsible for securing and configuring their RSS instance and
protecting their OpenRouter key.

## Changes to this policy

This policy may be updated when the app's behavior or legal requirements change. The current
version is published with the hReader source code.
