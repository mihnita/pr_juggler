package prjuggler;

import prjuggler.cache.CacheStore;
import prjuggler.checks.Classifier;
import prjuggler.config.Config;
import prjuggler.github.GitHubClient;
import prjuggler.github.TokenResolver;
import prjuggler.gitlog.AuthorIndex;
import prjuggler.gitlog.GitLogParser;
import prjuggler.jira.JiraClient;
import prjuggler.jira.TicketService;
import prjuggler.report.HtmlReport;
import prjuggler.util.Hashing;
import prjuggler.util.Log;

import java.io.IOException;
import java.nio.file.Files;
import java.time.Clock;
import java.time.Duration;
import java.util.Arrays;

/** Command line entry point. */
public final class Main {
    private Main() {}

    public static void main(String[] args) {
        if (args.length == 0 || Arrays.asList(args).contains("--help") || Arrays.asList(args).contains("-h")) {
            System.out.print(Options.USAGE);
            System.exit(args.length == 0 ? 2 : 0);
        }
        Options options;
        try {
            options = Options.parse(args);
        } catch (IllegalArgumentException e) {
            System.err.println(e.getMessage());
            System.err.println("Run with --help for the options.");
            System.exit(2);
            return;
        }
        try {
            run(options);
        } catch (IOException | RuntimeException e) {
            System.err.println("ERROR: " + e.getMessage());
            if (options.verbose()) e.printStackTrace();
            System.exit(1);
        }
    }

    static void run(Options o) throws IOException {
        Log.setVerbose(o.verbose());
        Clock clock = Clock.systemUTC();

        if (!Files.isRegularFile(o.config())) {
            throw new IOException("Config file not found: " + o.config());
        }
        Config config = Config.load(o.config());

        AuthorIndex authors = null;
        String gitLogHash = "no git log";
        if (o.gitLog() != null) {
            if (!Files.isRegularFile(o.gitLog())) {
                throw new IOException("Git log file not found: " + o.gitLog());
            }
            authors = new AuthorIndex(GitLogParser.parse(o.gitLog()));
            gitLogHash = Hashing.sha256(o.gitLog());
            Log.info("Git log: %d commits (merges excluded) in %s", authors.size(), o.gitLog());
        } else {
            Log.info("No git log given: first-time contributors come from GitHub's author_association.");
        }
        String inputsHash = Hashing.sha256(Hashing.sha256(o.config()), gitLogHash);

        GitHubClient github = null;
        if (!o.offline()) {
            var token = TokenResolver.resolve();
            Log.info("GitHub: %s", token.map(t -> "authenticated (token from " + t.source() + ")")
                    .orElse("not authenticated (60 calls an hour)"));
            github = new GitHubClient(token.map(TokenResolver.Token::value).orElse(null));
        } else {
            Log.info("Offline: using cached data only.");
        }

        CacheStore cache = new CacheStore(o.cacheDir(), o.owner(), o.repo());
        TicketService tickets = new TicketService(
                o.offline() || config.jira.baseUrl == null ? null : new JiraClient(config.jira.baseUrl),
                cache, Duration.ofHours(config.jira.cacheTtlHours), clock);

        Scanner scanner = new Scanner(o.owner(), o.repo(), github, cache, tickets, Classifier.standard(), config,
                authors, inputsHash, o.reclassify(), o.maxFetch(), clock);
        Scanner.Result result = scanner.run();

        new HtmlReport(o.owner() + "/" + o.repo(), config, clock.instant()).write(o.report(), result);

        Log.info("Done: %d open PRs, %d downloaded, %d classified again, %d not downloaded yet, %d outdated, "
                        + "%d closed since last run%s.",
                result.openCount, result.fetched, result.reclassified, result.pending.size(), result.stale.size(),
                result.closedThisRun.size(), result.failed > 0 ? ", " + result.failed + " failed" : "");
        if (github != null) {
            Log.info("GitHub calls: %d made, %d left in this window.", github.callCount(), github.remainingCalls());
        }
        Log.info("Report: %s", o.report().toAbsolutePath());
    }
}
