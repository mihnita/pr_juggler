package prjuggler.jira;

import com.google.gson.JsonObject;

import java.io.IOException;
import java.util.Optional;

/** Read access to Jira issues. */
public interface JiraApi {
    /** Returns the raw issue JSON, or empty if the issue does not exist. */
    Optional<JsonObject> fetchIssue(String key) throws IOException;
}
