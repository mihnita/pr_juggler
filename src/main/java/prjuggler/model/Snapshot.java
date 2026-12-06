package prjuggler.model;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import prjuggler.util.Json;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The raw GitHub data for one version of a PR (one value of updated_at), exactly as the
 * REST API returned it. Typed accessors read the bits that the checks need.
 *
 * @param id      the snapshot folder name, derived from updated_at (e.g. 2026-11-15_102203)
 * @param pull    one item of GET /repos/{o}/{r}/pulls
 * @param files   GET /repos/{o}/{r}/pulls/{n}/files (all pages)
 * @param commits GET /repos/{o}/{r}/pulls/{n}/commits (all pages)
 * @param status  GET /repos/{o}/{r}/commits/{sha}/status, or null if not fetched
 */
public record Snapshot(String id, JsonObject pull, JsonArray files, JsonArray commits, JsonObject status) {

    public int number() {
        return Json.integer(pull, "number", -1);
    }

    public String title() {
        String t = Json.str(pull, "title");
        return t == null ? "" : t;
    }

    public String body() {
        String b = Json.str(pull, "body");
        return b == null ? "" : b;
    }

    public String authorLogin() {
        return Json.str(Json.obj(pull, "user"), "login");
    }

    public String authorAssociation() {
        return Json.str(pull, "author_association");
    }

    public String htmlUrl() {
        return Json.str(pull, "html_url");
    }

    public String createdAt() {
        return Json.str(pull, "created_at");
    }

    public String updatedAt() {
        return Json.str(pull, "updated_at");
    }

    public String headSha() {
        return Json.str(Json.obj(pull, "head"), "sha");
    }

    public boolean draft() {
        return Json.bool(pull, "draft");
    }

    /** All the paths the PR touches, including the old path of renamed files. */
    public List<String> filePaths() {
        Set<String> paths = new LinkedHashSet<>();
        for (JsonElement e : files) {
            JsonObject f = e.getAsJsonObject();
            addIfPresent(paths, Json.str(f, "filename"));
            addIfPresent(paths, Json.str(f, "previous_filename"));
        }
        return new ArrayList<>(paths);
    }

    public int changedFileCount() {
        return files.size();
    }

    public int commitCount() {
        return commits.size();
    }

    /** The git author (name, email) and linked GitHub login of each commit of the PR. */
    public List<CommitAuthor> commitAuthors() {
        List<CommitAuthor> result = new ArrayList<>();
        for (JsonElement e : commits) {
            JsonObject c = e.getAsJsonObject();
            JsonObject gitAuthor = Json.obj(Json.obj(c, "commit"), "author");
            String login = Json.str(Json.obj(c, "author"), "login");
            result.add(new CommitAuthor(Json.str(gitAuthor, "name"), Json.str(gitAuthor, "email"), login));
        }
        return result;
    }

    /** The state (success, failure, pending, error) of one commit status context, or null if absent. */
    public String statusState(String context) {
        for (JsonElement e : Json.arr(status, "statuses")) {
            JsonObject s = e.getAsJsonObject();
            if (context.equals(Json.str(s, "context"))) {
                return Json.str(s, "state");
            }
        }
        return null;
    }

    private static void addIfPresent(Set<String> set, String value) {
        if (value != null && !value.isEmpty()) set.add(value);
    }

    /** The author of one commit: git name/email, and the GitHub login GitHub linked it to (may be null). */
    public record CommitAuthor(String name, String email, String login) {}
}
