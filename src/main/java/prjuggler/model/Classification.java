package prjuggler.model;

import java.util.SortedSet;
import java.util.TreeSet;

/** The result of running all the checks on one PR: tags plus facts. */
public final class Classification {
    private final SortedSet<String> tags = new TreeSet<>();
    private final PrFacts facts = new PrFacts();

    /** Adds a tag; null or blank tags (a rule switched off in the config) are ignored. */
    public void tag(String tag) {
        if (tag != null && !tag.isBlank()) {
            tags.add(tag);
        }
    }

    public SortedSet<String> tags() {
        return tags;
    }

    public PrFacts facts() {
        return facts;
    }
}
