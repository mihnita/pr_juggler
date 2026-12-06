package prjuggler.checks;

import prjuggler.config.Config;
import prjuggler.config.Config.FileRule;
import prjuggler.model.Classification;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Tags a PR from the paths of the files it changes, driven entirely by the
 * {@code fileRules} of the config (path prefixes, extensions, regexes, fallbacks).
 */
public final class FileRulesCheck implements Check {
    @Override
    public void apply(CheckContext ctx, Classification out) {
        out.facts().changedFiles = ctx.pr().changedFileCount();
        out.facts().prCommits = ctx.pr().commitCount();
        Map<String, Integer> counts = tagFiles(ctx.pr().filePaths(), ctx.config().fileRules);
        out.facts().filesPerTag = counts;
        counts.keySet().forEach(out::tag);
    }

    /**
     * Applies the rules to every path. Returns, for each tag given, the number of files that
     * gave it, in rule order. A fallback rule tags the files that no regular rule of its group
     * matched.
     */
    public static Map<String, Integer> tagFiles(List<String> paths, List<FileRule> rules) {
        Map<FileRule, Pattern> regexes = new LinkedHashMap<>();
        for (FileRule r : rules) {
            if (r.pathRegex != null) regexes.put(r, Pattern.compile(r.pathRegex));
        }
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String raw : paths) {
            String path = raw.replace('\\', '/');
            Set<String> groupsMatched = new HashSet<>();
            for (FileRule r : rules) {
                if (!r.fallback && matches(r, path, regexes.get(r))) {
                    counts.merge(r.tag, 1, Integer::sum);
                    if (r.group != null) groupsMatched.add(r.group);
                }
            }
            for (FileRule r : rules) {
                if (r.fallback && !groupsMatched.contains(r.group) && matches(r, path, regexes.get(r))) {
                    counts.merge(r.tag, 1, Integer::sum);
                }
            }
        }
        // Keep the rule order, which is more readable than the order the files came in.
        Map<String, Integer> ordered = new LinkedHashMap<>();
        for (FileRule r : rules) {
            if (counts.containsKey(r.tag)) ordered.put(r.tag, counts.get(r.tag));
        }
        return ordered;
    }

    static boolean matches(FileRule rule, String path, Pattern regex) {
        if (!rule.pathPrefixes.isEmpty() && rule.pathPrefixes.stream().noneMatch(path::startsWith)) {
            return false;
        }
        if (!rule.extensions.isEmpty()) {
            String lower = path.toLowerCase(Locale.ROOT);
            if (rule.extensions.stream().noneMatch(ext -> lower.endsWith(ext.toLowerCase(Locale.ROOT)))) {
                return false;
            }
        }
        return regex == null || regex.matcher(path).find();
    }
}
