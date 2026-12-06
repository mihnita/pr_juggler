package prjuggler.github;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.io.IOException;

/** The GitHub REST calls this tool needs (read-only). */
public interface GitHubApi {
    /** GET /repos/{owner}/{repo}/pulls?state=open, all pages. */
    JsonArray listOpenPulls(String owner, String repo) throws IOException;

    /** GET /repos/{owner}/{repo}/pulls/{number}/files, all pages. */
    JsonArray listPullFiles(String owner, String repo, int number) throws IOException;

    /** GET /repos/{owner}/{repo}/pulls/{number}/commits, all pages. */
    JsonArray listPullCommits(String owner, String repo, int number) throws IOException;

    /** GET /repos/{owner}/{repo}/commits/{sha}/status (combined commit status). */
    JsonObject combinedStatus(String owner, String repo, String sha) throws IOException;

    /** How many calls remain in the current rate-limit window, or -1 if not known yet. */
    int remainingCalls();
}
