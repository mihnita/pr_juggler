package prjuggler.github;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GitHubTest {
    @Test
    void nextLink() {
        String header = "<https://api.github.com/repositories/49244766/pulls?state=open&per_page=100&page=2>; rel=\"next\", "
                + "<https://api.github.com/repositories/49244766/pulls?state=open&per_page=100&page=2>; rel=\"last\"";
        assertEquals(Optional.of("https://api.github.com/repositories/49244766/pulls?state=open&per_page=100&page=2"),
                GitHubClient.nextLink(header));
    }

    @Test
    void noNextLinkOnTheLastPage() {
        String header = "<https://api.github.com/x?page=1>; rel=\"prev\", <https://api.github.com/x?page=1>; rel=\"first\"";
        assertTrue(GitHubClient.nextLink(header).isEmpty());
        assertTrue(GitHubClient.nextLink(null).isEmpty());
    }

    @Test
    void tokenFromEnvironment() {
        assertEquals("GITHUB_TOKEN", TokenResolver.resolve(Map.of("GITHUB_TOKEN", " t0k \n"), false).orElseThrow().source());
        assertEquals("t0k", TokenResolver.resolve(Map.of("GITHUB_TOKEN", "t0k"), false).orElseThrow().value());
        assertTrue(TokenResolver.resolve(Map.of("GITHUB_TOKEN", "  "), false).isEmpty());
        assertTrue(TokenResolver.resolve(Map.of(), false).isEmpty());
    }
}
