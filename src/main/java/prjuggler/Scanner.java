package prjuggler;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import prjuggler.cache.CacheStore;
import prjuggler.cache.PrState;
import prjuggler.checks.CheckContext;
import prjuggler.checks.Classifier;
import prjuggler.config.Config;
import prjuggler.github.GitHubApi;
import prjuggler.github.RateLimitException;
import prjuggler.gitlog.AuthorIndex;
import prjuggler.jira.TicketInfo;
import prjuggler.jira.TicketService;
import prjuggler.model.Classification;
import prjuggler.model.Snapshot;
import prjuggler.util.Hashing;
import prjuggler.util.Json;
import prjuggler.util.Log;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * One run over the open PRs of a repository:
 * <ol>
 *   <li>get the list of open PRs (from GitHub, or from the cache when offline);</li>
 *   <li>download the details of each PR whose updated_at is new (a new snapshot);</li>
 *   <li>classify a PR again when anything it depends on changed: its snapshot, the rules,
 *       the git log, or the status of its Jira ticket;</li>
 *   <li>add a history entry when the PR was updated or its tags changed;</li>
 *   <li>mark the PRs that are no longer open.</li>
 * </ol>
 */
public final class Scanner {
    /** Calls needed to download one PR: files, commits, status. */
    static final int CALLS_PER_PR = 3;

    private final String owner;
    private final String repo;
    private final GitHubApi github; // null when offline
    private final CacheStore cache;
    private final TicketService tickets;
    private final Classifier classifier;
    private final Config config;
    private final AuthorIndex authors; // null without a git log
    private final String inputsHash; // rules + git log
    private final boolean forceReclassify;
    private final int maxFetch; // < 0: no limit
    private final Clock clock;

    /** What a run produced. */
    public static final class Result {
        /** The open PRs that have a classification, newest first. */
        public final List<PrState> classified = new ArrayList<>();
        /** The open PRs not downloaded yet (rate limit, errors), as raw list items. */
        public final List<JsonObject> pending = new ArrayList<>();
        /** Open PRs whose newest version is not downloaded yet: their tags are from an older version. */
        public final Set<Integer> stale = new TreeSet<>();
        /** Number of open PRs per author login. */
        public final Map<String, Integer> openPrsByAuthor = new LinkedHashMap<>();
        public final List<Integer> closedThisRun = new ArrayList<>();
        public int fetched;
        public int reclassified;
        public int failed;
        public boolean rateLimited;
        public Instant rateLimitResetAt;
        public int openCount;
    }

    public Scanner(String owner, String repo, GitHubApi github, CacheStore cache, TicketService tickets,
                   Classifier classifier, Config config, AuthorIndex authors, String inputsHash,
                   boolean forceReclassify, int maxFetch, Clock clock) {
        this.owner = owner;
        this.repo = repo;
        this.github = github;
        this.cache = cache;
        this.tickets = tickets;
        this.classifier = classifier;
        this.config = config;
        this.authors = authors;
        this.inputsHash = inputsHash;
        this.forceReclassify = forceReclassify;
        this.maxFetch = maxFetch;
        this.clock = clock;
    }

    public Result run() throws IOException {
        Result result = new Result();
        JsonArray open = loadOpenList();
        result.openCount = open.size();
        Set<Integer> openNumbers = new HashSet<>();

        for (JsonElement e : open) {
            JsonObject item = e.getAsJsonObject();
            String login = Json.str(Json.obj(item, "user"), "login");
            if (login != null) result.openPrsByAuthor.merge(login, 1, Integer::sum);
        }

        int index = 0;
        for (JsonElement e : open) {
            index++;
            JsonObject item = e.getAsJsonObject();
            int number = Json.integer(item, "number", -1);
            openNumbers.add(number);
            String snapshotId = CacheStore.snapshotId(Json.str(item, "updated_at"));
            Optional<PrState> prev = cache.loadState(number);

            boolean haveLatest = cache.hasSnapshot(number, snapshotId);
            if (!haveLatest && canFetch(result)) {
                haveLatest = fetchSnapshot(item, snapshotId, result);
                if (haveLatest) {
                    Log.info("[%d/%d] #%d downloaded (%s)", index, open.size(), number, snapshotId);
                }
            }
            String useSnapshot = haveLatest ? snapshotId : prev.map(s -> s.snapshot).orElse(null);
            if (useSnapshot == null) {
                result.pending.add(item);
                continue;
            }
            if (!haveLatest) {
                result.stale.add(number);
            }
            PrState state = classifyIfNeeded(prev.orElse(null), number, useSnapshot, result);
            result.classified.add(state);
        }
        markClosed(openNumbers, result);
        return result;
    }

    private JsonArray loadOpenList() throws IOException {
        if (github == null) {
            return cache.loadOpenPulls().orElseThrow(() -> new IOException(
                    "Offline, and there is no cached list of open PRs in " + cache.repoDir()
                            + ". Run once without --offline first."));
        }
        JsonArray open = github.listOpenPulls(owner, repo);
        cache.saveOpenPulls(open);
        Log.info("%d open PRs in %s/%s", open.size(), owner, repo);
        return open;
    }

    private boolean canFetch(Result result) {
        if (github == null || result.rateLimited) return false;
        if (maxFetch >= 0 && result.fetched >= maxFetch) return false;
        int remaining = github.remainingCalls();
        if (remaining >= 0 && remaining < CALLS_PER_PR) {
            result.rateLimited = true;
            Log.warn("GitHub rate limit almost used up (%d calls left); the other PRs will be downloaded next run.",
                    remaining);
            return false;
        }
        return true;
    }

    /** Downloads files, commits and status of one PR and saves them as a snapshot. */
    private boolean fetchSnapshot(JsonObject item, String snapshotId, Result result) {
        int number = Json.integer(item, "number", -1);
        try {
            JsonArray files = github.listPullFiles(owner, repo, number);
            JsonArray commits = github.listPullCommits(owner, repo, number);
            String sha = Json.str(Json.obj(item, "head"), "sha");
            JsonObject status = sha == null ? null : github.combinedStatus(owner, repo, sha);
            cache.saveSnapshot(new Snapshot(snapshotId, item, files, commits, status));
            result.fetched++;
            return true;
        } catch (RateLimitException ex) {
            result.rateLimited = true;
            result.rateLimitResetAt = ex.resetAt();
            Log.warn("GitHub rate limit exceeded%s; the other PRs will be downloaded next run.",
                    ex.resetAt() == null ? "" : " (resets at " + ex.resetAt() + ")");
        } catch (IOException ex) {
            result.failed++;
            Log.warn("Could not download PR #%d: %s", number, ex.getMessage());
        }
        return false;
    }

    PrState classifyIfNeeded(PrState prev, int number, String snapshotId, Result result) throws IOException {
        String fingerprint = Hashing.sha256(inputsHash, snapshotId);
        String reason = reasonToClassify(prev, snapshotId, fingerprint);
        if (reason == null) {
            return prev;
        }
        Snapshot snapshot = cache.loadSnapshot(number, snapshotId);
        Classification c = classifier.classify(new CheckContext(snapshot, config, authors, tickets::lookup));
        result.reclassified++;

        PrState state = prev != null ? prev : new PrState();
        List<String> oldTags = prev == null ? List.of() : prev.tags;
        List<String> newTags = new ArrayList<>(c.tags());
        boolean newVersion = prev == null || !snapshotId.equals(prev.snapshot);

        state.number = number;
        state.title = snapshot.title();
        state.author = snapshot.authorLogin();
        state.htmlUrl = snapshot.htmlUrl();
        state.createdAt = snapshot.createdAt();
        state.updatedAt = snapshot.updatedAt();
        state.headSha = snapshot.headSha();
        state.draft = snapshot.draft();
        state.open = true;
        state.snapshot = snapshotId;
        state.fingerprint = fingerprint;
        state.classifiedAt = clock.instant().toString();
        state.facts = c.facts();

        if (newVersion || !oldTags.equals(newTags) || "reopened".equals(reason)) {
            PrState.HistoryEntry h = new PrState.HistoryEntry();
            h.scannedAt = state.classifiedAt;
            h.prUpdatedAt = state.updatedAt;
            h.reason = reason;
            h.snapshot = snapshotId;
            h.tags = newTags;
            h.added = minus(newTags, oldTags);
            h.removed = minus(oldTags, newTags);
            h.jiraStatus = c.facts().jiraStatus;
            state.history.add(h);
            Log.debug("#%d %s: +%s -%s", number, reason, h.added, h.removed);
        }
        state.tags = newTags;
        cache.saveState(state);
        return state;
    }

    /** Why the PR must be classified again, or null if its cached tags are still good. */
    private String reasonToClassify(PrState prev, String snapshotId, String fingerprint) {
        if (prev == null) return "first scan";
        if (!snapshotId.equals(prev.snapshot)) return "PR updated";
        if (!prev.open) return "reopened";
        if (!fingerprint.equals(prev.fingerprint)) return "rules or git log changed";
        if (forceReclassify) return "reclassified";
        if (prev.facts != null && prev.facts.ticket != null) {
            TicketInfo t = tickets.lookup(prev.facts.ticket);
            if (t.known() && !Objects.equals(t.displayStatus(), prev.facts.jiraStatus)) {
                return "Jira status changed";
            }
        }
        return null;
    }

    private void markClosed(Set<Integer> openNumbers, Result result) throws IOException {
        for (int number : cache.stateNumbers()) {
            if (openNumbers.contains(number)) continue;
            Optional<PrState> s = cache.loadState(number);
            if (s.isEmpty() || !s.get().open) continue;
            PrState state = s.get();
            state.open = false;
            PrState.HistoryEntry h = new PrState.HistoryEntry();
            h.scannedAt = clock.instant().toString();
            h.prUpdatedAt = state.updatedAt;
            h.reason = "no longer open (merged or closed)";
            h.snapshot = state.snapshot;
            h.tags = state.tags;
            state.history.add(h);
            cache.saveState(state);
            result.closedThisRun.add(number);
        }
    }

    private static List<String> minus(List<String> a, List<String> b) {
        List<String> r = new ArrayList<>(a);
        r.removeAll(b);
        return r;
    }
}
