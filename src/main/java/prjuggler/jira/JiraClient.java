package prjuggler.jira;

import com.google.gson.JsonObject;
import prjuggler.util.Json;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;

/** Reads public Jira issues through the Jira REST API v2 (no authentication). */
public final class JiraClient implements JiraApi {
    private static final String FIELDS = "status,summary,resolution,fixVersions,issuetype";

    private final HttpClient http;
    private final String baseUrl;

    public JiraClient(String baseUrl) {
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(20))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public Optional<JsonObject> fetchIssue(String key) throws IOException {
        URI uri = URI.create(baseUrl + "/rest/api/2/issue/" + URLEncoder.encode(key, StandardCharsets.UTF_8)
                + "?fields=" + FIELDS);
        HttpRequest req = HttpRequest.newBuilder(uri)
                .header("Accept", "application/json")
                .header("User-Agent", "pr-juggler")
                .timeout(Duration.ofSeconds(30))
                .GET()
                .build();
        HttpResponse<String> resp;
        try {
            resp = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted", e);
        }
        if (resp.statusCode() == 404) {
            return Optional.empty();
        }
        if (resp.statusCode() != 200) {
            throw new IOException("Jira " + uri + " returned HTTP " + resp.statusCode());
        }
        return Optional.of(Json.parse(resp.body()).getAsJsonObject());
    }
}
