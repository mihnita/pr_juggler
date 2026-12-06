package prjuggler.report;

import com.google.gson.JsonObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import prjuggler.Scanner;
import prjuggler.TestData;
import prjuggler.cache.PrState;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class HtmlReportTest {
    private static final Instant NOW = Instant.parse("2026-12-06T00:00:00Z");

    @Rule
    public TemporaryFolder tmpDir = new TemporaryFolder();

    private static PrState pr(int n, String title, List<String> tags) {
        PrState s = new PrState();
        s.number = n;
        s.title = title;
        s.author = "alice";
        s.htmlUrl = "https://github.com/unicode-org/icu/pull/" + n;
        s.createdAt = "2026-11-12T08:00:00Z";
        s.updatedAt = "2026-11-15T10:22:03Z";
        s.tags = tags;
        s.facts.ticket = "ICU-23000";
        s.facts.jiraStatus = "New";
        s.facts.ticketFound = true;
        s.facts.ticketApproved = false;
        s.facts.authorPriorCommits = 0;
        s.facts.firstTimeContributor = true;
        PrState.HistoryEntry h = new PrState.HistoryEntry();
        h.scannedAt = "2026-11-16T00:00:00Z";
        h.prUpdatedAt = s.updatedAt;
        h.reason = "PR updated";
        h.added = List.of("no_cla");
        h.removed = List.of("bad_title");
        s.history.add(h);
        return s;
    }

    @Test
    public void rendersRowsTagsHistoryAndEscapes() throws IOException {
        Scanner.Result r = new Scanner.Result();
        r.openCount = 2;
        r.classified.add(pr(4418, "ICU-23000 Fix <script>alert(1)</script> & \"more\"", List.of("no_cla", "src_icu4c")));
        r.openPrsByAuthor.put("alice", 2);
        JsonObject pending = TestData.pull(4419).title("Pending one").json();
        r.pending.add(pending);

        String html = new HtmlReport("unicode-org/icu", TestData.icuConfig(), NOW).render(r);

        assertTrue(html.startsWith("<!DOCTYPE html>"));
        assertFalse(html.contains("<script>alert(1)"));
        assertTrue(html.contains("Fix &lt;script&gt;alert(1)&lt;/script&gt; &amp; &quot;more&quot;"));
        // in attributes too
        assertTrue(html.contains("data-search=\"4418 icu-23000 fix &lt;script&gt;alert(1)&lt;/script&gt; &amp; &quot;more&quot; alice icu-23000\""));
        // numbers are not formatted with a thousands separator
        assertTrue(html.contains("<td data-sort=\"4418\"><a href=\"https://github.com/unicode-org/icu/pull/4418\">#4418</a></td>"));
        assertTrue(html.contains("data-tags=\"no_cla src_icu4c\""));
        assertTrue(html.contains("class=\"chip problem\">no_cla"));
        assertTrue(html.contains("class=\"chip area\">src_icu4c"));
        assertTrue(html.contains("https://unicode-org.atlassian.net/browse/ICU-23000"));
        assertTrue(html.contains("first time"));
        assertTrue(html.contains("2 open PRs"));
        assertTrue(html.contains("+no_cla"));
        assertTrue(html.contains("−bad_title"));
        assertTrue(html.contains("not downloaded yet"));
        assertTrue(html.contains("#4419"));
        assertTrue(html.contains("<tr class=\"pending\""));
    }

    @Test
    public void showsOutdatedAndRateLimit() throws IOException {
        Scanner.Result r = new Scanner.Result();
        r.classified.add(pr(1, "ICU-1 Fix", List.of()));
        r.stale.add(1);
        r.rateLimited = true;
        r.rateLimitResetAt = Instant.parse("2026-12-06T01:00:00Z");

        String html = new HtmlReport("o/r", TestData.icuConfig(), NOW).render(r);

        assertTrue(html.contains(">outdated</span>"));
        assertTrue(html.contains("1 with newer changes not downloaded yet"));
        assertTrue(html.contains("stopped by the GitHub rate limit (resets 2026-12-06 01:00 UTC)"));
    }

    @Test
    public void writesThePageWithSeparateCssAndJs() throws IOException {
        Path out = tmpDir.getRoot().toPath().resolve("reports").resolve("unicode-org_icu.html");
        Scanner.Result r = new Scanner.Result();
        r.classified.add(pr(1, "ICU-1 Fix", List.of("no_cla")));

        new HtmlReport("unicode-org/icu", TestData.icuConfig(), NOW).write(out, r);

        String html = Files.readString(out, StandardCharsets.UTF_8);
        assertTrue(html.contains("<link rel=\"stylesheet\" href=\"report.css\">"));
        assertTrue(html.contains("<script src=\"report.js\" defer></script>"));
        assertFalse(html.contains("<style"));
        assertFalse(html.contains("addEventListener"));
        for (String asset : HtmlReport.ASSETS) {
            Path f = out.getParent().resolve(asset);
            assertTrue(asset, Files.isRegularFile(f));
            try (InputStream in = HtmlReport.class.getResourceAsStream("/report/" + asset)) {
                assertArrayEquals(asset, in.readAllBytes(), Files.readAllBytes(f));
            }
        }
    }

    @Test
    public void helpers() {
        assertEquals("1 commit", ReportModelBuilder.plural(1, "commit"));
        assertEquals("0 commits", ReportModelBuilder.plural(0, "commit"));
        assertEquals("2026-11-15", ReportModelBuilder.fmtDate("2026-11-15T10:22:03Z"));
        assertEquals("", ReportModelBuilder.fmtDate(null));
        assertEquals("2026-11-15 10:22", ReportModelBuilder.fmtDateTime("2026-11-15T10:22:03Z"));
    }
}
