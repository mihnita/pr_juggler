package prjuggler.gitlog;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.StringReader;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GitLogTest {
    private static final String MEDIUM = """
            commit 19225eb3c83c890b82a04586bc22b697e496fe0e
            Author: justwild <kapalbaruapi@example.com>
            Date:   Sat Dec 5 08:03:24 2026 +0700

                ICU-23631 validate month

                Author: this line is in the message and must be ignored <fake@example.com>

            commit 593f31fe6b37e355717a3f19966fa19095e89dd2
            Merge: 1111111 2222222
            Author: Markus Scherer <markus@example.com>
            Date:   Fri Dec 4 23:31:46 2026 +0000

                Merge branch

            commit ea0e582a10b74554900fff20216e25cb5cdb3821
            Author: Markus Scherer <markus@example.com>
            Date:   Sat Oct 17 00:50:43 2026 +0200

                ICU-23570 Check the source length

            commit 1490f191ced7ff005c9942d91f81795dc8cdb3b6
            Author: Jane Doe <12345+janedoe@users.noreply.github.com>
            Date:   Thu Dec 3 01:27:18 2026 +0000

                ICU-1 x
            """;

    private static final String SHORT = """
            commit 19225eb3c83c890b82a04586bc22b697e496fe0e
            Author: justwild <kapalbaruapi@example.com>

                ICU-23631 validate month

            commit ea0e582a10b74554900fff20216e25cb5cdb3821
            Author: No Email

                ICU-23570 Check
            """;

    @Test
    void parsesMediumFormat() throws IOException {
        List<GitLogParser.LogCommit> commits = GitLogParser.parse(new StringReader(MEDIUM));
        assertEquals(4, commits.size());
        GitLogParser.LogCommit first = commits.get(0);
        assertEquals("19225eb3c83c890b82a04586bc22b697e496fe0e", first.sha());
        assertEquals("justwild", first.authorName());
        assertEquals("kapalbaruapi@example.com", first.authorEmail());
        assertFalse(first.merge());
        assertTrue(commits.get(1).merge());
    }

    @Test
    void parsesShortFormatAndAuthorWithoutEmail() throws IOException {
        List<GitLogParser.LogCommit> commits = GitLogParser.parse(new StringReader(SHORT));
        assertEquals(2, commits.size());
        assertEquals("No Email", commits.get(1).authorName());
        assertNull(commits.get(1).authorEmail());
    }

    @Test
    void parsesWindowsLineEndings() throws IOException {
        assertEquals(4, GitLogParser.parse(new StringReader(MEDIUM.replace("\n", "\r\n"))).size());
    }

    @Test
    void indexCountsByEmailNameAndLogin() throws IOException {
        AuthorIndex index = new AuthorIndex(GitLogParser.parse(new StringReader(MEDIUM)));
        assertEquals(3, index.size()); // the merge is not counted
        assertEquals(1, index.countCommits(Set.of("markus@example.com"), Set.of(), null));
        assertEquals(1, index.countCommits(Set.of("MARKUS@example.com "), Set.of(), null));
        assertEquals(1, index.countCommits(Set.of(), Set.of("markus  scherer"), null));
        // the same commit found by email and by name counts once
        assertEquals(1, index.countCommits(Set.of("markus@example.com"), Set.of("Markus Scherer"), null));
        // the login, through the noreply email, or through a git name equal to the login
        assertEquals(1, index.countCommits(Set.of(), Set.of(), "JaneDoe"));
        assertEquals(1, index.countCommits(Set.of(), Set.of(), "justwild"));
        assertEquals(0, index.countCommits(Set.of("nobody@example.com"), Set.of("Nobody"), "nobody"));
    }

    @Test
    void noreplyLogin() {
        assertEquals("janedoe", AuthorIndex.noreplyLogin("12345+JaneDoe@users.noreply.github.com"));
        assertEquals("janedoe", AuthorIndex.noreplyLogin("janedoe@users.noreply.github.com"));
        assertNull(AuthorIndex.noreplyLogin("jane@example.com"));
        assertNull(AuthorIndex.noreplyLogin(null));
    }
}
