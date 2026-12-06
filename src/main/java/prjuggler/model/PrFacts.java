package prjuggler.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The information the checks found about a PR, besides the tags.
 * Stored as-is in the cache (pr/NNNN.json) and shown in the report.
 */
public final class PrFacts {
    // Author
    public String authorLogin;
    public String authorAssociation;
    /** Commits by this author in the git log; null when no git log was given. */
    public Integer authorPriorCommits;
    public Boolean firstTimeContributor;
    /** The emails / names used to find the author in the git log. */
    public List<String> authorIdentities = new ArrayList<>();

    // Ticket
    public String ticket;
    /** "title" or "description". */
    public String ticketSource;
    public List<String> ticketsMentioned = new ArrayList<>();
    /** The Jira status; null when unknown (offline, or Jira unreachable). */
    public String jiraStatus;
    public String jiraSummary;
    public Boolean ticketFound;
    public Boolean ticketApproved;

    // Description
    public int templateMarkersFound;
    public int templateMarkersTotal;
    public boolean aiSlop;

    // CLA: the commit status state (success, failure, pending...), "missing", or "unknown" if not fetched.
    public String claState;

    // Changes
    public int changedFiles;
    public int prCommits;
    /** For each file tag, how many files gave it. */
    public Map<String, Integer> filesPerTag = new LinkedHashMap<>();
}
