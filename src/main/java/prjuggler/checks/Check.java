package prjuggler.checks;

import prjuggler.model.Classification;

/** One inspection of a PR. It adds tags and fills in facts. */
public interface Check {
    void apply(CheckContext ctx, Classification out);
}
