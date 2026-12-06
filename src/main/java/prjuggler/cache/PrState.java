package prjuggler.cache;

import prjuggler.model.PrFacts;

import java.util.ArrayList;
import java.util.List;

/** What is stored in {@code pr/NNNN.json}: the PR's latest classification and its history. */
public final class PrState {

    /** One step of a PR's history: a new version of the PR, or a change of its tags. */
    public static final class HistoryEntry {
        /** When this tool saw the change (UTC, ISO-8601). */
        public String scannedAt;
        /** The PR's updated_at at that time. */
        public String prUpdatedAt;
        /** Why the PR was classified again, such as "PR updated" or "Jira status changed". */
        public String reason;
        /** The snapshot folder the tags were computed from. */
        public String snapshot;
        public List<String> tags = new ArrayList<>();
        public List<String> added = new ArrayList<>();
        public List<String> removed = new ArrayList<>();
        public String jiraStatus;
    }

    public int number;
    public String title;
    public String author;
    public String htmlUrl;
    public String createdAt;
    public String updatedAt;
    public String headSha;
    public boolean draft;
    /** False once the PR left the list of open PRs (merged or closed). */
    public boolean open = true;

    /** The snapshot folder of the latest classification. */
    public String snapshot;
    /** Hash of everything the classification depends on, except Jira: rules, git log, snapshot. */
    public String fingerprint;
    public String classifiedAt;

    public List<String> tags = new ArrayList<>();
    public PrFacts facts = new PrFacts();
    public List<HistoryEntry> history = new ArrayList<>();
}
