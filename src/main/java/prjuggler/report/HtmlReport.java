package prjuggler.report;

import com.google.gson.JsonObject;
import prjuggler.Scanner;
import prjuggler.cache.PrState;
import prjuggler.config.Config;
import prjuggler.model.PrFacts;
import prjuggler.util.Json;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Writes an HTML page: a filterable, sortable table of the open PRs.
 * The page's style sheet and script are resources ({@code /report/*}), copied next to the page.
 */
public final class HtmlReport {
    /** The files the page links to: resources copied next to it, under the same names. */
    static final List<String> ASSETS = List.of("report.css", "report.js");
    private static final String ASSET_DIR = "/report/";

    private final String repoName;
    private final Config config;
    private final Instant now;
    private final Map<String, String> tagCategory = new LinkedHashMap<>();

    public HtmlReport(String repoName, Config config, Instant now) {
        this.repoName = repoName;
        this.config = config;
        this.now = now;
        config.tagCategoryMap().forEach((cat, tags) -> tags.forEach(t -> tagCategory.put(t, cat)));
    }

    /** Writes the page, and its style sheet and script in the same folder. */
    public void write(Path file, Scanner.Result result) throws IOException {
        Path parent = file.toAbsolutePath().getParent();
        Files.createDirectories(parent);
        for (String asset : ASSETS) {
            try (InputStream in = HtmlReport.class.getResourceAsStream(ASSET_DIR + asset)) {
                if (in == null) {
                    throw new IOException("Missing resource " + ASSET_DIR + asset);
                }
                Files.copy(in, parent.resolve(asset), StandardCopyOption.REPLACE_EXISTING);
            }
        }
        Files.writeString(file, render(result), StandardCharsets.UTF_8);
    }

    public String render(Scanner.Result result) {
        List<PrState> prs = new ArrayList<>(result.classified);
        prs.sort(Comparator.comparingInt((PrState s) -> s.number).reversed());

        StringBuilder sb = new StringBuilder(64 * 1024);
        sb.append("<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n<meta charset=\"utf-8\">\n")
          .append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n")
          .append("<title>").append(esc(repoName)).append(" · open PRs</title>\n")
          .append("<link rel=\"stylesheet\" href=\"report.css\">\n")
          .append("<script src=\"report.js\" defer></script>\n")
          .append("</head>\n<body>\n");

        sb.append("<header><h1>").append(esc(repoName)).append(" <span>open pull requests</span></h1>\n");
        sb.append("<p class=\"meta\">Generated ").append(esc(fmtDateTime(now.toString())))
          .append(" UTC · ").append(result.openCount).append(" open · ")
          .append(prs.size()).append(" classified");
        if (!result.pending.isEmpty()) {
            sb.append(" · <b>").append(result.pending.size()).append(" not downloaded yet</b>");
        }
        if (!result.stale.isEmpty()) {
            sb.append(" · <b>").append(result.stale.size()).append(" with newer changes not downloaded yet</b>");
        }
        if (result.rateLimited) {
            sb.append(" · stopped by the GitHub rate limit");
            if (result.rateLimitResetAt != null) {
                sb.append(" (resets ").append(esc(fmtDateTime(result.rateLimitResetAt.toString()))).append(" UTC)");
            }
        }
        sb.append("</p></header>\n");

        renderControls(sb, prs);

        sb.append("<table id=\"prs\">\n<thead><tr>")
          .append("<th data-type=\"num\">PR</th>")
          .append("<th>Title</th>")
          .append("<th>Author</th>")
          .append("<th>Ticket</th>")
          .append("<th data-type=\"num\">Created</th>")
          .append("<th data-type=\"num\">Updated</th>")
          .append("<th data-type=\"num\">Files</th>")
          .append("<th class=\"nosort\">Tags</th>")
          .append("<th data-type=\"num\">History</th>")
          .append("</tr></thead>\n<tbody>\n");
        for (PrState s : prs) {
            renderRow(sb, s, result);
        }
        for (JsonObject item : result.pending) {
            renderPendingRow(sb, item, result);
        }
        sb.append("</tbody>\n</table>\n<p id=\"empty\" hidden>No PR matches the filter.</p>\n");
        sb.append("</body>\n</html>\n");
        return sb.toString();
    }

    private void renderControls(StringBuilder sb, List<PrState> prs) {
        Map<String, Integer> counts = new TreeMap<>();
        for (PrState s : prs) s.tags.forEach(t -> counts.merge(t, 1, Integer::sum));

        // Tags in the config's category order, then any others alphabetically.
        List<String> ordered = new ArrayList<>();
        tagCategory.keySet().stream().filter(counts::containsKey).forEach(ordered::add);
        counts.keySet().stream().filter(t -> !ordered.contains(t)).forEach(ordered::add);

        sb.append("<section class=\"controls\">\n")
          .append("<input id=\"q\" type=\"search\" placeholder=\"Filter by number, title, author, ticket…\">\n")
          .append("<span id=\"shown\"></span>")
          .append("<button id=\"reset\" type=\"button\">Clear filters</button>\n")
          .append("<div class=\"tagbar\" title=\"Click a tag: show only PRs with it; again: hide PRs with it; again: off\">");
        for (String t : ordered) {
            sb.append("<button type=\"button\" class=\"chip filter ").append(esc(categoryOf(t)))
              .append("\" data-tag=\"").append(esc(t)).append("\">").append(esc(t))
              .append(" <b>").append(counts.get(t)).append("</b></button>");
        }
        sb.append("</div>\n</section>\n");
    }

    private void renderRow(StringBuilder sb, PrState s, Scanner.Result result) {
        PrFacts f = s.facts == null ? new PrFacts() : s.facts;
        String search = (s.number + " " + s.title + " " + s.author + " " + nz(f.ticket)).toLowerCase(Locale.ROOT);
        sb.append("<tr data-tags=\"").append(esc(String.join(" ", s.tags)))
          .append("\" data-search=\"").append(esc(search)).append("\">");

        // PR number
        sb.append("<td data-sort=\"").append(s.number).append("\"><a href=\"").append(esc(s.htmlUrl))
          .append("\">#").append(s.number).append("</a></td>");

        // Title
        sb.append("<td class=\"title\">");
        if (s.draft) sb.append("<span class=\"badge\">draft</span> ");
        sb.append(esc(s.title));
        if (result.stale.contains(s.number)) {
            sb.append(" <span class=\"badge warn\" title=\"The PR changed since; the tags are from the version of ")
              .append(esc(fmtDate(s.updatedAt))).append("\">outdated</span>");
        }
        sb.append("</td>");

        // Author
        int open = result.openPrsByAuthor.getOrDefault(s.author, 0);
        sb.append("<td class=\"author\"><a href=\"https://github.com/").append(esc(s.author)).append("\">")
          .append(esc(s.author)).append("</a><small>");
        if (Boolean.TRUE.equals(f.firstTimeContributor)) {
            sb.append("<span class=\"badge people\">first time</span> ");
        }
        if (f.authorPriorCommits != null) {
            sb.append(plural(f.authorPriorCommits, "commit")).append(" · ");
        }
        sb.append(plural(open, "open PR"));
        if (f.authorAssociation != null && !f.authorAssociation.startsWith("FIRST_TIME")) {
            sb.append(" · ").append(esc(f.authorAssociation.toLowerCase(Locale.ROOT).replace('_', ' ')));
        }
        sb.append("</small></td>");

        // Ticket
        sb.append("<td class=\"ticket\" data-sort=\"").append(esc(nz(f.ticket))).append("\">");
        if (f.ticket != null) {
            sb.append("<a href=\"").append(esc(config.jira.browseUrl(f.ticket))).append("\"");
            if (f.jiraSummary != null) sb.append(" title=\"").append(esc(f.jiraSummary)).append("\"");
            sb.append(">").append(esc(f.ticket)).append("</a>");
            if (f.jiraStatus != null) {
                String cls = Boolean.TRUE.equals(f.ticketApproved) ? "ok"
                        : Boolean.FALSE.equals(f.ticketFound) ? "bad" : "warn";
                sb.append("<small><span class=\"status ").append(cls).append("\">")
                  .append(esc(f.jiraStatus)).append("</span></small>");
            }
        } else {
            sb.append("<span class=\"none\">—</span>");
        }
        sb.append("</td>");

        // Dates
        appendDateCell(sb, s.createdAt);
        appendDateCell(sb, s.updatedAt);

        // Files
        sb.append("<td class=\"num\" data-sort=\"").append(f.changedFiles).append("\">")
          .append(f.changedFiles).append("</td>");

        // Tags
        sb.append("<td class=\"tags\">");
        for (String t : inConfigOrder(s.tags)) appendChip(sb, t, f.filesPerTag.get(t));
        sb.append("</td>");

        // History
        sb.append("<td class=\"history\" data-sort=\"").append(s.history.size()).append("\">");
        appendHistory(sb, s);
        sb.append("</td>");

        sb.append("</tr>\n");
    }

    private void renderPendingRow(StringBuilder sb, JsonObject item, Scanner.Result result) {
        int number = Json.integer(item, "number", -1);
        String title = nz(Json.str(item, "title"));
        String author = nz(Json.str(Json.obj(item, "user"), "login"));
        sb.append("<tr class=\"pending\" data-tags=\"\" data-search=\"")
          .append(esc((number + " " + title + " " + author).toLowerCase(Locale.ROOT))).append("\">")
          .append("<td data-sort=\"").append(number).append("\"><a href=\"").append(esc(Json.str(item, "html_url")))
          .append("\">#").append(number).append("</a></td>")
          .append("<td class=\"title\">").append(esc(title))
          .append(" <span class=\"badge warn\">not downloaded yet</span></td>")
          .append("<td class=\"author\"><a href=\"https://github.com/").append(esc(author)).append("\">")
          .append(esc(author)).append("</a><small>")
          .append(plural(result.openPrsByAuthor.getOrDefault(author, 0), "open PR")).append("</small></td>")
          .append("<td></td>");
        appendDateCell(sb, Json.str(item, "created_at"));
        appendDateCell(sb, Json.str(item, "updated_at"));
        sb.append("<td></td><td></td><td data-sort=\"0\"></td></tr>\n");
    }

    private void appendHistory(StringBuilder sb, PrState s) {
        sb.append("<details><summary>").append(plural(s.history.size(), "change")).append("</summary><ol>");
        sb.append("<li><time>").append(esc(fmtDate(s.createdAt))).append("</time> PR created</li>");
        for (PrState.HistoryEntry h : s.history) {
            sb.append("<li><time title=\"Scanned ").append(esc(fmtDateTime(h.scannedAt))).append("\">")
              .append(esc(fmtDate(h.prUpdatedAt))).append("</time> ").append(esc(h.reason));
            if (h.added.isEmpty() && h.removed.isEmpty()) {
                if (!"first scan".equals(h.reason)) sb.append(" <span class=\"none\">(same tags)</span>");
                else for (String t : h.tags) appendChip(sb, t, null);
            } else {
                for (String t : h.added) sb.append("<span class=\"delta add\">+").append(esc(t)).append("</span>");
                for (String t : h.removed) sb.append("<span class=\"delta del\">−").append(esc(t)).append("</span>");
            }
            sb.append("</li>");
        }
        sb.append("</ol></details>");
    }

    private void appendChip(StringBuilder sb, String tag, Integer fileCount) {
        sb.append("<span class=\"chip ").append(esc(categoryOf(tag))).append("\"");
        if (fileCount != null) sb.append(" title=\"").append(plural(fileCount, "file")).append("\"");
        sb.append(">").append(esc(tag)).append("</span>");
    }

    private void appendDateCell(StringBuilder sb, String iso) {
        long sortKey = iso == null ? 0 : Instant.parse(iso).getEpochSecond();
        sb.append("<td class=\"date\" data-sort=\"").append(sortKey).append("\" title=\"")
          .append(esc(fmtDateTime(iso))).append(" UTC\">").append(esc(fmtDate(iso)))
          .append("<small>").append(esc(age(iso))).append("</small></td>");
    }

    /** Tags in the order of the config's tag categories (problems first), unknown tags last. */
    private List<String> inConfigOrder(List<String> tags) {
        List<String> order = new ArrayList<>(tagCategory.keySet());
        List<String> sorted = new ArrayList<>(tags);
        sorted.sort(Comparator.comparingInt((String t) -> order.contains(t) ? order.indexOf(t) : order.size())
                .thenComparing(Comparator.naturalOrder()));
        return sorted;
    }

    private String categoryOf(String tag) {
        return tagCategory.getOrDefault(tag, "other");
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

    /** Escapes text for HTML element content and attribute values. */
    static String esc(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&' -> sb.append("&amp;");
                case '<' -> sb.append("&lt;");
                case '>' -> sb.append("&gt;");
                case '"' -> sb.append("&quot;");
                case '\'' -> sb.append("&#39;");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }
}
