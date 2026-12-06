package prjuggler.checks;

import prjuggler.config.Config;
import prjuggler.jira.TicketInfo;
import prjuggler.model.Classification;
import prjuggler.model.PrFacts;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds the Jira ticket (title first, then description) and checks that it exists
 * and is approved.
 */
public final class TicketCheck implements Check {
    @Override
    public void apply(CheckContext ctx, Classification out) {
        Config cfg = ctx.config();
        Pattern ticketPattern = Pattern.compile(cfg.ticket.pattern);
        List<String> inTitle = findTickets(ctx.pr().title(), ticketPattern, List.of());
        List<String> inBody = findTickets(ctx.pr().body(), ticketPattern, cfg.ticket.ignoreLinePatterns);

        PrFacts facts = out.facts();
        Set<String> all = new LinkedHashSet<>(inTitle);
        all.addAll(inBody);
        facts.ticketsMentioned = new ArrayList<>(all);

        if (all.isEmpty()) {
            out.tag(cfg.ticket.noTicketTag);
            return;
        }
        facts.ticket = inTitle.isEmpty() ? inBody.get(0) : inTitle.get(0);
        facts.ticketSource = inTitle.isEmpty() ? "description" : "title";

        TicketInfo info = ctx.tickets().apply(facts.ticket);
        if (!info.known()) {
            return; // can't tell; don't guess
        }
        facts.ticketFound = info.found();
        facts.jiraStatus = info.displayStatus();
        facts.jiraSummary = info.summary();
        if (!info.found()) {
            out.tag(cfg.ticket.notFoundTag);
            return;
        }
        facts.ticketApproved = isApproved(info.status(), cfg.jira.approvedStatuses);
        if (!facts.ticketApproved) {
            out.tag(cfg.ticket.notApprovedTag);
        }
    }

    /** All the distinct ticket keys in the text, in order, skipping the lines matching an ignore pattern. */
    static List<String> findTickets(String text, Pattern ticketPattern, List<String> ignoreLinePatterns) {
        List<Pattern> ignore = ignoreLinePatterns.stream().map(Pattern::compile).toList();
        Set<String> found = new LinkedHashSet<>();
        for (String line : text.split("\\R")) {
            if (ignore.stream().anyMatch(p -> p.matcher(line).find())) continue;
            Matcher m = ticketPattern.matcher(line);
            while (m.find()) found.add(m.group());
        }
        return new ArrayList<>(found);
    }

    static boolean isApproved(String status, List<String> approvedStatuses) {
        return status != null && approvedStatuses.stream().anyMatch(s -> s.equalsIgnoreCase(status));
    }
}
