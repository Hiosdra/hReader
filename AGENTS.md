# Repository Guidelines

hReader is an Android RSS reader built with Kotlin, Jetpack Compose and Koin. It syncs with
one self-hosted backend at a time: FreshRSS over the Google Reader API, or Miniflux.

## Commands

```bash
./gradlew lint test assembleDebug
```

Run all three before committing. Builds are slow — do not cancel them.

## Architecture

These invariants are enforced by ArchUnit tests in `app/src/test/.../architecture/`:

- Domain models (`data/model/`) depend on nothing but `java.time`. No Moshi, Room, Retrofit or
  OkHttp, and no knowledge of any backend's wire format.
- Each backend (`data/remote/freshrss/`, `data/remote/miniflux/`) owns its DTOs and maps them to
  domain models. Backends never reference each other.
- The UI never touches `data/remote`, Room entities or DAOs. It talks to ViewModels and domain
  models only.
- Repositories map between Room entities (internal) and domain models (public).

`FeedBackend` is the single interface the rest of the app talks to; `DelegatingFeedBackend`
resolves the active implementation per call from `ServerConfig`.

## Backend behaviour

- Exactly one backend is active at a time. Switching wipes every article, feed, content and image
  downloaded from the previous one, then resyncs.
- `EntriesPage.cursor` is opaque: a Google Reader continuation token for FreshRSS, an offset for
  Miniflux.
- Full article text always comes from the server — `fetch-content` on Miniflux, the per-feed
  original-article selector on FreshRSS — falling back to the content synced with the feed.
- The AI model list is fetched from OpenRouter rather than hardcoded, and the selected model is
  validated against it on startup.

## Emulator smoke testing

- `tools/mock_miniflux_server.py` is a standard-library-only Miniflux fixture for manual Android
  emulator reviews. It serves three feeds, twelve fictional articles, generated images, and the
  Miniflux endpoints used by hReader; state changes live in memory and reset when the process stops.
- Run `python3 tools/mock_miniflux_server.py`, then `adb reverse tcp:8765 tcp:8765`. Configure
  Miniflux in hReader with `http://127.0.0.1:8765` and the fixture token `hreader-demo-token`.
  Save the server settings before testing the connection so `RemoteResourcePolicyAdapter` trusts
  the configured local host.
- Keep the fixture bound to loopback by default. The address in `--emulator-host` must match the
  configured server host so article HTML and image URLs pass the same resource policy.
- Use only fictional fixture content and the demo token. Do not add real credentials or bind the
  mock to a public interface for routine emulator testing.

## Configuration

Server address, credentials and the optional OpenRouter key live in `PreferencesManager`, edited
in Settings and offered during first-launch setup. Never put secrets in `BuildConfig` or the
build script.

Secrets are kept in their own `hreader_secrets` preferences file, which `backup_rules.xml` and
`data_extraction_rules.xml` exclude from cloud backup and device transfer; everything else in
`hreader_prefs` is restored. A new secret goes in that file and in `SECRET_KEYS`.

Release builds permit no cleartext traffic. The debug variant overrides
`res/xml/network_security_config.xml` to allow it, which is where a plain-HTTP server on the local
network belongs.

## Reading history

- What the reader sees, opens, how long and how far they read, and what they do with an article is
  recorded locally for future ranking and filtering features. It is recorded only through
  `ReadingHistoryUseCase`, which drops writes while the user has turned it off in Settings.
- It lives in its own Room database, `hreader-history` (`ReadingHistoryDatabase`), not in the cache:
  switching backends and destructive cache migrations must not wipe it. Its schema changes need a
  `Migration`; it has no destructive fallback.
- Records are keyed by article URL and feed URL, never by backend IDs, and copy the title and feed
  title so they stay meaningful after the article leaves the cache.
- It is excluded from cloud backup and device transfer, and `CacheMaintenanceWorker` prunes
  records older than 365 days.

## Feed curation

- Per-feed boilerplate (text blocks repeated across most of a feed's latest articles) is learned in
  memory by `FeedBoilerplateRepository`, refreshed on sync, and stripped only from the start and end
  of previews and reader content.
- `FeedCurationWorker` runs every few hours while charging. It triages recent unread articles and,
  weekly, suggests mute rules from skipped titles with the on-device Gemma model. Suggestions are
  checked in code before they are shown: a rule that matches an article the reader opened is dropped.
- Triage is per source and labels each article as interest, valuable or noise. Noise comes first from
  hard signals (a mute rule, a story already read elsewhere, shown at least four times over twelve
  hours in the list and never opened), then from Gemma, whose prompt lists the titles the reader kept
  from that feed's noise. Hard decisions and each Gemma batch are saved as they are made.
- Interest compares EmbeddingGemma vectors with the reader's deep reads in code, never with the model.
  It needs twenty deep reads; deep reads still in the cache are embedded on demand to reach them. The
  threshold is calibrated per reader from how close their deep reads are to each other, floored at 0.5,
  and valuable articles are rescored as the profile grows.
- Labels live in the `article_triage` cache table and are wiped with the cache. The reader's deep-read
  vectors live in `interest_signals` in the history database so the profile survives cache eviction
  and backend switches.
- Noise is only proposed: the triage screen, opened from a chip on the feed's article list, its drawer menu or its details, marks it
  read on one tap with undo and never expands to story siblings. Classified articles are rechecked for
  hard noise on every run. Keeping an article is stored on its triage row: it moves to valuable for good
  and protects it from mute rule suggestions. Nothing is marked read automatically except by accepted
  mute rules.
- Triage outcomes (noise marked read or undone, articles kept, articles opened per section) are
  recorded as reading history interactions and shown on the triage screen for the last 30 days.
- Accepted mute rules match titles with plain keywords, never with the model, and mark matching new
  articles read during sync. Rules and proposals live in `hreader_prefs` as JSON.

## Story grouping

- EmbeddingGemma 300M (LiteRT, Gemma Terms of Use) is bundled in the APK. The gated files are
  downloaded at build time by `downloadEmbeddingModel` with `HF_TOKEN`, for an account that accepted
  the Gemma terms, and verified against pinned SHA-256 sums; without a token the app builds without
  the model and story grouping stays off. CI reads the `HF_TOKEN` repository secret.
- `StoryGroupingWorker` runs a few minutes after each sync. It embeds recent titles and previews,
  links articles from different feeds whose vectors are close and that were published within 48
  hours, and stores vectors and links in `article_embeddings` and `article_story_links`.
- The list shows how many other sources carry the same story, counted in SQL. Marking one article
  of a story read marks the other unread articles of that story read.

## Style

- No Javadoc, no inline comments, no feature docs. Use meaningful names instead.
- Prefer `val`, small functions with early returns, `private`/`internal` visibility by default.
- `java.time` for dates, coroutines for async work.
- Compose: small stateless composables, state hoisted to ViewModels.
- Commits: small, scoped, imperative mood.

## Making changes

- A new backend capability means extending `FeedBackend` and implementing it in both backends.
- Room schema changes need a version bump in `AppDatabase` and a `Migration` in
  `data/local/Migrations.kt`, registered on the builder in `di/appModule.kt`. Destructive
  fallback stays enabled as a last resort, so a missing migration costs the user their cache.
- Update `di/appModule.kt` or `di/networkModule.kt` when adding types.
- Do not add dependencies without discussion.
- The article list is Paging 3 over a Room `PagingSource`. Nothing may load the whole list into
  memory again: totals are counted in SQL, and filtering and search belong in the query.
- `app/src/release/generated/baselineProfiles/` is generated by
  `./gradlew :app:generateReleaseBaselineProfile` against a connected device, and is committed.
