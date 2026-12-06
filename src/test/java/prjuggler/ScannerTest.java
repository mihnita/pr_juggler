package prjuggler;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import prjuggler.cache.CacheStore;
import prjuggler.cache.PrState;
import prjuggler.checks.Classifier;
import prjuggler.github.GitHubApi;
import prjuggler.github.RateLimitException;
import prjuggler.jira.JiraApi;
import prjuggler.jira.TicketService;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class ScannerTest {
    @Rule
    public TemporaryFolder tmpDir = new TemporaryFolder();

    private FakeGitHub github;
    private FakeJira jira;
    private CacheStore cache;
    private MutableClock clock;

    @Before
    public void setUp() {
        github = new FakeGitHub();
        jira = new FakeJira();
        cache = new CacheStore(tmpDir.getRoot().toPath(), "unicode-org", "icu");
        clock = new MutableClock(Instant.parse("2026-11-16T00:00:00Z"));
        jira.status.put("ICU-23000", "Accepted");
        jira.status.put("ICU-23001", "New");
    }

    private Scanner.Result run(boolean online) throws IOException {
        return run(online, "rules-v1", false, -1);
    }

    private Scanner.Result run(boolean online, String inputsHash, boolean force, int maxFetch) throws IOException {
        TicketService tickets = new TicketService(online ? jira : null, cache, Duration.ofHours(12), clock);
        return new Scanner("unicode-org", "icu", online ? github : null, cache, tickets, Classifier.standard(),
                TestData.icuConfig(), null, inputsHash, force, maxFetch, clock).run();
    }

    private PrState state(int n) throws IOException {
        return cache.loadState(n).orElseThrow();
    }

    @Test
    public void firstRunDownloadsClassifiesAndCaches() throws IOException {
        github.add(TestData.pull(1).file("icu4c/source/common/a.cpp").cla("success"));
        github.add(TestData.pull(2).title("Fix it").file("README.md").cla("success"));

        Scanner.Result r = run(true);

        assertEquals(2, r.fetched);
        assertEquals(2, r.classified.size());
        assertEquals(List.of("code_cpp", "src_icu4c", "src_icu4c_proper"), state(1).tags);
        assertEquals(List.of("bad_title", "code_other"), state(2).tags);
        assertEquals(1, state(1).history.size());
        assertEquals("first scan", state(1).history.get(0).reason);
        assertEquals("Accepted", state(1).facts.jiraStatus);
        // the human-readable cache layout
        Path repo = tmpDir.getRoot().toPath().resolve("unicode-org_icu");
        assertTrue(Files.exists(repo.resolve("open_pulls.json")));
        assertTrue(Files.exists(repo.resolve("pr/1.json")));
        for (String f : List.of("pull.json", "files.json", "commits.json", "status.json")) {
            assertTrue(f, Files.exists(repo.resolve("pr/1/2026-11-15_102203").resolve(f)));
        }
        assertTrue(Files.exists(repo.resolve("jira/ICU-23000.json")));
    }

    @Test
    public void unchangedPrIsNotDownloadedOrClassifiedAgain() throws IOException {
        github.add(TestData.pull(1).cla("success"));
        run(true);
        github.detailCalls = 0;

        Scanner.Result r = run(true);

        assertEquals(0, github.detailCalls);
        assertEquals(0, r.fetched);
        assertEquals(0, r.reclassified);
        assertEquals(1, state(1).history.size());
    }

    @Test
    public void updatedPrIsDownloadedAndHistoryRecordsTheTagChanges() throws IOException {
        github.add(TestData.pull(1).title("Fix it").cla("pending"));
        run(true);

        github.pulls.clear();
        github.add(TestData.pull(1).updatedAt("2026-11-25T09:00:00Z").title("ICU-23000 Fix it")
                .file("icu4j/main/A.java").cla("success"));
        Scanner.Result r = run(true);

        assertEquals(1, r.fetched);
        PrState s = state(1);
        assertEquals("2026-11-25_090000", s.snapshot);
        assertEquals(2, s.history.size());
        PrState.HistoryEntry h = s.history.get(1);
        assertEquals("PR updated", h.reason);
        assertEquals("2026-11-25T09:00:00Z", h.prUpdatedAt);
        assertEquals(List.of("code_java", "src_icu4j", "src_icu4j_proper"), h.added);
        assertEquals(List.of("bad_title", "no_cla"), h.removed);
        // both snapshots are kept
        assertTrue(cache.hasSnapshot(1, "2026-11-15_102203"));
        assertTrue(cache.hasSnapshot(1, "2026-11-25_090000"));
    }

    @Test
    public void updateWithSameTagsStillGetsAHistoryEntry() throws IOException {
        github.add(TestData.pull(1).cla("success"));
        run(true);
        github.pulls.clear();
        github.add(TestData.pull(1).updatedAt("2026-11-20T00:00:00Z").cla("success"));
        run(true);
        assertEquals(2, state(1).history.size());
        assertTrue(state(1).history.get(1).added.isEmpty());
    }

    @Test
    public void changedRulesReclassifyFromCacheWithoutDownloading() throws IOException {
        github.add(TestData.pull(1).cla("success"));
        run(true);
        github.detailCalls = 0;

        Scanner.Result r = run(false, "rules-v2", false, -1);

        assertEquals(0, github.detailCalls);
        assertEquals(1, r.reclassified);
        assertEquals(1, state(1).history.size()); // same tags: no new entry
        assertFalse(state(1).fingerprint.isEmpty());
    }

    @Test
    public void jiraStatusChangeIsNoticed() throws IOException {
        github.add(TestData.pull(1).title("ICU-23001 Fix").body(TestData.filledTemplate("ICU-23001")).cla("success"));
        run(true);
        assertTrue(state(1).tags.contains("ticket_not_approved"));

        jira.status.put("ICU-23001", "Accepted");
        run(true); // the Jira cache is still fresh: no change yet
        assertTrue(state(1).tags.contains("ticket_not_approved"));

        clock.advance(Duration.ofHours(13));
        run(true);
        PrState s = state(1);
        assertFalse(s.tags.contains("ticket_not_approved"));
        assertEquals("Jira status changed", s.history.get(s.history.size() - 1).reason);
        assertEquals(List.of("ticket_not_approved"), s.history.get(s.history.size() - 1).removed);
    }

    @Test
    public void rateLimitLeavesPrsPendingForTheNextRun() throws IOException {
        github.add(TestData.pull(1).cla("success"));
        github.add(TestData.pull(2).cla("success"));
        github.add(TestData.pull(3).cla("success"));
        github.failAfterDetailCalls = 3; // enough for one PR

        Scanner.Result r = run(true);
        assertTrue(r.rateLimited);
        assertEquals(1, r.fetched);
        assertEquals(1, r.classified.size());
        assertEquals(2, r.pending.size());

        github.failAfterDetailCalls = Integer.MAX_VALUE;
        r = run(true);
        assertEquals(2, r.fetched);
        assertEquals(3, r.classified.size());
        assertTrue(r.pending.isEmpty());
    }

    @Test
    public void maxFetchLimitsDownloads() throws IOException {
        github.add(TestData.pull(1).cla("success"));
        github.add(TestData.pull(2).cla("success"));
        Scanner.Result r = run(true, "rules-v1", false, 1);
        assertEquals(1, r.fetched);
        assertEquals(1, r.pending.size());
    }

    @Test
    public void notDownloadedUpdateKeepsOldTagsAndIsMarkedStale() throws IOException {
        github.add(TestData.pull(1).cla("success"));
        run(true);
        github.pulls.clear();
        github.add(TestData.pull(1).updatedAt("2026-11-30T00:00:00Z").cla("success"));

        Scanner.Result r = run(true, "rules-v1", false, 0);
        assertEquals(Set.of(1), r.stale);
        assertEquals("2026-11-15_102203", state(1).snapshot);
    }

    @Test
    public void closedPrIsMarkedOnce() throws IOException {
        github.add(TestData.pull(1).cla("success"));
        github.add(TestData.pull(2).cla("success"));
        run(true);
        github.pulls.remove(1);

        Scanner.Result r = run(true);
        assertEquals(List.of(2), r.closedThisRun);
        assertFalse(state(2).open);
        assertEquals(2, state(2).history.size());

        assertTrue(run(true).closedThisRun.isEmpty());
    }

    @Test
    public void offlineUsesTheCachedListAndSnapshots() throws IOException {
        github.add(TestData.pull(1).cla("success"));
        run(true);
        github.listCalls = 0;

        Scanner.Result r = run(false, "rules-v1", true, -1);
        assertEquals(0, github.listCalls);
        assertEquals(1, r.classified.size());
        assertEquals(1, r.reclassified);
        assertEquals("Accepted", state(1).facts.jiraStatus); // from the Jira cache
    }

    @Test
    public void offlineWithoutCacheFailsClearly() {
        IOException e = assertThrows(IOException.class, () -> run(false));
        assertTrue(e.getMessage(), e.getMessage().contains("without --offline"));
    }

    @Test
    public void openPrsAreCountedPerAuthor() throws IOException {
        github.add(TestData.pull(1).author("alice").cla("success"));
        github.add(TestData.pull(2).author("alice").cla("success"));
        github.add(TestData.pull(3).author("bob").cla("success"));
        Scanner.Result r = run(true);
        assertEquals(Map.of("alice", 2, "bob", 1), r.openPrsByAuthor);
    }

    // ---- fakes

    static final class FakeGitHub implements GitHubApi {
        final List<TestData.PullBuilder> pulls = new ArrayList<>();
        int detailCalls;
        int listCalls;
        int failAfterDetailCalls = Integer.MAX_VALUE;

        void add(TestData.PullBuilder b) {
            pulls.add(b);
        }

        private TestData.PullBuilder find(int n) {
            return pulls.stream().filter(p -> p.json().get("number").getAsInt() == n).findFirst().orElseThrow();
        }

        private void count() throws RateLimitException {
            if (detailCalls >= failAfterDetailCalls) {
                throw new RateLimitException("limit", Instant.parse("2026-11-16T01:00:00Z"));
            }
            detailCalls++;
        }

        @Override
        public JsonArray listOpenPulls(String owner, String repo) {
            listCalls++;
            JsonArray a = new JsonArray();
            pulls.forEach(p -> a.add(p.json().deepCopy()));
            return a;
        }

        @Override
        public JsonArray listPullFiles(String owner, String repo, int number) throws IOException {
            count();
            return find(number).files().deepCopy();
        }

        @Override
        public JsonArray listPullCommits(String owner, String repo, int number) throws IOException {
            count();
            return find(number).commits().deepCopy();
        }

        @Override
        public JsonObject combinedStatus(String owner, String repo, String sha) throws IOException {
            count();
            return pulls.stream()
                    .filter(p -> sha.equals(p.json().getAsJsonObject("head").get("sha").getAsString()))
                    .findFirst().orElseThrow().status().deepCopy();
        }

        @Override
        public int remainingCalls() {
            return -1;
        }
    }

    static final class FakeJira implements JiraApi {
        final Map<String, String> status = new HashMap<>();

        @Override
        public Optional<JsonObject> fetchIssue(String key) {
            if (!status.containsKey(key)) return Optional.empty();
            JsonObject st = new JsonObject();
            st.addProperty("name", status.get(key));
            JsonObject fields = new JsonObject();
            fields.add("status", st);
            fields.addProperty("summary", "Summary of " + key);
            JsonObject issue = new JsonObject();
            issue.addProperty("key", key);
            issue.add("fields", fields);
            return Optional.of(issue);
        }
    }

    static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
