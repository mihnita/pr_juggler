package prjuggler.checks;

import prjuggler.model.Classification;

/** Does the description look like AI slop? Placeholder: always says no, for now. */
public final class AiSlopCheck implements Check {
    @Override
    public void apply(CheckContext ctx, Classification out) {
        boolean slop = looksLikeAiSlop(ctx.pr().body());
        out.facts().aiSlop = slop;
        if (slop) {
            out.tag(ctx.config().aiSlop.tag);
        }
    }

    static boolean looksLikeAiSlop(String description) {
        return false; // TODO: implement a real heuristic
    }
}
