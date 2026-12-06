package prjuggler.gitlog;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the output of {@code git log --format=medium} or {@code git log --format=short}
 * (also {@code full} and {@code fuller}): every format starts each commit with a
 * {@code commit <sha>} line followed by unindented headers, and indents the message.
 */
public final class GitLogParser {
    private static final Pattern COMMIT = Pattern.compile("^commit ([0-9a-fA-F]{7,64})\\b.*");
    private static final Pattern AUTHOR = Pattern.compile("^Author:\\s*(.*?)\\s*(?:<([^>]*)>)?\\s*$");

    /** One commit of the log: its author, and whether it is a merge commit. */
    public record LogCommit(String sha, String authorName, String authorEmail, boolean merge) {}

    private GitLogParser() {}

    public static List<LogCommit> parse(Path file) throws IOException {
        try (BufferedReader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            return parse(r);
        }
    }

    public static List<LogCommit> parse(Reader reader) throws IOException {
        BufferedReader r = reader instanceof BufferedReader br ? br : new BufferedReader(reader);
        List<LogCommit> commits = new ArrayList<>();
        String sha = null;
        String name = null;
        String email = null;
        boolean merge = false;
        boolean inHeaders = false;
        String line;
        while ((line = r.readLine()) != null) {
            Matcher m = COMMIT.matcher(line);
            if (m.matches()) {
                if (sha != null) commits.add(new LogCommit(sha, name, email, merge));
                sha = m.group(1);
                name = null;
                email = null;
                merge = false;
                inHeaders = true;
                continue;
            }
            if (!inHeaders) continue;
            if (line.isEmpty()) {
                inHeaders = false; // the message follows
            } else if (line.startsWith("Merge:")) {
                merge = true;
            } else {
                Matcher a = AUTHOR.matcher(line);
                if (a.matches()) {
                    name = a.group(1).isEmpty() ? null : a.group(1);
                    email = a.group(2);
                }
            }
        }
        if (sha != null) commits.add(new LogCommit(sha, name, email, merge));
        return commits;
    }
}
