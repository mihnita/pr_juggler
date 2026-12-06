package prjuggler.github;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import prjuggler.util.Json;
import prjuggler.util.Log;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Calls the GitHub REST API with java.net.http, optionally authenticated. */
public final class GitHubClient implements GitHubApi {
    public static final String API_VERSION = "2026-03-10";
    private static final String BASE = "https://api.github.com";
    private static final Pattern NEXT_LINK = Pattern.compile("<([^>]+)>\\s*;\\s*rel=\"next\"");

    private final HttpClient http;
    private final String token; // may be null
    private int remaining = -1;
    private Instant resetAt;
    private int callCount;

    public GitHubClient(String token) {
        this.token = token;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(20))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public JsonArray listOpenPulls(String owner, String repo) throws IOException {
        return getAllPages(BASE + "/repos/" + owner + "/" + repo
                + "/pulls?state=open&sort=created&direction=desc&per_page=100");
    }

    @Override
    public JsonArray listPullFiles(String owner, String repo, int number) throws IOException {
        return getAllPages(BASE + "/repos/" + owner + "/" + repo + "/pulls/" + number + "/files?per_page=100");
    }

    @Override
    public JsonArray listPullCommits(String owner, String repo, int number) throws IOException {
        return getAllPages(BASE + "/repos/" + owner + "/" + repo + "/pulls/" + number + "/commits?per_page=100");
    }

    @Override
    public JsonObject combinedStatus(String owner, String repo, String sha) throws IOException {
        return get(BASE + "/repos/" + owner + "/" + repo + "/commits/" + sha + "/status?per_page=100")
                .body().getAsJsonObject();
    }

    @Override
    public int remainingCalls() {
        return remaining;
    }

    public Instant resetAt() {
        return resetAt;
    }

    public int callCount() {
        return callCount;
    }

    private JsonArray getAllPages(String url) throws IOException {
        JsonArray all = new JsonArray();
        String next = url;
        while (next != null) {
            Page page = get(next);
            all.addAll(page.body().getAsJsonArray());
            next = page.next().orElse(null);
        }
        return all;
    }

    private record Page(JsonElement body, Optional<String> next) {}

    private Page get(String url) throws IOException {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url))
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", API_VERSION)
                .header("User-Agent", "pr-juggler")
                .timeout(Duration.ofSeconds(60))
                .GET();
        if (token != null) {
            b.header("Authorization", "Bearer " + token);
        }
        HttpResponse<String> resp;
        try {
            resp = http.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted", e);
        }
        callCount++;
        resp.headers().firstValue("x-ratelimit-remaining").ifPresent(v -> remaining = Integer.parseInt(v));
        resp.headers().firstValue("x-ratelimit-reset")
                .ifPresent(v -> resetAt = Instant.ofEpochSecond(Long.parseLong(v)));
        Log.debug("GET %s -> %d (%d calls left)", url, resp.statusCode(), remaining);

        int code = resp.statusCode();
        if ((code == 403 || code == 429) && (remaining == 0 || resp.headers().firstValue("retry-after").isPresent())) {
            throw new RateLimitException("GitHub rate limit exceeded", resetAt);
        }
        if (code != 200) {
            throw new IOException("GitHub " + url + " returned HTTP " + code + ": " + abbreviate(resp.body()));
        }
        return new Page(Json.parse(resp.body()), nextLink(resp.headers().firstValue("link").orElse(null)));
    }

    /** The rel="next" URL of a Link header, if any. */
    static Optional<String> nextLink(String linkHeader) {
        if (linkHeader == null) return Optional.empty();
        Matcher m = NEXT_LINK.matcher(linkHeader);
        return m.find() ? Optional.of(m.group(1)) : Optional.empty();
    }

    private static String abbreviate(String s) {
        return s.length() > 300 ? s.substring(0, 300) + "..." : s;
    }
}
