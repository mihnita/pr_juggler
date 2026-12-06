package prjuggler.checks;

import prjuggler.model.Classification;

import java.util.regex.Pattern;

/** The title must follow the naming guideline, for example "ICU-12345 Fix the thing". */
public final class TitleCheck implements Check {
    @Override
    public void apply(CheckContext ctx, Classification out) {
        if (!titleIsValid(ctx.pr().title(), ctx.config().title.pattern)) {
            out.tag(ctx.config().title.tag);
        }
    }

    static boolean titleIsValid(String title, String pattern) {
        return Pattern.compile(pattern).matcher(title.strip()).find();
    }
}
