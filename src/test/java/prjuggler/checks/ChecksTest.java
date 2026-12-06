package prjuggler.checks;

import org.junit.Test;
import org.junit.experimental.runners.Enclosed;
import org.junit.runner.RunWith;
import prjuggler.TestData;
import prjuggler.gitlog.AuthorIndex;
import prjuggler.gitlog.GitLogParser;
import prjuggler.jira.TicketInfo;
import prjuggler.model.Classification;
import prjuggler.model.Snapshot;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

@RunWith(Enclosed.class)
public class ChecksTest {

    static Classification run(Check check, Snapshot s) {
        Classification out = new Classification();
        check.apply(TestData.context(s), out);
        return out;
    }

    static Classification run(Check check, Snapshot s, Map<String, TicketInfo> tickets) {
        Classification out = new Classification();
        check.apply(TestData.context(s, null, tickets), out);
        return out;
    }

    public static class Title {
        @Test
        public void good() {
            String[] titles = {
                    "ICU-23631 validate month in IslamicUmalquraCalendar",
                    "ICU-1 x",
                    "ICU-23543 ICU-23544 Fix warnings",
                    "ICU-23543, ICU-23544 Fix warnings",
                    "  ICU-22000 Leading spaces are fine"};
            for (String title : titles) {
                assertTrue(title, run(new TitleCheck(), TestData.pull(1).title(title).snapshot()).tags().isEmpty());
            }
        }

        @Test
        public void bad() {
            String[] titles = {
                    "ucnv_bld: bounds-check converter names",
                    "ICU-23631",
                    "ICU-23631: Fix",
                    "ICU 23631 Fix",
                    "icu-23631 Fix",
                    "Fix ICU-23631 bug",
                    "ICU-NNNNN Fix xyz",
                    "ICU-23631Fix",
                    ""};
            for (String title : titles) {
                assertEquals(title, List.of("bad_title"),
                        List.copyOf(run(new TitleCheck(), TestData.pull(1).title(title).snapshot()).tags()));
            }
        }
    }

    public static class Template {
        @Test
        public void preservedTemplate() {
            Classification c = run(new TemplateCheck(), TestData.pull(1).snapshot());
            assertTrue(c.tags().isEmpty());
            assertEquals(5, c.facts().templateMarkersFound);
        }

        @Test
        public void instructionsDeletedButChecklistKept() {
            String body = "Fixes the overflow.\n\n" + TestData.template().substring(TestData.template().indexOf("#### Checklist"));
            assertTrue(run(new TemplateCheck(), TestData.pull(1).body(body).snapshot()).tags().isEmpty());
        }

        @Test
        public void noTemplate() {
            Classification c = run(new TemplateCheck(), TestData.pull(1).body("I fixed a bug.").snapshot());
            assertEquals(List.of("no_template"), List.copyOf(c.tags()));
            assertEquals(0, c.facts().templateMarkersFound);
        }

        @Test
        public void emptyBody() {
            assertTrue(run(new TemplateCheck(), TestData.pull(1).body("").snapshot()).tags().contains("no_template"));
        }

        @Test
        public void tooFewMarkers() {
            assertTrue(run(new TemplateCheck(), TestData.pull(1).body("#### Checklist\n- [x] Issue accepted").snapshot())
                    .tags().contains("no_template"));
        }
    }

    public static class Ticket {
        private final Map<String, TicketInfo> jira = Map.of(
                "ICU-23000", TicketInfo.of("ICU-23000", "Accepted", "A bug"),
                "ICU-23001", TicketInfo.of("ICU-23001", "New", "Not triaged"),
                "ICU-23002", TicketInfo.of("ICU-23002", "Reviewing", "Fine"),
                "ICU-99999", TicketInfo.notFound("ICU-99999"));

        @Test
        public void approvedTicketInTitle() {
            Classification c = run(new TicketCheck(), TestData.pull(1).snapshot(), jira);
            assertTrue(c.tags().isEmpty());
            assertEquals("ICU-23000", c.facts().ticket);
            assertEquals("title", c.facts().ticketSource);
            assertEquals("Accepted", c.facts().jiraStatus);
            assertTrue(c.facts().ticketApproved);
        }

        @Test
        public void titleTicketWinsOverDescription() {
            Snapshot s = TestData.pull(1).title("ICU-23002 Fix").body(TestData.filledTemplate("ICU-23001")).snapshot();
            Classification c = run(new TicketCheck(), s, jira);
            assertEquals("ICU-23002", c.facts().ticket);
            assertEquals(List.of("ICU-23002", "ICU-23001"), c.facts().ticketsMentioned);
            assertTrue(c.tags().isEmpty());
        }

        @Test
        public void ticketOnlyInDescription() {
            Snapshot s = TestData.pull(1).title("Fix a bug").body(TestData.filledTemplate("ICU-23001")).snapshot();
            Classification c = run(new TicketCheck(), s, jira);
            assertEquals("ICU-23001", c.facts().ticket);
            assertEquals("description", c.facts().ticketSource);
            assertEquals(List.of("ticket_not_approved"), List.copyOf(c.tags()));
            assertFalse(c.facts().ticketApproved);
        }

        @Test
        public void untouchedTemplateHasNoTicket() {
            // The template mentions the reusable tickets ICU-23544 / ICU-23543: they don't count.
            Snapshot s = TestData.pull(1).title("Fix a bug").body(TestData.template()).snapshot();
            Classification c = run(new TicketCheck(), s, jira);
            assertEquals(List.of("no_ticket"), List.copyOf(c.tags()));
            assertNull(c.facts().ticket);
            assertTrue(c.facts().ticketsMentioned.isEmpty());
        }

        @Test
        public void ticketNotFound() {
            Classification c = run(new TicketCheck(), TestData.pull(1).title("ICU-99999 Fix").snapshot(), jira);
            assertEquals(List.of("ticket_not_found"), List.copyOf(c.tags()));
            assertEquals(TicketInfo.NOT_FOUND, c.facts().jiraStatus);
        }

        @Test
        public void unknownTicketStatusAddsNoTag() {
            Classification c = run(new TicketCheck(), TestData.pull(1).title("ICU-12345 Fix").snapshot(), jira);
            assertTrue(c.tags().isEmpty());
            assertEquals("ICU-12345", c.facts().ticket);
            assertNull(c.facts().jiraStatus);
        }

        @Test
        public void approvedStatusIsCaseInsensitive() {
            assertTrue(TicketCheck.isApproved("in progress", TestData.icuConfig().jira.approvedStatuses));
            assertFalse(TicketCheck.isApproved("To Do", TestData.icuConfig().jira.approvedStatuses));
            assertFalse(TicketCheck.isApproved(null, TestData.icuConfig().jira.approvedStatuses));
        }
    }

    public static class Cla {
        @Test
        public void signed() {
            Classification c = run(new ClaCheck(), TestData.pull(1).cla("success").snapshot());
            assertTrue(c.tags().isEmpty());
            assertEquals("success", c.facts().claState);
        }

        @Test
        public void notSigned() {
            Classification c = run(new ClaCheck(), TestData.pull(1).cla("pending").snapshot());
            assertEquals(List.of("no_cla"), List.copyOf(c.tags()));
        }

        @Test
        public void missingStatus() {
            Classification c = run(new ClaCheck(), TestData.pull(1).cla(null).snapshot());
            assertEquals(List.of("no_cla"), List.copyOf(c.tags()));
            assertEquals("missing", c.facts().claState);
        }

        @Test
        public void statusNotDownloaded() {
            Classification c = run(new ClaCheck(), TestData.pull(1).snapshot());
            assertTrue(c.tags().isEmpty());
            assertEquals("unknown", c.facts().claState);
        }
    }

    public static class Files {
        private static List<String> tags(String... paths) {
            TestData.PullBuilder b = TestData.pull(1);
            for (String p : paths) b.file(p);
            return List.copyOf(run(new FileRulesCheck(), b.snapshot()).tags());
        }

        @Test
        public void icu4cCommon() {
            assertEquals(List.of("code_cpp", "src_icu4c", "src_icu4c_proper"),
                    tags("icu4c/source/common/ucnv_bld.cpp", "icu4c/source/common/unicode/uchar.h"));
        }

        @Test
        public void icu4cTest() {
            assertEquals(List.of("code_cpp", "src_icu4c"), tags("icu4c/source/test/intltest/caltest.cpp"));
        }

        @Test
        public void icu4jMain() {
            assertEquals(List.of("code_java", "src_icu4j", "src_icu4j_proper"),
                    tags("icu4j/main/core/src/main/java/com/ibm/icu/util/IslamicCalendar.java"));
        }

        @Test
        public void icu4jOutsideMain() {
            assertEquals(List.of("code_java", "src_icu4j"), tags("icu4j/tools/build/Foo.java"));
        }

        @Test
        public void otherFiles() {
            assertEquals(List.of("code_other"), tags("docs/userguide/index.md", ".github/workflows/ci.yml"));
        }

        @Test
        public void mixed() {
            assertEquals(List.of("code_cpp", "code_java", "code_other", "src_icu4c", "src_icu4c_proper",
                            "src_icu4j", "src_icu4j_proper"),
                    tags("icu4c/source/i18n/islamcal.cpp", "icu4j/main/core/IslamicTest.java",
                            "icu4c/source/data/misc/x.txt"));
        }

        @Test
        public void countsFilesPerTagInRuleOrder() {
            Map<String, Integer> counts = FileRulesCheck.tagFiles(
                    List.of("icu4c/source/io/ufile.c", "icu4c/source/io/ufile.h", "icu4c/README"),
                    TestData.icuConfig().fileRules);
            assertEquals(List.of("src_icu4c", "src_icu4c_proper", "code_cpp", "code_other"),
                    new ArrayList<>(counts.keySet()));
            assertEquals(Integer.valueOf(3), counts.get("src_icu4c"));
            assertEquals(Integer.valueOf(2), counts.get("code_cpp"));
            assertEquals(Integer.valueOf(1), counts.get("code_other"));
        }

        @Test
        public void extensionsAreCaseInsensitiveAndBackslashesAreNormalized() {
            assertEquals(List.of("code_cpp", "src_icu4c", "src_icu4c_proper"), tags("icu4c\\source\\io\\UFILE.CPP"));
        }

        @Test
        public void renamedFileCountsBothPaths() {
            TestData.PullBuilder b = TestData.pull(1);
            b.file("icu4j/main/A.java");
            b.files().get(0).getAsJsonObject().addProperty("previous_filename", "icu4c/source/common/a.cpp");
            assertTrue(run(new FileRulesCheck(), b.snapshot()).tags().contains("src_icu4c_proper"));
        }

        @Test
        public void noFiles() {
            assertTrue(tags().isEmpty());
        }
    }

    public static class Author {
        private static AuthorIndex index() throws IOException {
            String log = """
                    commit 1111111
                    Author: Alice Smith <alice@example.com>
                    Date:   Mon Nov 2 10:00:00 2026 +0000

                        ICU-1 First

                    commit 2222222
                    Author: Alice Smith <alice@example.com>
                    Date:   Mon Nov 2 10:00:00 2026 +0000

                        ICU-2 Second
                    """;
            return new AuthorIndex(GitLogParser.parse(new StringReader(log)));
        }

        @Test
        public void knownAuthor() throws IOException {
            Snapshot s = TestData.pull(1).author("alice").commit("Alice Smith", "alice@example.com", "alice").snapshot();
            Classification c = new Classification();
            new AuthorCheck().apply(TestData.context(s, index(), Map.of()), c);
            assertEquals(Integer.valueOf(2), c.facts().authorPriorCommits);
            assertFalse(c.facts().firstTimeContributor);
            assertTrue(c.tags().isEmpty());
        }

        @Test
        public void firstTimerByGitLog() throws IOException {
            Snapshot s = TestData.pull(1).author("bob").association("CONTRIBUTOR")
                    .commit("Bob", "bob@example.com", "bob").snapshot();
            Classification c = new Classification();
            new AuthorCheck().apply(TestData.context(s, index(), Map.of()), c);
            assertEquals(Integer.valueOf(0), c.facts().authorPriorCommits);
            assertEquals(List.of("first_time_contributor"), List.copyOf(c.tags()));
        }

        @Test
        public void firstTimerByAssociationWithoutGitLog() {
            Snapshot s = TestData.pull(1).association("FIRST_TIME_CONTRIBUTOR").snapshot();
            Classification c = run(new AuthorCheck(), s);
            assertNull(c.facts().authorPriorCommits);
            assertEquals(List.of("first_time_contributor"), List.copyOf(c.tags()));
        }

        @Test
        public void notFirstTimerByAssociation() {
            assertTrue(run(new AuthorCheck(), TestData.pull(1).association("MEMBER").snapshot()).tags().isEmpty());
        }

        @Test
        public void identitiesUseOnlyTheAuthorsCommits() {
            List<Snapshot.CommitAuthor> commits = List.of(
                    new Snapshot.CommitAuthor("Alice", "alice@example.com", "alice"),
                    new Snapshot.CommitAuthor("Helper", "helper@example.com", "helper"),
                    new Snapshot.CommitAuthor("Unlinked", "unlinked@example.com", null));
            AuthorCheck.Identities ids = AuthorCheck.identities("Alice", commits);
            assertEquals(List.of("alice@example.com"), new ArrayList<>(ids.emails()));
            assertEquals(List.of("Alice"), new ArrayList<>(ids.names()));
        }

        @Test
        public void identitiesFallBackToUnlinkedCommits() {
            List<Snapshot.CommitAuthor> commits = List.of(
                    new Snapshot.CommitAuthor("Helper", "helper@example.com", "helper"),
                    new Snapshot.CommitAuthor("Bob B", "bob@corp.example", null));
            AuthorCheck.Identities ids = AuthorCheck.identities("bob", commits);
            assertEquals(List.of("bob@corp.example"), new ArrayList<>(ids.emails()));
        }
    }

    public static class Misc {
        @Test
        public void draft() {
            assertEquals(List.of("draft"), List.copyOf(run(new DraftCheck(), TestData.pull(1).draft(true).snapshot()).tags()));
            assertTrue(run(new DraftCheck(), TestData.pull(1).snapshot()).tags().isEmpty());
        }

        @Test
        public void aiSlopIsAStubForNow() {
            Classification c = run(new AiSlopCheck(), TestData.pull(1).snapshot());
            assertTrue(c.tags().isEmpty());
            assertFalse(c.facts().aiSlop);
        }

        @Test
        public void classifierRunsAllChecks() {
            Snapshot s = TestData.pull(1).title("Fix it").body("").association("FIRST_TIMER").draft(true)
                    .file("icu4c/source/common/x.cpp").cla("failure").snapshot();
            Classification c = Classifier.standard().classify(TestData.context(s));
            assertEquals(List.of("bad_title", "code_cpp", "draft", "first_time_contributor", "no_cla", "no_template",
                    "no_ticket", "src_icu4c", "src_icu4c_proper"), List.copyOf(c.tags()));
        }

        @Test
        public void blankTagInConfigSwitchesARuleOff() {
            Classification c = new Classification();
            c.tag("");
            c.tag(null);
            assertTrue(c.tags().isEmpty());
        }
    }
}
