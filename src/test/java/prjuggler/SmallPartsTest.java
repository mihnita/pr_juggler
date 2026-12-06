package prjuggler;

import com.google.gson.JsonObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import prjuggler.cache.CacheStore;
import prjuggler.cache.PrState;
import prjuggler.jira.JiraApi;
import prjuggler.jira.TicketInfo;
import prjuggler.jira.TicketService;
import prjuggler.model.Snapshot;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class SmallPartsTest {
    @Rule
    public TemporaryFolder tmpDir = new TemporaryFolder();

    // ---- Options

    @Test
    public void optionsDefaults() {
        Options o = Options.parse("unicode-org/icu");
        assertEquals("unicode-org", o.owner());
        assertEquals("icu", o.repo());
        assertNull(o.gitLog());
        assertEquals(Path.of("config", "icu.json"), o.config());
        assertEquals(Path.of(".cache"), o.cacheDir());
        assertEquals(Path.of("reports", "unicode-org_icu.html"), o.report());
        assertFalse(o.offline());
        assertEquals(-1, o.maxFetch());
    }

    @Test
    public void optionsAll() {
        Options o = Options.parse("--offline", "--git-log", "log.txt", "a/b", "--max-fetch", "5", "--reclassify",
                "--report", "r.html", "--cache-dir", "c", "--config", "x.json", "-v");
        assertTrue(o.offline());
        assertTrue(o.reclassify());
        assertTrue(o.verbose());
        assertEquals(Path.of("log.txt"), o.gitLog());
        assertEquals(5, o.maxFetch());
        assertEquals(Path.of("r.html"), o.report());
    }

    @Test
    public void optionsErrors() {
        assertThrows(IllegalArgumentException.class, () -> Options.parse());
        assertThrows(IllegalArgumentException.class, () -> Options.parse("icu"));
        assertThrows(IllegalArgumentException.class, () -> Options.parse("a/b/c"));
        assertThrows(IllegalArgumentException.class, () -> Options.parse("a/b", "--bogus"));
        assertThrows(IllegalArgumentException.class, () -> Options.parse("a/b", "--git-log"));
        assertThrows(IllegalArgumentException.class, () -> Options.parse("a/b", "--max-fetch", "many"));
        assertThrows(IllegalArgumentException.class, () -> Options.parse("a/b", "c/d"));
    }

    // ---- Cache

    @Test
    public void snapshotIdIsReadableAndSortable() {
        assertEquals("2026-11-15_102203", CacheStore.snapshotId("2026-11-15T10:22:03Z"));
        assertEquals("2026-01-02_030405", CacheStore.snapshotId("2026-01-02T03:04:05Z"));
    }

    @Test
    public void stateAndSnapshotRoundTrip() throws IOException {
        CacheStore cache = new CacheStore(tmpDir.getRoot().toPath(), "o", "r");
        PrState s = new PrState();
        s.number = 42;
        s.title = "ICU-1 <b>Fix</b>";
        s.tags = List.of("a", "b");
        s.facts.authorPriorCommits = 3;
        cache.saveState(s);
        PrState back = cache.loadState(42).orElseThrow();
        assertEquals("ICU-1 <b>Fix</b>", back.title);
        assertEquals(List.of("a", "b"), back.tags);
        assertEquals(Integer.valueOf(3), back.facts.authorPriorCommits);
        assertEquals(List.of(42), cache.stateNumbers());
        assertTrue(cache.loadState(7).isEmpty());

        Snapshot snap = TestData.pull(42).file("x.cpp").commit("A", "a@example.com", "a").snapshot();
        Snapshot withId = new Snapshot("2026-11-15_102203", snap.pull(), snap.files(), snap.commits(), null);
        cache.saveSnapshot(withId);
        assertTrue(cache.hasSnapshot(42, "2026-11-15_102203"));
        Snapshot loaded = cache.loadSnapshot(42, "2026-11-15_102203");
        assertEquals(List.of("x.cpp"), loaded.filePaths());
        assertEquals(1, loaded.commitCount());
        assertNull(loaded.status());
    }

    // ---- Jira cache

    @Test
    public void ticketServiceCachesAndRespectsTtl() {
        CacheStore cache = new CacheStore(tmpDir.getRoot().toPath(), "o", "r");
        AtomicInteger calls = new AtomicInteger();
        String[] status = {"New"};
        JiraApi api = key -> {
            calls.incrementAndGet();
            JsonObject st = new JsonObject();
            st.addProperty("name", status[0]);
            JsonObject fields = new JsonObject();
            fields.add("status", st);
            JsonObject issue = new JsonObject();
            issue.add("fields", fields);
            return Optional.of(issue);
        };
        Instant t0 = Instant.parse("2026-11-16T00:00:00Z");

        TicketInfo a = new TicketService(api, cache, Duration.ofHours(12), Clock.fixed(t0, ZoneOffset.UTC)).lookup("ICU-1");
        assertEquals("New", a.status());
        status[0] = "Accepted";
        // a new run within the TTL uses the cache
        TicketInfo b = new TicketService(api, cache, Duration.ofHours(12),
                Clock.fixed(t0.plus(Duration.ofHours(1)), ZoneOffset.UTC)).lookup("ICU-1");
        assertEquals("New", b.status());
        assertEquals(1, calls.get());
        // after the TTL it asks Jira again
        TicketInfo c = new TicketService(api, cache, Duration.ofHours(12),
                Clock.fixed(t0.plus(Duration.ofHours(13)), ZoneOffset.UTC)).lookup("ICU-1");
        assertEquals("Accepted", c.status());
        assertEquals(2, calls.get());
        // offline: any cached value, however old
        TicketInfo d = new TicketService(null, cache, Duration.ofHours(12),
                Clock.fixed(t0.plus(Duration.ofDays(30)), ZoneOffset.UTC)).lookup("ICU-1");
        assertEquals("Accepted", d.status());
        // offline and not cached: unknown
        assertFalse(new TicketService(null, cache, Duration.ofHours(12), Clock.systemUTC()).lookup("ICU-2").known());
    }

    @Test
    public void ticketServiceFallsBackToStaleCacheWhenJiraFails() {
        CacheStore cache = new CacheStore(tmpDir.getRoot().toPath(), "o", "r");
        CacheStore.JiraEntry e = new CacheStore.JiraEntry();
        e.key = "ICU-1";
        e.fetchedAt = "2020-01-01T00:00:00Z";
        e.found = false;
        cache.saveJira(e);
        JiraApi failing = key -> {
            throw new IOException("down");
        };
        TicketInfo t = new TicketService(failing, cache, Duration.ofHours(1), Clock.systemUTC()).lookup("ICU-1");
        assertTrue(t.known());
        assertFalse(t.found());
    }
}
