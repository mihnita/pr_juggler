package prjuggler.jira;

/**
 * What is known about a Jira ticket.
 *
 * @param known  false when the ticket could not be looked up (offline and not cached, Jira down)
 * @param found  false when Jira says the ticket does not exist
 * @param status the Jira status name, such as "Accepted"
 */
public record TicketInfo(String key, boolean known, boolean found, String status, String summary) {

    public static TicketInfo unknown(String key) {
        return new TicketInfo(key, false, false, null, null);
    }

    public static TicketInfo notFound(String key) {
        return new TicketInfo(key, true, false, null, null);
    }

    public static TicketInfo of(String key, String status, String summary) {
        return new TicketInfo(key, true, true, status, summary);
    }

    /** Jira answers the same way for a missing ticket and for a private one (security issues). */
    public static final String NOT_FOUND = "(not found or private)";

    /** The status as shown to people and stored in the facts: the status, {@link #NOT_FOUND}, or null. */
    public String displayStatus() {
        if (!known) return null;
        return found ? status : NOT_FOUND;
    }
}
