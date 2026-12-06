package prjuggler.checks;

import prjuggler.config.Config;
import prjuggler.model.Classification;

import java.util.List;
import java.util.Locale;

/**
 * Was the PR template preserved? First version, to be polished: counts how many of the
 * configured template markers (such as "#### Checklist") the description still contains.
 */
public final class TemplateCheck implements Check {
    @Override
    public void apply(CheckContext ctx, Classification out) {
        Config.Template cfg = ctx.config().template;
        int found = countMarkers(ctx.pr().body(), cfg.markers);
        out.facts().templateMarkersFound = found;
        out.facts().templateMarkersTotal = cfg.markers.size();
        if (found < Math.min(cfg.minMatches, cfg.markers.size()) || ctx.pr().body().isBlank()) {
            out.tag(cfg.tag);
        }
    }

    static int countMarkers(String body, List<String> markers) {
        String text = body.toLowerCase(Locale.ROOT);
        int found = 0;
        for (String marker : markers) {
            if (text.contains(marker.toLowerCase(Locale.ROOT))) found++;
        }
        return found;
    }
}
