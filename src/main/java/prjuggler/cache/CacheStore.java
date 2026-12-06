package prjuggler.cache;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import prjuggler.model.Snapshot;
import prjuggler.util.Json;
import prjuggler.util.Log;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * The on-disk cache, laid out to be readable by people:
 *
 * <pre>
 * .cache/{owner}_{repo}/
 *   open_pulls.json                the latest list of open PRs (raw API data)
 *   jira/ICU-12345.json            a Jira issue (raw API data) and when it was fetched
 *   pr/1234.json                   the PR's classification and history ({@link PrState})
 *   pr/1234/2026-11-15_102203/     raw API data for the version updated at that time:
 *       pull.json files.json commits.json status.json
 * </pre>
 */
public final class CacheStore {
    private static final DateTimeFormatter SNAPSHOT_ID =
            DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss").withZone(ZoneOffset.UTC);

    /** What is stored in {@code jira/KEY.json}. */
    public static final class JiraEntry {
        public String key;
        public String fetchedAt;
        public boolean found;
        public JsonObject issue;
    }

    private final Path repoDir;

    public CacheStore(Path cacheRoot, String owner, String repo) {
        this.repoDir = cacheRoot.resolve(owner + "_" + repo);
    }

    public Path repoDir() {
        return repoDir;
    }

    /** The snapshot folder name for an updated_at timestamp: 2026-11-15T10:22:03Z gives 2026-11-15_102203. */
    public static String snapshotId(String updatedAt) {
        return SNAPSHOT_ID.format(Instant.parse(updatedAt));
    }

    // ---- open PR list

    public void saveOpenPulls(JsonArray pulls) throws IOException {
        Json.write(repoDir.resolve("open_pulls.json"), pulls);
    }

    public Optional<JsonArray> loadOpenPulls() throws IOException {
        Path f = repoDir.resolve("open_pulls.json");
        return Files.exists(f) ? Optional.of(Json.read(f).getAsJsonArray()) : Optional.empty();
    }

    // ---- PR state

    private Path stateFile(int number) {
        return repoDir.resolve("pr").resolve(number + ".json");
    }

    public Optional<PrState> loadState(int number) throws IOException {
        Path f = stateFile(number);
        return Files.exists(f) ? Optional.of(Json.read(f, PrState.class)) : Optional.empty();
    }

    public void saveState(PrState state) throws IOException {
        Json.write(stateFile(state.number), state);
    }

    /** The numbers of all PRs with a state file, open or not. */
    public List<Integer> stateNumbers() throws IOException {
        Path dir = repoDir.resolve("pr");
        if (!Files.isDirectory(dir)) return List.of();
        List<Integer> result = new ArrayList<>();
        try (Stream<Path> s = Files.list(dir)) {
            s.map(p -> p.getFileName().toString())
                    .filter(n -> n.matches("\\d+\\.json"))
                    .forEach(n -> result.add(Integer.parseInt(n.substring(0, n.length() - 5))));
        }
        result.sort(Comparator.naturalOrder());
        return result;
    }

    // ---- snapshots

    private Path snapshotDir(int number, String id) {
        return repoDir.resolve("pr").resolve(String.valueOf(number)).resolve(id);
    }

    public boolean hasSnapshot(int number, String id) {
        return Files.isRegularFile(snapshotDir(number, id).resolve("pull.json"));
    }

    /** Saves a snapshot. pull.json is written last, so a snapshot without it is incomplete. */
    public void saveSnapshot(Snapshot s) throws IOException {
        Path dir = snapshotDir(s.number(), s.id());
        Json.write(dir.resolve("files.json"), s.files());
        Json.write(dir.resolve("commits.json"), s.commits());
        if (s.status() != null) {
            Json.write(dir.resolve("status.json"), s.status());
        }
        Json.write(dir.resolve("pull.json"), s.pull());
    }

    public Snapshot loadSnapshot(int number, String id) throws IOException {
        Path dir = snapshotDir(number, id);
        JsonObject pull = Json.read(dir.resolve("pull.json")).getAsJsonObject();
        JsonArray files = readArray(dir.resolve("files.json"));
        JsonArray commits = readArray(dir.resolve("commits.json"));
        Path statusFile = dir.resolve("status.json");
        JsonObject status = Files.exists(statusFile) ? Json.read(statusFile).getAsJsonObject() : null;
        return new Snapshot(id, pull, files, commits, status);
    }

    private static JsonArray readArray(Path f) throws IOException {
        if (!Files.exists(f)) return new JsonArray();
        JsonElement e = Json.read(f);
        return e.isJsonArray() ? e.getAsJsonArray() : new JsonArray();
    }

    // ---- Jira

    private Path jiraFile(String key) {
        return repoDir.resolve("jira").resolve(key.replaceAll("[^A-Za-z0-9_-]", "_") + ".json");
    }

    public Optional<JiraEntry> loadJira(String key) {
        Path f = jiraFile(key);
        if (!Files.exists(f)) return Optional.empty();
        try {
            return Optional.of(Json.read(f, JiraEntry.class));
        } catch (IOException | RuntimeException e) {
            Log.warn("Ignoring unreadable cache file %s: %s", f, e.getMessage());
            return Optional.empty();
        }
    }

    public void saveJira(JiraEntry entry) {
        try {
            Json.write(jiraFile(entry.key), entry);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
