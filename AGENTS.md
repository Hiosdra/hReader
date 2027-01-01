# Repository Guidelines

hReader is an Android RSS reader built with Kotlin, Jetpack Compose and Koin. It syncs with
one self-hosted backend at a time: FreshRSS over the Google Reader API, or Miniflux.

## Commands

```bash
./gradlew lint test assembleDebug
```

Run all three before committing. Builds are slow — do not cancel them.

## Product decisions

- There is no read-later list, saving or bookmarking of articles, and none should be added.
- The theme is dark only.
- There is no home-screen widget and there are no swipe gestures on list rows.

## Architecture

The code in `app/src/main/java/com/hiosdra/hreader/` is split into layers. Dependencies point inwards, and ArchUnit tests
in `app/src/test/java/com/hiosdra/hreader/architecture/` enforce it:

- `core/domain`: models and rules. No Android frameworks, Moshi, Room, Retrofit or OkHttp, and no knowledge of any
  backend's wire format.
- `core/application`: use cases and the ports they need (`port/`). It knows no adapter, screen or worker, and no Room,
  WorkManager, Paging, Retrofit, OkHttp or Moshi.
- `adapter`: implementations of the ports. Each backend (`adapter/backend/freshrss/`, `adapter/backend/miniflux/`) owns its
  DTOs and maps them to domain models; backends never reference each other. Room entities and DAOs stay in
  `adapter/persistence/`, which maps them to domain models.
- `presentation`: Compose screens and ViewModels. ViewModels depend on use cases, not on ports or other ViewModels.
  Nothing here touches an adapter, and Koin is used only in `navigation/`.
- `entrypoint`: workers, services and notifications. They call use cases and never adapters or screens.
- `bootstrap`: the Koin modules in `bootstrap/di/`, the place that connects ports with adapters.

`FeedBackend` is the single interface the rest of the app talks to; `DelegatingFeedBackend`
resolves the active implementation per call from `ServerConfig`.

## Backend behaviour

- Exactly one backend is active at a time. Switching wipes every article, feed, content and image
  downloaded from the previous one, then resyncs.
- A full sync is complete when every feed has at least as many entries as were unread both before and after the
  download, so articles arriving or read elsewhere meanwhile do not discard it.
- Queued read states are sent after the inbox is published, and also when the download fails. A refused upload stays
  queued and marks the run as partial; it never repeats the download.
- `ReadStatusUploadWorker` sends queued read states on their own when the reader leaves the app and when the network
  returns, because a pending download makes WorkManager drop the sync requested at that moment. It shares the engine's
  lock, and the pushed state is also written to staged articles so a resumed download cannot undo it.
- An article first seen already read, or muted by a rule, gets its publication date as `readAt`, so it does not appear
  among the unread articles of the current session.
- Search results are a list of their own (`MainViewModel.searchResults`) with their own scroll position, so closing the
  search returns to where the reader was.
- Pull to refresh fetches only changes when the server reports read changes (`FeedBackend.reportsReadChanges`, true
  for Miniflux). FreshRSS needs the whole unread list.
- The sync chain holds only downloads. AI previews and cache maintenance are separate unique work, enqueued by
  `SyncRequester.enqueueAfterDownload`, because waiting for a charger must not hold up the next sync.
- `article_image_manifest` lists every image of a stored article and is the only record of what is still missing.
  `ArticleImageWorker` downloads the missing ones: as its own work after a sync, on Wi-Fi only unless the reader turns
  that off, and as a stage of an offline preparation, on any network allowed for syncing. The text download fetches
  only the lead image.
- An image that cannot be stored, or failed in three runs in which others succeeded, is reported as unavailable and is
  tried again only by an offline preparation. Clearing downloaded images marks them the same way.
- When the image limit is full, images of read articles go first, then the oldest unread. An image is evicted only for
  one that is needed more, so a full limit does not download the same images over and over.
- Reconnecting never replaces running sync work, so an offline download continues where it stopped.
- The reader pages through the list it was opened from: the feed or the search results.
  `ArticleListCoordinator` loads more articles at either end and keeps at most 300.
- `EntriesPage.cursor` is opaque: a Google Reader continuation token for FreshRSS, an offset for
  Miniflux.
- Full article text always comes from the server — `fetch-content` on Miniflux, the per-feed
  original-article selector on FreshRSS — falling back to the content synced with the feed.
- For Miniflux feeds the reader chooses where article text comes from (`FeedContentMode`). Full pages turns
  on the server's `crawler` for the feed; Automatic and RSS only turn it off. Automatic follows
  `assessFeedContent`, which compares synced feed content with pages already fetched for the same articles.
  Articles synced while the crawler was on hold page text as `content`, so they are never used as evidence.
- A comic or photo post keeps its feed content when the fetched page is mostly navigation, and the
  picture's `title` is shown as a caption (`PicturePost.kt`).
- `prepareReaderDocument` removes page controls and marks small images that belong in a line of text. A stored
  picture with a transparent background and dark ink is flattened onto a light plate (`ImagePlate.kt`).
- `ReaderWebView` measures the page on events: the visual state callback settles it and later draws report growth, with
  a delayed check as a fallback. `RestoredArticleScroll` keeps the restored progress while the page grows, until the
  reader scrolls.
- Wide tables and code scroll inside the page. `ReaderWebView` keeps horizontal drags over them away from the pager.
- Feed icons come only from the configured server, through `FeedBackend.fetchFeedIcon`. `FeedIconWorker` stores
  them in `files/feed_icons` after a sync; they are cleared with the cache and excluded from backup. A feed
  without an icon shows its first letter.
- Reading time is counted from the text the reader shows, and hidden while only a short feed text is available.
- The AI model list is fetched from OpenRouter rather than hardcoded, and the selected model is
  validated against it on startup. Without a saved API key nothing contacts OpenRouter until the cloud AI settings
  are opened.

## Emulator smoke testing

- `tools/mock_miniflux_server.py` is a standard-library-only Miniflux fixture for manual Android
  emulator reviews. It serves three feeds, twelve fictional articles, generated images, and the
  Miniflux endpoints used by hReader; state changes live in memory and reset when the process stops.
- Run `python3 tools/mock_miniflux_server.py`, then `adb reverse tcp:8765 tcp:8765`. Configure
  Miniflux in hReader with `http://127.0.0.1:8765` and the fixture token `hreader-demo-token`.
  `RemoteResourcePolicyAdapter` trusts a local host only while it is configured or being tested.
- Keep the fixture bound to loopback by default. The address in `--emulator-host` must match the
  configured server host so article HTML and image URLs pass the same resource policy.
- Use only fictional fixture content and the demo token. Do not add real credentials or bind the
  mock to a public interface for routine emulator testing.

## Tests on an emulator

- `MainPathTest` in `:baselineprofile` walks through setup, sync, reading, search, offline reading and the return of
  the network against the mock server, on the shrunk `benchmarkRelease` build. CI runs it on every pull request;
  `tools/start_test_emulator.sh` prepares the emulator there. It turns off Android's internet check, because WorkManager
  holds every sync back on a network without confirmed internet and runners cannot always reach the checked addresses.
- `nonMinifiedRelease` and `benchmarkRelease` allow cleartext to `127.0.0.1` only, for that server. They are never shipped.
- Only this test runs shrunk code. A class stored through the reflective Moshi adapter needs a rule in
  `proguard-rules.pro`; without one the release build closes at start while debug builds and unit tests pass.

- Both path tests read an article offline and look for its picture on a screenshot, because the picture has to come from
  the storage: the server announces no enclosure for that article and forbids caching.
- `FreshRssPathTest` walks the same path over the Google Reader API, which `tools/mock_freshrss_api.py` adds to the mock
  server. Both APIs share one state, so `/mock/state` reports what either of them received. It checks article
  text through `ReadingService`, as a screen reader would. While a service is enabled, Compose marks embedded views as
  invisible, so UiAutomator cannot find text inside the article.

## Configuration

Server address, credentials and the optional OpenRouter key live in the stores of `adapter/preferences/`, edited
in Settings and offered during first-launch setup. Never put secrets in `BuildConfig` or the
build script.

Secrets are kept in their own `hreader_secrets` preferences file, which `backup_rules.xml` and
`data_extraction_rules.xml` exclude from cloud backup and device transfer; everything else in
`hreader_prefs` is restored. A new secret needs a `SecretId` and an entry in `secretDefinitions`,
which keeps it encrypted in that file.

Every build trusts certificate authorities installed by the user, except for OpenRouter and Sentry. The four variants of
`network_security_config.xml` must agree on this. `PrivateCertificateTest` connects to the mock server over HTTPS with
a certificate from an authority that `tools/start_test_emulator.sh` creates and installs.

Release builds permit no cleartext traffic. The debug variant overrides
`res/xml/network_security_config.xml` to allow it, which is where a plain-HTTP server on the local
network belongs.

Android 17 blocks servers on the local network until `ACCESS_LOCAL_NETWORK` is granted. `LocalNetworkAccess` tells
whether the permission is missing for an address. Setup and server settings ask for it, and the article list shows a
banner when it was refused or revoked. A refusal never stops a connection attempt, because an address that looks local
can still be reachable over a VPN.

## Smart features switch

- One switch in Settings → Privacy & diagnostics, stored by `SmartFeaturesPreferences` and on by default, turns off every
  AI feature and all algorithmic content matching: AI answers and their preloading, story grouping, mute rule
  suggestions, and the settings of all of these. Accepted mute rules keep working and stay removable, because they are
  plain keywords. A new feature of this kind must respect it.
- `SmartFeaturesUseCase` changes it: it cancels the background work and clears embeddings and story links, so the source
  count and marking a whole story read stop too. Downloaded models and AI settings are kept.
- Boilerplate removal, the automatic feed content mode, neural voices and reading history are not part of it.

## Reading history

- What the reader sees, opens, how long and how far they read, and what they do with an article is
  recorded locally for future ranking and filtering features. It is recorded only through
  `ReadingHistoryUseCase`, which drops writes while the user has turned it off in Settings.
- It lives in its own Room database, `hreader-history` (`ReadingHistoryDatabase`), not in the cache:
  switching backends and destructive cache migrations must not wipe it. Its schema changes need a
  `Migration`; it has no destructive fallback.
- Records are keyed by article URL and feed URL, never by backend IDs, and copy the title and feed
  title so they stay meaningful after the article leaves the cache.
- An exported file can be imported again. Importing is idempotent, skips records past the retention period and is refused
  while recording is off. A change to the export format needs a new `READING_HISTORY_FORMAT_VERSION`.
- It is excluded from cloud backup and device transfer, and `CacheMaintenanceWorker` prunes
  records older than 365 days.

## Feed curation

- Per-feed boilerplate (text blocks repeated across most of a feed's latest articles) is learned in
  memory by `FeedBoilerplateRepository`, refreshed on sync, and stripped only from the start and end
  of reader content. Previews drop it anywhere, together with a byline before it and image credits.
- `FeedCurationWorker` checks every few hours while charging whether weekly mute rule suggestions
  are due. On-device Gemma suggests rules from skipped titles. A rule matching an article the
  reader opened is dropped.
- Accepted mute rules match titles with plain keywords, never with the model, and mark matching new
  articles read during sync. Rules and proposals live in `hreader_prefs` as JSON.

## Listening

- `SpeechAudioFocus` takes full audio focus, so other apps stop playing. A call or another short sound pauses reading
  and it resumes by itself; disconnecting headphones or pausing by hand waits for the reader.
- Sherpa and the QNN provider share one ONNX Runtime, and the Sherpa library loads only with the exact version it was built
  against. `tools/build_sherpa_onnx.sh` builds it for the version in `libs.versions.toml`; raise both together.
- Sherpa 2 skips English words missing from its lexicon, so `KokoroPhonemizer` gives Kokoro ready phonemes on every backend:
  `EnglishSpokenForm` writes numbers and symbols as words, `EnglishPronunciation` covers inflected forms and acronyms, and
  `GraphemeToPhonemeModel` guesses the rest. Its 3 MB file is a supplemental file of the voice: it is added to voices
  installed earlier, and unknown words are spelled until it arrives.
- Kokoro reads Spanish from rules, Japanese from a list of readings, and French, Italian, Portuguese and Hindi from
  `MultilingualPronunciationModel` (CharsiuG2P). The model gives no stress, so `LanguageSounds` adds it and turns the sounds
  into the symbols Kokoro was trained on. Numbers are written by ICU. Files over 5 MB join an installed voice only on an
  unmetered network, and until then `canRead` leaves that language to the system voice.
- Speech is divided between sentences; a sentence is cut only when a voice cannot take it whole, and then at a clause first.
  Accelerated Kokoro decodes 143 frames (3.6 s) at once, so `SpeechWindows` joins overlapping windows of sound at quiet places.
  The rest of the model runs on the whole sentence. Windows of a sentence share normalization statistics, because their own
  ones change the tone of the voice at every join. The NPU collects them in a first pass over all windows; the GPU has no
  time for it and takes them from the first window.
- `TtsModelCatalog.kokoroVoiceFor` replaces a chosen voice of another language with the first one of the article's language.
- `ArticleTtsPlaybackService` holds a partial wake lock only while an article is being read, because on-device voices
  need the processor with the screen off.

## AI answers

- A streamed answer counts only with a finish reason or `[DONE]`. One cut at the length limit is asked for once more with
  twice the room; if it is still cut, it is reported and never stored as finished.

## Accessibility

- WebView sometimes gives an accessibility service an empty article for good, mostly the second one opened in the same
  process. `scheduleAccessibilityRebuilds` adds a role to `body` 1.5 s after the page settles and removes it at 4 s,
  because each change makes WebView rebuild the tree. A change within 0.5 s comes too early, and hiding the page from
  accessibility while it loads does not help.
- Article text follows the system font size multiplied by the reader's own setting (`articleTextZoom`).
- Every control needs a spoken name and a role. Screen tests check it with `assertControlsAreAccessible`.

## Story grouping

- EmbeddingGemma 300M (LiteRT, Gemma Terms of Use) is not in the APK. `EmbeddingModelManager` downloads the
  pinned files from the public `embedding-model-v1` release of this repository, checks their SHA-256 sums and
  keeps them in `noBackupFilesDir/embedding_model`. `StoryGroupingWorker` asks for the download when the model is
  missing, on an unmetered network and arm64 only. Until then story grouping stays off.
- That release must keep the Gemma notice, a copy of the terms and the use restrictions next to the files.
  The manual `Publish embedding model` workflow creates it; it is the only user of the `HF_TOKEN` repository secret.
- `StoryGroupingWorker` runs a few minutes after each sync. It embeds recent titles and previews,
  links articles from different feeds whose vectors are close and that were published within 48
  hours, and stores vectors and links in `article_embeddings` and `article_story_links`.
- The list shows how many other sources carry the same story, counted in SQL. Marking one article
  of a story read marks the other unread articles of that story read.
- The count opens `RelatedSourcesSheet`, in the list and in the reader. An article chosen there opens in a reader that
  pages only through that story (`ArticleRouteArguments.storyOnly`), so going back returns to where the sheet was opened.
- `localagents-rag` needs `protobuf-javalite` at runtime, which only its excluded `tasks-genai` brings.
  Without it every embedding fails silently.

## APK size

- APKs are split by ABI: `arm64-v8a` for phones, which CI publishes, and `x86_64` for emulators. 32-bit phones are
  served only by the App Bundle. The bundle must be built in its own Gradle call, because the split is off for it.
- Models are downloaded on demand and never bundled.
- CI artifacts count against a storage limit shared by the whole account. They are kept for one day and uploaded only
  where someone downloads them: the debug APK on pull requests and manual runs, the release APK on `master`, and
  the App Bundle on manual runs.

## Style

- No Javadoc, no inline comments, no feature docs. Use meaningful names instead.
- Prefer `val`, small functions with early returns, `private`/`internal` visibility by default.
- `java.time` for dates, coroutines for async work.
- Compose: small stateless composables, state hoisted to ViewModels.
- Commits: small, scoped, imperative mood.

## Making changes

- A change bigger than a typo in a string needs its own issue, and every change needs tests that cover it.
  `CONTRIBUTING.md` lists what an issue and a pull request must contain.
- A change to a screen follows `DESIGN_SYSTEM.md`. Update it when the change sets a new rule.
- A change to a runtime dependency, native library, model or licence text needs a reviewed `NOTICE.md` and notices
  inventory. Then run `./gradlew :app:writeReleaseRuntimeDependencyReport` and
  `python3 tools/verify_release_notices.py --update`, because CI compares their hashes with
  `docs/release-runtime-dependencies.lock`. Editing either file alone needs the same.
- A new backend capability means extending `FeedBackend` and implementing it in both backends.
- Room schema changes need a version bump in `AppDatabase` and a `Migration` in
  `adapter/persistence/room/Migrations.kt`, registered on the builder in `bootstrap/di/appModule.kt`. Destructive
  fallback stays enabled as a last resort, so a missing migration costs the user their cache.
- Update `appModule.kt` or `networkModule.kt` in `bootstrap/di/` when adding types.
- Do not add dependencies without discussion.
- The article list is Paging 3 over a Room `PagingSource`. Nothing may load the whole list into
  memory again: totals are counted in SQL, and filtering and search belong in the query.
- `app/src/release/generated/baselineProfiles/` is generated by
  `./gradlew :app:generateReleaseBaselineProfile` against a connected device and the mock server, and is committed.
  A manual CI run with `baseline_profile` produces it in the `emulator-results` artifact.
