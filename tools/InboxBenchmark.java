import com.hiosdra.hreader.adapter.persistence.ArticlePersistenceMappersKt;
import com.hiosdra.hreader.adapter.persistence.room.entity.ArticleEntity;
import com.hiosdra.hreader.core.domain.model.ArticleStatus;
import com.hiosdra.hreader.core.domain.model.Entry;
import com.hiosdra.hreader.core.domain.model.Feed;
import java.time.Instant;
import com.hiosdra.hreader.core.application.content.ArticlePreviewKt;
import com.hiosdra.hreader.core.application.content.FeedBoilerplate;
import com.hiosdra.hreader.core.application.content.FeedBoilerplateKt;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntSupplier;

class InboxBenchmark {
    private static final com.sun.management.ThreadMXBean memory =
        (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();

    private static String article(int index) {
        StringBuilder body = new StringBuilder("<figure><img src='hero.jpg'></figure><p>Follow our feed</p>");
        for (int p = 0; p < 24; p++) {
            body.append("<p>Story ").append(index).append(", section ").append(p)
                .append(". Tests of <strong>connected devices</strong> cover installation, reliability, ")
                .append("power consumption and support for <a href='/details'>home automation</a>.</p>");
        }
        return body.append("<p>Subscribe for more news</p>").toString();
    }

    private static void measure(String name, IntSupplier task) {
        int checksum = task.getAsInt();
        long[] times = new long[9];
        long[] bytes = new long[9];
        long deadline = System.nanoTime() + 2_000_000_000L;
        do {
            if (task.getAsInt() != checksum) throw new AssertionError(name);
        } while (System.nanoTime() < deadline);
        for (int i = 0; i < times.length; i++) {
            long startBytes = memory.getCurrentThreadAllocatedBytes();
            long start = System.nanoTime();
            int result = task.getAsInt();
            long elapsed = System.nanoTime() - start;
            if (result != checksum) throw new AssertionError(name);
            times[i] = elapsed;
            bytes[i] = memory.getCurrentThreadAllocatedBytes() - startBytes;
        }
        Arrays.sort(times);
        Arrays.sort(bytes);
        System.out.printf(java.util.Locale.ROOT, "%s median_ms=%.3f median_alloc_mib=%.3f checksum=%d%n",
            name, times[4] / 1e6, bytes[4] / 1048576.0, checksum);
    }

    public static void main(String[] args) {
        List<String> inbox = new ArrayList<>();
        for (int i = 0; i < 1100; i++) inbox.add(article(i));
        var sample = inbox.subList(0, FeedBoilerplateKt.FEED_BOILERPLATE_SAMPLE_SIZE);
        FeedBoilerplate learned = FeedBoilerplateKt.learnFeedBoilerplate(sample);
        List<Entry> fetched = new ArrayList<>();
        List<ArticleEntity> stored = new ArrayList<>();
        Feed feed = new Feed(1L, "Tech", null, "https://example.com/feed", false, true, false);
        for (int i = 0; i < inbox.size(); i++) {
            var entry = new Entry(i, "Title", null, "https://example.com/" + i, Instant.EPOCH,
                inbox.get(i), null, feed, 3, List.of(), ArticleStatus.UNREAD, false);
            stored.add(ArticlePersistenceMappersKt.toEntity(entry, null));
            String html = new String(inbox.get(i).toCharArray());
            if (i % 100 == 0) html = "<p>Updated</p>" + html;
            fetched.add(new Entry(i, "Title", null, entry.getUrl(), Instant.EPOCH,
                html, null, feed, 3, List.of(), ArticleStatus.UNREAD, false));
        }
        measure("sync_mapping_1100_1pct_changed", () -> {
            int hash = 1;
            for (int i = 0; i < fetched.size(); i++) {
                var local = stored.get(i);
                var mapped = ArticlePersistenceMappersKt.toEntity(fetched.get(i), local);
                var merged = ArticlePersistenceMappersKt.reconciledWith(mapped, local, Instant.EPOCH);
                hash = 31 * hash + merged.getPreview().hashCode();
            }
            return hash;
        });
        measure("learn_30", () -> FeedBoilerplateKt.learnFeedBoilerplate(sample).encode().hashCode());
        measure("preview_381", () -> {
            int hash = 1;
            for (String html : inbox.subList(0, 381)) {
                hash = 31 * hash + ArticlePreviewKt.extractArticlePreview(html, learned).hashCode();
            }
            return hash;
        });
        measure("readability_1100", () -> {
            int readable = 0;
            for (String html : inbox) if (ArticlePreviewKt.hasReadableArticleText(html)) readable++;
            return readable;
        });
    }
}
