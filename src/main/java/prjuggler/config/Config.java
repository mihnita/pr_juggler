package prjuggler.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import prjuggler.util.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The classification rules, loaded from a JSON file (see config/icu.json).
 * Field names match the JSON keys; unknown keys (such as "comment") are ignored.
 */
public final class Config {

    public static final class Title {
        public String pattern;
        public String tag = "bad_title";
    }

    public static final class Ticket {
        public String pattern;
        public List<String> ignoreLinePatterns = new ArrayList<>();
        public String noTicketTag = "no_ticket";
        public String notApprovedTag = "ticket_not_approved";
        public String notFoundTag = "ticket_not_found";
    }

    public static final class Jira {
        public String baseUrl;
        public List<String> approvedStatuses = new ArrayList<>();
        public int cacheTtlHours = 12;

        public String browseUrl(String key) {
            return baseUrl == null ? null : baseUrl.replaceAll("/+$", "") + "/browse/" + key;
        }
    }

    public static final class Template {
        public List<String> markers = new ArrayList<>();
        public int minMatches = 1;
        public String tag = "no_template";
    }

    public static final class Cla {
        public String statusContext = "license/cla";
        public String tag = "no_cla";
    }

    public static final class Author {
        public String firstTimeTag = "first_time_contributor";
        public List<String> firstTimeAssociations = new ArrayList<>();
    }

    public static final class TagOnly {
        public String tag;
    }

    /**
     * One file rule. A file matches when every condition that is given matches:
     * one of the path prefixes, one of the extensions (case-insensitive), the regex.
     * A fallback rule matches only the files that no other rule of its group matched.
     */
    public static final class FileRule {
        public String tag;
        public String group;
        public List<String> pathPrefixes = new ArrayList<>();
        public List<String> extensions = new ArrayList<>();
        public String pathRegex;
        public boolean fallback;
    }

    public Title title = new Title();
    public Ticket ticket = new Ticket();
    public Jira jira = new Jira();
    public Template template = new Template();
    public Cla cla = new Cla();
    public Author author = new Author();
    public TagOnly aiSlop = new TagOnly();
    public TagOnly draft = new TagOnly();
    public List<FileRule> fileRules = new ArrayList<>();
    public JsonObject tagCategories = new JsonObject();

    /** Category name to tags, for coloring the report. Non-array entries (comments) are skipped. */
    public Map<String, List<String>> tagCategoryMap() {
        Map<String, List<String>> result = new LinkedHashMap<>();
        if (tagCategories == null) return result;
        for (Map.Entry<String, JsonElement> e : tagCategories.entrySet()) {
            if (!e.getValue().isJsonArray()) continue;
            List<String> tags = new ArrayList<>();
            e.getValue().getAsJsonArray().forEach(t -> tags.add(t.getAsString()));
            result.put(e.getKey(), tags);
        }
        return result;
    }

    public static Config load(Path file) throws IOException {
        return parse(Files.readString(file, StandardCharsets.UTF_8));
    }

    public static Config parse(String json) {
        Config c = Json.GSON.fromJson(json, Config.class);
        c.validate();
        return c;
    }

    /** Fails early, with a clear message, on a broken config. */
    void validate() {
        require(title != null && title.pattern != null, "title.pattern is required");
        require(ticket != null && ticket.pattern != null, "ticket.pattern is required");
        compile("title.pattern", title.pattern);
        compile("ticket.pattern", ticket.pattern);
        for (String p : ticket.ignoreLinePatterns) compile("ticket.ignoreLinePatterns", p);
        for (FileRule r : fileRules) {
            require(r.tag != null && !r.tag.isBlank(), "every fileRules entry needs a tag");
            if (r.pathRegex != null) compile("fileRules[" + r.tag + "].pathRegex", r.pathRegex);
            require(!r.fallback || r.group != null, "fallback rule " + r.tag + " needs a group");
        }
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new IllegalArgumentException("Invalid config: " + message);
    }

    private static void compile(String what, String regex) {
        try {
            Pattern.compile(regex);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Invalid config: bad regex in " + what + ": " + e.getMessage(), e);
        }
    }
}
