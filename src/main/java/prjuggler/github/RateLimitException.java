package prjuggler.github;

import java.io.IOException;
import java.time.Instant;

/** GitHub refused a call because the rate limit is used up. */
public final class RateLimitException extends IOException {
    private static final long serialVersionUID = 1L;

    private final transient Instant resetAt;

    public RateLimitException(String message, Instant resetAt) {
        super(message);
        this.resetAt = resetAt;
    }

    /** When the limit resets, or null if GitHub did not say. */
    public Instant resetAt() {
        return resetAt;
    }
}
