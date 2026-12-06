package prjuggler.checks;

import prjuggler.model.Classification;

import java.util.List;

/** Runs all the checks on a PR. */
public final class Classifier {
    private final List<Check> checks;

    public Classifier(List<Check> checks) {
        this.checks = List.copyOf(checks);
    }

    /** The standard set of checks. */
    public static Classifier standard() {
        return new Classifier(List.of(
                new AuthorCheck(),
                new TitleCheck(),
                new TemplateCheck(),
                new TicketCheck(),
                new AiSlopCheck(),
                new ClaCheck(),
                new FileRulesCheck(),
                new DraftCheck()));
    }

    public Classification classify(CheckContext ctx) {
        Classification out = new Classification();
        for (Check check : checks) {
            check.apply(ctx, out);
        }
        return out;
    }
}
