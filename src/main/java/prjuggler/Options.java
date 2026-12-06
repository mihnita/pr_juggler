package prjuggler;

import java.nio.file.Path;

/** The command line options. */
public record Options(
        String owner,
        String repo,
        Path gitLog,
        Path config,
        Path cacheDir,
        Path report,
        boolean offline,
        boolean reclassify,
        int maxFetch,
        boolean verbose) {

    public static final String USAGE = """
            Usage: pr-juggler <owner/repo> [options]

            Inspects and classifies the open pull requests of a GitHub project,
            and writes an HTML report.

            Options:
              --git-log FILE    output of `git log --format=medium` (or short) of the project,
                                used to count each author's previous commits
              --config FILE     classification rules (default: config/icu.json)
              --cache-dir DIR   cache folder (default: .cache)
              --report FILE     HTML report (default: reports/<owner>_<repo>.html)
              --offline         no network: classify from the cached data only
              --reclassify      classify every PR again, even if nothing changed
              --max-fetch N     download at most N changed PRs in this run
              --verbose         more logging
              --help            this help

            Authentication: uses the GITHUB_TOKEN environment variable, or else
            `gh auth token`, or else no authentication (60 GitHub calls an hour).
            """;

    /** Parses the arguments; throws IllegalArgumentException with a message on bad input. */
    public static Options parse(String... args) {
        String repoArg = null;
        Path gitLog = null;
        Path config = Path.of("config", "icu.json");
        Path cacheDir = Path.of(".cache");
        Path report = null;
        boolean offline = false;
        boolean reclassify = false;
        int maxFetch = -1;
        boolean verbose = false;

        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            switch (a) {
                case "--git-log" -> gitLog = Path.of(value(args, ++i, a));
                case "--config" -> config = Path.of(value(args, ++i, a));
                case "--cache-dir" -> cacheDir = Path.of(value(args, ++i, a));
                case "--report" -> report = Path.of(value(args, ++i, a));
                case "--offline" -> offline = true;
                case "--reclassify" -> reclassify = true;
                case "--verbose", "-v" -> verbose = true;
                case "--max-fetch" -> {
                    String v = value(args, ++i, a);
                    try {
                        maxFetch = Integer.parseInt(v);
                    } catch (NumberFormatException e) {
                        throw new IllegalArgumentException("--max-fetch needs a number, not " + v);
                    }
                }
                default -> {
                    if (a.startsWith("-")) throw new IllegalArgumentException("Unknown option " + a);
                    if (repoArg != null) throw new IllegalArgumentException("Only one repository, please: " + a);
                    repoArg = a;
                }
            }
        }
        if (repoArg == null) {
            throw new IllegalArgumentException("Missing the repository (owner/repo), for example unicode-org/icu");
        }
        String[] parts = repoArg.split("/");
        if (parts.length != 2 || parts[0].isBlank() || parts[1].isBlank()
                || !repoArg.matches("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")) {
            throw new IllegalArgumentException("The repository must look like owner/repo, not " + repoArg);
        }
        if (report == null) {
            report = Path.of("reports", parts[0] + "_" + parts[1] + ".html");
        }
        return new Options(parts[0], parts[1], gitLog, config, cacheDir, report, offline, reclassify, maxFetch,
                verbose);
    }

    private static String value(String[] args, int i, String option) {
        if (i >= args.length) throw new IllegalArgumentException(option + " needs a value");
        return args[i];
    }
}
