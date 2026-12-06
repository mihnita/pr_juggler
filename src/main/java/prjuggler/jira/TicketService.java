package prjuggler.jira;

import com.google.gson.JsonObject;
import prjuggler.cache.CacheStore;
import prjuggler.util.Json;
import prjuggler.util.Log;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Looks up Jira tickets through the cache ({@code jira/KEY.json}).
 * A cached ticket younger than the TTL is used as is; an older one is fetched again.
 * Without a {@link JiraApi} (offline mode) any cached ticket is used, however old.
 * If Jira fails, a stale cached ticket is better than nothing.
 */
public final class TicketService {
    private final JiraApi api; // null when offline
    private final CacheStore cache;
    private final Duration ttl;
    private final Clock clock;
    private final Map<String, TicketInfo> memo = new HashMap<>();

    public TicketService(JiraApi api, CacheStore cache, Duration ttl, Clock clock) {
        this.api = api;
        this.cache = cache;
        this.ttl = ttl;
        this.clock = clock;
    }

    public TicketInfo lookup(String key) {
        return memo.computeIfAbsent(key, this::load);
    }

    private TicketInfo load(String key) {
        Optional<CacheStore.JiraEntry> cached = cache.loadJira(key);
        boolean fresh = cached.isPresent()
                && Instant.parse(cached.get().fetchedAt).plus(ttl).isAfter(clock.instant());
        if (cached.isPresent() && (fresh || api == null)) {
            return toInfo(key, cached.get());
        }
        if (api == null) {
            return TicketInfo.unknown(key);
        }
        try {
            Optional<JsonObject> issue = api.fetchIssue(key);
            CacheStore.JiraEntry entry = new CacheStore.JiraEntry();
            entry.key = key;
            entry.fetchedAt = clock.instant().toString();
            entry.found = issue.isPresent();
            entry.issue = issue.orElse(null);
            cache.saveJira(entry);
            Log.debug("Jira %s: %s", key, toInfo(key, entry).displayStatus());
            return toInfo(key, entry);
        } catch (IOException e) {
            Log.warn("Could not read Jira ticket %s: %s", key, e.getMessage());
            return cached.map(c -> toInfo(key, c)).orElse(TicketInfo.unknown(key));
        }
    }

    static TicketInfo toInfo(String key, CacheStore.JiraEntry entry) {
        if (!entry.found || entry.issue == null) {
            return TicketInfo.notFound(key);
        }
        JsonObject fields = Json.obj(entry.issue, "fields");
        return TicketInfo.of(key, Json.str(Json.obj(fields, "status"), "name"), Json.str(fields, "summary"));
    }
}
