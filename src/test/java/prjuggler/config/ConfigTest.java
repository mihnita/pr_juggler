package prjuggler.config;

import org.junit.jupiter.api.Test;
import prjuggler.TestData;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigTest {
    @Test
    void loadsTheIcuConfig() {
        Config c = TestData.icuConfig();
        assertEquals("bad_title", c.title.tag);
        assertEquals("license/cla", c.cla.statusContext);
        assertEquals(7, c.fileRules.size());
        assertTrue(c.jira.approvedStatuses.contains("Accepted"));
        assertFalse(c.jira.approvedStatuses.contains("New"));
        assertEquals("https://unicode-org.atlassian.net/browse/ICU-1", c.jira.browseUrl("ICU-1"));
    }

    @Test
    void tagCategoriesSkipComments() {
        Map<String, List<String>> cats = TestData.icuConfig().tagCategoryMap();
        assertFalse(cats.containsKey("comment"));
        assertTrue(cats.get("problem").contains("no_cla"));
    }

    @Test
    void everyTagHasACategory() {
        Config c = TestData.icuConfig();
        List<String> categorized = c.tagCategoryMap().values().stream().flatMap(List::stream).toList();
        List<String> tags = new java.util.ArrayList<>(List.of(c.title.tag, c.ticket.noTicketTag,
                c.ticket.notApprovedTag, c.ticket.notFoundTag, c.template.tag, c.cla.tag, c.author.firstTimeTag,
                c.aiSlop.tag, c.draft.tag));
        c.fileRules.forEach(r -> tags.add(r.tag));
        for (String t : tags) assertTrue(categorized.contains(t), t);
    }

    @Test
    void rejectsBadRegex() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> Config.parse("{\"title\":{\"pattern\":\"(\"},\"ticket\":{\"pattern\":\"x\"}}"));
        assertTrue(e.getMessage().contains("title.pattern"), e.getMessage());
    }

    @Test
    void rejectsMissingPattern() {
        assertThrows(IllegalArgumentException.class, () -> Config.parse("{\"ticket\":{\"pattern\":\"x\"}}"));
    }

    @Test
    void rejectsFallbackWithoutGroup() {
        assertThrows(IllegalArgumentException.class, () -> Config.parse("""
                {"title":{"pattern":"x"},"ticket":{"pattern":"x"},
                 "fileRules":[{"tag":"other","fallback":true}]}"""));
    }
}
