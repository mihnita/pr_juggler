package prjuggler.report;

import java.util.List;

/**
 * Everything the report template ({@code report/report.ftlh}) shows, already formatted:
 * the template only lays it out. Fields documented as "or null" are optional in the template.
 *
 * @param rateLimitResetAt when the GitHub rate limit resets, or null
 */
public record ReportModel(
        String repoName,
        String generatedAt,
        int openCount,
        int classifiedCount,
        int pendingCount,
        int staleCount,
        boolean rateLimited,
        String rateLimitResetAt,
        List<TagFilter> tagFilters,
        List<Row> rows) {

    /** A button of the tag bar: a tag and how many PRs have it. */
    public record TagFilter(String tag, String category, int count) {}

    /**
     * A tag as shown on a PR.
     *
     * @param category the CSS class that colors it
     * @param title    tooltip, such as "3 files", or null
     */
    public record Chip(String tag, String category, String title) {}

    /** A date column: sort key (epoch seconds), date, date and time (for the tooltip), age. */
    public record DateCell(long sortKey, String date, String dateTime, String age) {}

    /** @param details such as "321 commits · 3 open PRs · member" */
    public record Author(String login, boolean firstTime, String details) {}

    /**
     * @param summary     the Jira summary (tooltip), or null
     * @param status      the Jira status, or null if unknown
     * @param statusClass ok, warn or bad
     */
    public record Ticket(String key, String url, String summary, String status, String statusClass) {}

    /**
     * One step of a PR's history.
     *
     * @param sameTags    the PR changed but its tags did not
     * @param initialTags the tags at the first scan (empty for the other steps)
     */
    public record HistoryItem(String date, String scannedAt, String reason, List<String> added,
                              List<String> removed, boolean sameTags, List<Chip> initialTags) {}

    /** @param summary such as "3 changes" */
    public record History(String summary, String createdDate, List<HistoryItem> items) {}

    /**
     * One PR. A pending PR (not downloaded yet) has no ticket, file count, tags or history.
     *
     * @param outdatedSince the date of the version the tags come from, when newer changes were not
     *                      downloaded yet; otherwise null
     * @param tagsAttr      the tags separated by spaces, for the filters
     * @param search        lowercase text the free-text filter searches
     * @param ticket        or null
     * @param files         number of changed files, or null
     * @param history       or null
     */
    public record Row(int number, String url, String title, boolean pending, boolean draft, String outdatedSince,
                      String tagsAttr, String search, Author author, Ticket ticket, DateCell created,
                      DateCell updated, Integer files, List<Chip> tags, History history) {}
}
