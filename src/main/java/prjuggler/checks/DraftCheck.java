package prjuggler.checks;

import prjuggler.model.Classification;

/** Tags draft PRs. */
public final class DraftCheck implements Check {
    @Override
    public void apply(CheckContext ctx, Classification out) {
        if (ctx.pr().draft()) {
            out.tag(ctx.config().draft.tag);
        }
    }
}
