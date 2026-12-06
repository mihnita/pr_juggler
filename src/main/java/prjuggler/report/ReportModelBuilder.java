package prjuggler.report;

import com.google.gson.JsonObject;
import prjuggler.Scanner;
import prjuggler.cache.PrState;
import prjuggler.config.Config;
import prjuggler.model.PrFacts;
import prjuggler.util.Json;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** Turns the result of a run into a {@link ReportModel}: all the sorting, counting and formatting. */
final class ReportModelBuilder {
    private final Config config;
    private final Instant now;
    /** Tag to category, in the config's order. */
    private final Map<String, String> tagCategory = new LinkedHashMap<>();

    ReportModelBuilder(Config config, Instant now) {
        this.config = config;
        this.now = now;
        config.tagCategoryMap().forEach((cat, tags) -> tags.forEach(t -> tagCategory.put(t, cat)));
    }

    ReportModel build(String repoName, Scanner.Result result) {
        List<PrState> prs = new ArrayList<>(result.classified);
        prs.sort(Comparator.comparingInt((PrState s) -> s.number).reversed());

        List<ReportModel.Row> rows = new ArrayList<>();
        for (PrState s : prs) rows.add(row(s, result));
        for (JsonObject item : result.pending) rows.add(pendingRow(item, result));

        return new ReportModel(
                repoName,
                fmtDateTime(now.toString()),
                result.openCount,
                prs.size(),
                result.pending.size(),
                result.stale.size(),
                result.rateLimited,
                result.rateLimitResetAt == null ? null : fmtDateTime(result.rateLimitResetAt.toString()),
                tagFilters(prs),
                rows);
    }

    /** The tags in use with their PR counts: in the config's category order, then any others alphabetically. */
    private List<ReportModel.TagFilter> tagFilters(List<PrState> prs) {
        Map<String, Integer> counts = new TreeMap<>();
        for (PrState s : prs) s.tags.forEach(t -> counts.merge(t, 1, Integer::sum));
        List<ReportModel.TagFilter> filters = new ArrayList<>();
        for (String t : inConfigOrder(counts.keySet())) {
            filters.add(new ReportModel.TagFilter(t, categoryOf(t), counts.get(t)));
        }
        return filters;
    }

    private ReportModel.Row row(PrState s, Scanner.Result result) {
        PrFacts f = s.facts == null ? new PrFacts() : s.facts;
        List<ReportModel.Chip> tags = new ArrayList<>();
        for (String t : inConfigOrder(s.tags)) {
            Integer files = f.filesPerTag.get(t);
            tags.add(chip(t, files == null ? null : plural(files, "file")));
        }
        return new ReportModel.Row(
                s.number,
                s.htmlUrl,
                s.title,
                false,
                s.draft,
                result.stale.contains(s.number) ? fmtDate(s.updatedAt) : null,
                String.join(" ", s.tags),
                search(s.number, s.title, s.author, f.ticket),
                author(s.author, f, result),
                ticket(f),
                dateCell(s.createdAt),
                dateCell(s.updatedAt),
                f.changedFiles,
                tags,
                history(s));
    }

    private ReportModel.Row pendingRow(JsonObject item, Scanner.Result result) {
        int number = Json.integer(item, "number", -1);
        String title = nz(Json.str(item, "title"));
        String login = nz(Json.str(Json.obj(item, "user"), "login"));
        int open = result.openPrsByAuthor.getOrDefault(login, 0);
        return new ReportModel.Row(
                number,
                Json.str(item, "html_url"),
                title,
                true,
                Json.bool(item, "draft"),
                null,
                "",
                search(number, title, login, null),
                new ReportModel.Author(login, false, plural(open, "open PR")),
                null,
                dateCell(Json.str(item, "created_at")),
                dateCell(Json.str(item, "updated_at")),
                null,
                List.of(),
                null);
    }

    /** Such as "first time" badge + "0 commits · 1 open PR", or "321 commits · 3 open PRs · member". */
    private static ReportModel.Author author(String login, PrFacts f, Scanner.Result result) {
        List<String> parts = new ArrayList<>();
        if (f.authorPriorCommits != null) parts.add(plural(f.authorPriorCommits, "commit"));
        parts.add(plural(result.openPrsByAuthor.getOrDefault(login, 0), "open PR"));
        if (f.authorAssociation != null && !f.authorAssociation.startsWith("FIRST_TIME")) {
            parts.add(f.authorAssociation.toLowerCase(Locale.ROOT).replace('_', ' '));
        }
        return new ReportModel.Author(login, Boolean.TRUE.equals(f.firstTimeContributor), String.join(" · ", parts));
    }

    private ReportModel.Ticket ticket(PrFacts f) {
        if (f.ticket == null) return null;
        String statusClass = Boolean.TRUE.equals(f.ticketApproved) ? "ok"
                : Boolean.FALSE.equals(f.ticketFound) ? "bad" : "warn";
        return new ReportModel.Ticket(f.ticket, config.jira.browseUrl(f.ticket), f.jiraSummary, f.jiraStatus,
                statusClass);
    }

    private ReportModel.History history(PrState s) {
        List<ReportModel.HistoryItem> items = new ArrayList<>();
        for (PrState.HistoryEntry h : s.history) {
            boolean noDelta = h.added.isEmpty() && h.removed.isEmpty();
            boolean firstScan = "first scan".equals(h.reason);
            List<ReportModel.Chip> initial = noDelta && firstScan
                    ? h.tags.stream().map(t -> chip(t, null)).toList()
                    : List.of();
            items.add(new ReportModel.HistoryItem(fmtDate(h.prUpdatedAt), fmtDateTime(h.scannedAt), h.reason,
                    h.added, h.removed, noDelta && !firstScan, initial));
        }
        return new ReportModel.History(plural(items.size(), "change"), fmtDate(s.createdAt), items);
    }

    private ReportModel.Chip chip(String tag, String title) {
        return new ReportModel.Chip(tag, categoryOf(tag), title);
    }

    private ReportModel.DateCell dateCell(String iso) {
        long sortKey = iso == null ? 0 : Instant.parse(iso).getEpochSecond();
        return new ReportModel.DateCell(sortKey, fmtDate(iso), fmtDateTime(iso), age(iso));
    }

    /** Tags in the order of the config's tag categories (problems first), unknown tags last, alphabetically. */
    private List<String> inConfigOrder(Iterable<String> tags) {
        List<String> order = new ArrayList<>(tagCategory.keySet());
        List<String> sorted = new ArrayList<>();
        tags.forEach(sorted::add);
        sorted.sort(Comparator.comparingInt((String t) -> order.contains(t) ? order.indexOf(t) : order.size())
                .thenComparing(Comparator.naturalOrder()));
        return sorted;
    }

    private String categoryOf(String tag) {
        return tagCategory.getOrDefault(tag, "other");
    }

    private static String search(int number, String title, String author, String ticket) {
        return (number + " " + nz(title) + " " + nz(author) + " " + nz(ticket)).toLowerCase(Locale.ROOT);
    }

    private String age(String iso) {
        if (iso == null) return "";
        long days = Duration.between(Instant.parse(iso), now).toDays();
        if (days < 1) return "today";
        if (days < 60) return days + "d ago";
        if (days < 730) return (days / 30) + "mo ago";
        return (days / 365) + "y ago";
    }

    static String fmtDate(String iso) {
        return iso == null || iso.length() < 10 ? "" : iso.substring(0, 10);
    }

    static String fmtDateTime(String iso) {
        return iso == null || iso.length() < 16 ? nz(iso) : iso.substring(0, 10) + " " + iso.substring(11, 16);
    }

    static String plural(int n, String word) {
        return n + " " + word + (n == 1 ? "" : "s");
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
