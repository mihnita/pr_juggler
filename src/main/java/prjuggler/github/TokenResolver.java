package prjuggler.github;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * Finds a GitHub token, so that the tool gets 5000 calls an hour instead of 60:
 * the GITHUB_TOKEN environment variable, then {@code gh auth token} (the GitHub CLI).
 * With neither, the tool runs without authentication.
 */
public final class TokenResolver {

    /** A token and where it came from (never print the token itself). */
    public record Token(String value, String source) {}

    private TokenResolver() {}

    public static Optional<Token> resolve() {
        return resolve(System.getenv(), true);
    }

    static Optional<Token> resolve(Map<String, String> env, boolean tryGhCli) {
        String fromEnv = env.get("GITHUB_TOKEN");
        if (fromEnv != null && !fromEnv.isBlank()) {
            return Optional.of(new Token(fromEnv.strip(), "GITHUB_TOKEN"));
        }
        if (tryGhCli) {
            return fromGhCli().map(t -> new Token(t, "gh auth token"));
        }
        return Optional.empty();
    }

    private static Optional<String> fromGhCli() {
        try {
            Process p = new ProcessBuilder("gh", "auth", "token")
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();
            p.getOutputStream().close();
            String out;
            try (InputStream in = p.getInputStream()) {
                out = new String(in.readAllBytes(), StandardCharsets.UTF_8).strip();
            }
            if (!p.waitFor(10, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return Optional.empty();
            }
            return p.exitValue() == 0 && !out.isEmpty() ? Optional.of(out) : Optional.empty();
        } catch (IOException e) {
            return Optional.empty(); // gh is not installed
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }
}
