# Local testing

## Miniflux mock on an Android emulator

Use `tools/mock_miniflux_server.py` when visual or manual testing needs populated article lists
without a self-hosted server. The standard-library-only fixture serves three feeds, twelve
fictional articles, generated PNG artwork, and full article HTML through Miniflux's
`fetch-content` endpoint. Its read states are held in memory and reset when the server restarts.

From the repository root:

```bash
python3 tools/mock_miniflux_server.py
adb reverse tcp:8765 tcp:8765
```

In hReader, select Miniflux and enter `http://127.0.0.1:8765` with the demo token
`hreader-demo-token`. Run **Test connection**, save and synchronize.

The same process also answers the Google Reader API. Select FreshRSS, enter the same address, the
user `demo` and the demo token as the API password.

The app only trusts the local host for remote article resources while it is the configured server or
its connection is being tested. Keep the mock on its default loopback bind and use fictional data only.

## Robolectric

Robolectric tests run as JVM unit tests. They do not start an emulator and they
cover app-side Android behavior, such as touch-event routing. They do not verify
Chromium rendering performance or WebView scrolling smoothness; use a physical
device for that.

Use JDK 21, matching CI, and point `JAVA_HOME` and `ANDROID_HOME` at your
installation. JDK 26 can make Robolectric fail before tests run with `Unsupported class file major version 70`.

Run the complete local validation with:

```bash
./gradlew lint test assembleDebug --no-daemon --console=plain
```

To run only the article-scroll regressions:

```bash
./gradlew :app:testDebugUnitTest \
  --tests com.hiosdra.hreader.presentation.article.ReaderWebViewGestureTest \
  --tests com.hiosdra.hreader.presentation.article.ReaderWebViewScrollTest \
  --tests com.hiosdra.hreader.presentation.article.ArticleScrollProgressTest \
  --no-daemon --console=plain
```

No emulator or connected-device setup is required for these commands. Real
WebView scrolling still has to be checked on a device with the feed below.

## Oversized article on a device

The Moby-Dick fixture contains one Atom entry with the complete article body:

- Feed: https://hreader-moby-dick-fixture.hiosdra.chatgpt.site/feed.xml
- Article: https://hreader-moby-dick-fixture.hiosdra.chatgpt.site/moby-dick.html

Use it to exercise the fallback path for documents above the 262,000 px WebView
height limit. Add the feed to FreshRSS or Miniflux, sync it in hReader, and open
the article after the entry has been downloaded.

Verify that:

1. an upward drag first hides the article header and then continues through the
   WebView body without a visible pause;
2. a downward drag brings the body to its beginning before revealing the header;
3. changing direction near the handoff does not move the header and body at
   different rates;
4. releasing the finger keeps the scroll responsive and does not reset the
   article position;
5. reopening the article restores a position near the previous location.

For a deterministic offline fallback check, sync the entry while online, enable
airplane mode, and then open it again in hReader.
