package prjuggler.checks;

import prjuggler.model.Classification;

/**
 * Did the author sign the CLA? The CLA bot (cla-assistant) reports it as a commit status
 * on the PR's head commit; anything but "success" means not (yet) signed.
 */
public final class ClaCheck implements Check {
    @Override
    public void apply(CheckContext ctx, Classification out) {
        if (ctx.pr().status() == null) {
            out.facts().claState = "unknown";
            return;
        }
        String state = ctx.pr().statusState(ctx.config().cla.statusContext);
        out.facts().claState = state == null ? "missing" : state;
        if (!"success".equals(state)) {
            out.tag(ctx.config().cla.tag);
        }
    }
}
