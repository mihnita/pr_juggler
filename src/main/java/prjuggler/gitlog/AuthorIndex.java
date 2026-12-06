package prjuggler.gitlog;

import java.util.BitSet;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Counts the commits of an author in the git history.
 *
 * <p>GitHub knows people by login while git knows them by name and email, so an author is
 * looked up by any of: the emails and names used in the PR's commits, and the GitHub login
 * (through {@code [id+]login@users.noreply.github.com} emails, or a git name equal to the login).
 * A commit that matches several of these counts once. Merge commits are not counted.
 */
public final class AuthorIndex {
    private static final Pattern NOREPLY =
            Pattern.compile("^(?:\\d+\\+)?([^@+]+)@users\\.noreply\\.github\\.com$", Pattern.CASE_INSENSITIVE);

    private final Map<String, BitSet> byEmail = new HashMap<>();
    private final Map<String, BitSet> byName = new HashMap<>();
    private final Map<String, BitSet> byLogin = new HashMap<>();
    private final int commitCount;

    public AuthorIndex(List<GitLogParser.LogCommit> commits) {
        int i = 0;
        for (GitLogParser.LogCommit c : commits) {
            if (c.merge()) continue;
            add(byEmail, normalizeEmail(c.authorEmail()), i);
            add(byName, normalizeName(c.authorName()), i);
            add(byLogin, noreplyLogin(c.authorEmail()), i);
            i++;
        }
        commitCount = i;
    }

    /** The number of (non-merge) commits indexed. */
    public int size() {
        return commitCount;
    }

    /** Counts the commits matching any of the given emails, names or GitHub login. */
    public int countCommits(Collection<String> emails, Collection<String> names, String login) {
        BitSet all = new BitSet();
        for (String e : emails) or(all, byEmail.get(normalizeEmail(e)));
        for (String n : names) or(all, byName.get(normalizeName(n)));
        if (login != null) {
            String l = login.toLowerCase(Locale.ROOT);
            or(all, byLogin.get(l));
            or(all, byName.get(l));
        }
        return all.cardinality();
    }

    /** The GitHub login in a GitHub noreply email, or null. */
    public static String noreplyLogin(String email) {
        if (email == null) return null;
        Matcher m = NOREPLY.matcher(email.trim());
        return m.matches() ? m.group(1).toLowerCase(Locale.ROOT) : null;
    }

    static String normalizeEmail(String email) {
        if (email == null) return null;
        String e = email.trim().toLowerCase(Locale.ROOT);
        return e.isEmpty() ? null : e;
    }

    static String normalizeName(String name) {
        if (name == null) return null;
        String n = name.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
        return n.isEmpty() ? null : n;
    }

    private static void add(Map<String, BitSet> map, String key, int index) {
        if (key != null) map.computeIfAbsent(key, k -> new BitSet()).set(index);
    }

    private static void or(BitSet target, BitSet source) {
        if (source != null) target.or(source);
    }
}
