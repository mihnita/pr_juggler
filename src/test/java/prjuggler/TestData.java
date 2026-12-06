package prjuggler;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import prjuggler.checks.CheckContext;
import prjuggler.config.Config;
import prjuggler.gitlog.AuthorIndex;
import prjuggler.jira.TicketInfo;
import prjuggler.model.Snapshot;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;
import java.util.function.Function;

/** Builds GitHub-shaped JSON for tests. */
public final class TestData {
    private TestData() {}

    private static Config icuConfig;

    /** The real config/icu.json (tests run with the project folder as working directory). */
    public static Config icuConfig() {
        if (icuConfig == null) {
            try {
                icuConfig = Config.load(Path.of("config", "icu.json"));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return icuConfig;
    }

    public static String template() {
        try (InputStream in = TestData.class.getResourceAsStream("/pr_template.md")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The template as a careful contributor fills it in. */
    public static String filledTemplate(String ticket) {
        return template().replace("ICU-NNNNN\n", ticket + "\n").replace("- [ ] Required", "- [x] Required");
    }

    public static PullBuilder pull(int number) {
        return new PullBuilder(number);
    }

    public static final class PullBuilder {
        private final JsonObject o = new JsonObject();
        private final JsonArray files = new JsonArray();
        private final JsonArray commits = new JsonArray();
        private JsonObject status;

        PullBuilder(int number) {
            o.addProperty("number", number);
            o.addProperty("html_url", "https://github.com/unicode-org/icu/pull/" + number);
            o.addProperty("state", "open");
            o.addProperty("draft", false);
            o.addProperty("created_at", "2026-11-12T08:00:00Z");
            o.addProperty("updated_at", "2026-11-15T10:22:03Z");
            o.addProperty("author_association", "CONTRIBUTOR");
            title("ICU-23000 Fix something");
            body(filledTemplate("ICU-23000"));
            author("alice");
            JsonObject head = new JsonObject();
            head.addProperty("sha", "sha" + number);
            o.add("head", head);
        }

        public PullBuilder title(String t) { o.addProperty("title", t); return this; }
        public PullBuilder body(String b) { o.addProperty("body", b); return this; }
        public PullBuilder updatedAt(String t) { o.addProperty("updated_at", t); return this; }
        public PullBuilder draft(boolean d) { o.addProperty("draft", d); return this; }
        public PullBuilder association(String a) { o.addProperty("author_association", a); return this; }

        public PullBuilder author(String login) {
            JsonObject user = new JsonObject();
            user.addProperty("login", login);
            o.add("user", user);
            return this;
        }

        public PullBuilder file(String path) {
            JsonObject f = new JsonObject();
            f.addProperty("filename", path);
            f.addProperty("status", "modified");
            files.add(f);
            return this;
        }

        public PullBuilder commit(String name, String email, String login) {
            JsonObject gitAuthor = new JsonObject();
            gitAuthor.addProperty("name", name);
            gitAuthor.addProperty("email", email);
            JsonObject inner = new JsonObject();
            inner.add("author", gitAuthor);
            JsonObject c = new JsonObject();
            c.add("commit", inner);
            if (login != null) {
                JsonObject a = new JsonObject();
                a.addProperty("login", login);
                c.add("author", a);
            }
            commits.add(c);
            return this;
        }

        public PullBuilder cla(String state) {
            status = new JsonObject();
            JsonArray statuses = new JsonArray();
            if (state != null) {
                JsonObject s = new JsonObject();
                s.addProperty("context", "license/cla");
                s.addProperty("state", state);
                statuses.add(s);
            }
            JsonObject other = new JsonObject();
            other.addProperty("context", "jira-ticket");
            other.addProperty("state", "success");
            statuses.add(other);
            status.add("statuses", statuses);
            return this;
        }

        public JsonObject json() { return o; }
        public JsonArray files() { return files; }
        public JsonArray commits() { return commits; }
        public JsonObject status() { return status; }

        public Snapshot snapshot() {
            return new Snapshot("snap", o, files, commits, status);
        }
    }

    public static CheckContext context(Snapshot s, AuthorIndex authors, Map<String, TicketInfo> tickets) {
        Function<String, TicketInfo> lookup = k -> tickets.getOrDefault(k, TicketInfo.unknown(k));
        return new CheckContext(s, icuConfig(), authors, lookup);
    }

    public static CheckContext context(Snapshot s) {
        return context(s, null, Map.of());
    }
}
