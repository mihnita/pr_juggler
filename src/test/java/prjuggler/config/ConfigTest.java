package prjuggler.config;

import org.junit.Test;
import prjuggler.TestData;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class ConfigTest {
    @Test
    public void loadsTheIcuConfig() {
        Config c = TestData.icuConfig();
        assertEquals("bad_title", c.title.tag);
        assertEquals("license/cla", c.cla.statusContext);
        assertEquals(7, c.fileRules.size());
        assertTrue(c.jira.approvedStatuses.contains("Accepted"));
        assertFalse(c.jira.approvedStatuses.contains("New"));
        assertEquals("https://unicode-org.atlassian.net/browse/ICU-1", c.jira.browseUrl("ICU-1"));
    }

    @Test
    public void tagCategoriesSkipComments() {
        Map<String, List<String>> cats = TestData.icuConfig().tagCategoryMap();
        assertFalse(cats.containsKey("comment"));
        assertTrue(cats.get("problem").contains("no_cla"));
    }

    @Test
    public void everyTagHasACategory() {
        Config c = TestData.icuConfig();
        List<String> categorized = c.tagCategoryMap().values().stream().flatMap(List::stream).toList();
        List<String> tags = new ArrayList<>(List.of(c.title.tag, c.ticket.noTicketTag,
                c.ticket.notApprovedTag, c.ticket.notFoundTag, c.template.tag, c.cla.tag, c.author.firstTimeTag,
                c.aiSlop.tag, c.draft.tag));
        c.fileRules.forEach(r -> tags.add(r.tag));
        for (String t : tags) assertTrue(t, categorized.contains(t));
    }

    @Test
    public void rejectsBadRegex() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> Config.parse("{\"title\":{\"pattern\":\"(\"},\"ticket\":{\"pattern\":\"x\"}}"));
        assertTrue(e.getMessage(), e.getMessage().contains("title.pattern"));
    }

    @Test
    public void rejectsMissingPattern() {
        assertThrows(IllegalArgumentException.class, () -> Config.parse("{\"ticket\":{\"pattern\":\"x\"}}"));
    }

    @Test
    public void rejectsFallbackWithoutGroup() {
        assertThrows(IllegalArgumentException.class, () -> Config.parse("""
                {"title":{"pattern":"x"},"ticket":{"pattern":"x"},
                 "fileRules":[{"tag":"other","fallback":true}]}"""));
    }
}
