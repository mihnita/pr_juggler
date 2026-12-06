package prjuggler.checks;

import prjuggler.config.Config;
import prjuggler.gitlog.AuthorIndex;
import prjuggler.jira.TicketInfo;
import prjuggler.model.Snapshot;

import java.util.function.Function;

/**
 * Everything a check may look at.
 *
 * @param authors the git history index, or null when no git log was given
 * @param tickets looks up a Jira ticket by key
 */
public record CheckContext(Snapshot pr, Config config, AuthorIndex authors, Function<String, TicketInfo> tickets) {}
