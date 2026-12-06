package prjuggler.report;

import freemarker.template.Configuration;
import freemarker.template.TemplateException;
import freemarker.template.TemplateExceptionHandler;
import prjuggler.Scanner;
import prjuggler.config.Config;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.List;

/**
 * Writes the HTML report: a filterable, sortable table of the open PRs.
 *
 * <p>The page comes from the FreeMarker template {@code /report/report.ftlh}, filled with a
 * {@link ReportModel}. Its style sheet and script ({@code /report/report.css}, {@code report.js})
 * are copied next to it.
 */
public final class HtmlReport {
    private static final String RESOURCE_DIR = "/report";
    private static final String TEMPLATE = "report.ftlh";
    /** The files the page links to: resources copied next to it, under the same names. */
    static final List<String> ASSETS = List.of("report.css", "report.js");

    private static final Configuration FREEMARKER = freemarker();

    private final String repoName;
    private final ReportModelBuilder builder;

    public HtmlReport(String repoName, Config config, Instant now) {
        this.repoName = repoName;
        this.builder = new ReportModelBuilder(config, now);
    }

    /** Writes the page, and its style sheet and script in the same folder. */
    public void write(Path file, Scanner.Result result) throws IOException {
        Path parent = file.toAbsolutePath().getParent();
        Files.createDirectories(parent);
        for (String asset : ASSETS) {
            try (InputStream in = HtmlReport.class.getResourceAsStream(RESOURCE_DIR + "/" + asset)) {
                if (in == null) {
                    throw new IOException("Missing resource " + RESOURCE_DIR + "/" + asset);
                }
                Files.copy(in, parent.resolve(asset), StandardCopyOption.REPLACE_EXISTING);
            }
        }
        Files.writeString(file, render(result), StandardCharsets.UTF_8);
    }

    /** The HTML of the page. */
    public String render(Scanner.Result result) throws IOException {
        return render(builder.build(repoName, result));
    }

    static String render(ReportModel model) throws IOException {
        StringWriter out = new StringWriter();
        try {
            FREEMARKER.getTemplate(TEMPLATE).process(model, out);
        } catch (TemplateException e) {
            throw new IOException("The report template failed: " + e.getMessage(), e);
        }
        return out.toString();
    }

    private static Configuration freemarker() {
        Configuration cfg = new Configuration(Configuration.VERSION_2_3_34);
        cfg.setClassForTemplateLoading(HtmlReport.class, RESOURCE_DIR);
        cfg.setDefaultEncoding(StandardCharsets.UTF_8.name());
        cfg.setNumberFormat("computer"); // 4418, not 4,418
        cfg.setTemplateExceptionHandler(TemplateExceptionHandler.RETHROW_HANDLER);
        cfg.setLogTemplateExceptions(false);
        cfg.setWrapUncheckedExceptions(true);
        cfg.setFallbackOnNullLoopVariable(false);
        return cfg;
    }
}
