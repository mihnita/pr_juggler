package prjuggler.checks;

import prjuggler.config.Config;
import prjuggler.model.Classification;
import prjuggler.model.PrFacts;
import prjuggler.model.Snapshot;
import prjuggler.model.Snapshot.CommitAuthor;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Who is the author, and are they new to the project?
 *
 * <p>With a git log, the author's previous commits are counted there (0 means first time).
 * Without one, GitHub's author_association (FIRST_TIME_CONTRIBUTOR...) decides.
 * The author's number of open PRs depends on the other PRs, so the report computes it.
 */
public final class AuthorCheck implements Check {
    @Override
    public void apply(CheckContext ctx, Classification out) {
        Snapshot pr = ctx.pr();
        Config.Author cfg = ctx.config().author;
        PrFacts facts = out.facts();
        facts.authorLogin = pr.authorLogin();
        facts.authorAssociation = pr.authorAssociation();

        boolean firstTime;
        if (ctx.authors() != null) {
            Identities ids = identities(pr.authorLogin(), pr.commitAuthors());
            facts.authorIdentities = new ArrayList<>(ids.emails());
            facts.authorIdentities.addAll(ids.names());
            facts.authorPriorCommits = ctx.authors().countCommits(ids.emails(), ids.names(), pr.authorLogin());
            firstTime = facts.authorPriorCommits == 0;
        } else {
            firstTime = pr.authorAssociation() != null
                    && cfg.firstTimeAssociations.stream().anyMatch(a -> a.equalsIgnoreCase(pr.authorAssociation()));
        }
        facts.firstTimeContributor = firstTime;
        if (firstTime) {
            out.tag(cfg.firstTimeTag);
        }
    }

    /** The git emails and names that the PR author used. */
    record Identities(Set<String> emails, Set<String> names) {}

    /**
     * Uses the commits that GitHub linked to the PR author's login. If GitHub linked none of
     * them (an email not tied to the account), uses the commits not linked to anyone.
     */
    static Identities identities(String login, List<CommitAuthor> commits) {
        List<CommitAuthor> mine = commits.stream()
                .filter(c -> c.login() != null && c.login().equalsIgnoreCase(login))
                .toList();
        if (mine.isEmpty()) {
            mine = commits.stream().filter(c -> c.login() == null).toList();
        }
        Set<String> emails = new LinkedHashSet<>();
        Set<String> names = new LinkedHashSet<>();
        for (CommitAuthor c : mine) {
            if (c.email() != null && !c.email().isBlank()) emails.add(c.email());
            if (c.name() != null && !c.name().isBlank()) names.add(c.name());
        }
        return new Identities(emails, names);
    }
}
