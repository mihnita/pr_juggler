# PR Juggler

Inspects and classifies the open pull requests of a GitHub project (built for
`unicode-org/icu`), caches everything on disk, keeps a history of each PR's tags,
and writes an HTML report.

## Build and run

```sh
mvn package                     # builds target/pr-juggler.jar and runs the unit tests
java -jar target/pr-juggler.jar unicode-org/icu --git-log icu_commit.log
```

Then open `reports/unicode-org_icu.html`.

| Option | |
|---|---|
| `--git-log FILE` | output of `git log --format=medium` (or `short`), to count each author's previous commits. Without it, first-time contributors come from GitHub's `author_association`. |
| `--config FILE` | classification rules, default `config/icu.json` |
| `--cache-dir DIR` | default `.cache` |
| `--report FILE` | default `reports/<owner>_<repo>.html` |
| `--offline` | no network at all: classify from the cache (to tune the rules) |
| `--reclassify` | classify every PR again even if nothing changed |
| `--max-fetch N` | download at most N changed PRs in this run |
| `--verbose` | log every HTTP call and tag change |

**Authentication:** the `GITHUB_TOKEN` environment variable, else `gh auth token`
(GitHub CLI), else none. Without a token GitHub allows 60 calls an hour: the tool
then downloads what it can, stops cleanly, and continues on the next run.

## What a run does

1. Lists the open PRs (one call per 100 PRs). The list already holds the title,
   description, author, `author_association`, head SHA and draft flag.
2. For each PR whose `updated_at` is new, downloads its files, commits and commit
   statuses (3 calls) into a new snapshot folder. Unchanged PRs cost nothing.
3. Classifies a PR again when anything it depends on changed: its snapshot, the
   rules file, the git log file, or the status of its Jira ticket (Jira data is
   cached for `jira.cacheTtlHours`, 12h by default).
4. Adds a history entry when the PR was updated or its tags changed.
5. Marks the PRs that left the open list (merged or closed).
6. Writes the report.

A second run with nothing new makes 2 GitHub calls (the list, 184 PRs = 2 pages).

## Cache layout

```
.cache/unicode-org_icu/
  open_pulls.json                  latest open PR list (raw API data)
  jira/ICU-23631.json              raw Jira issue + when it was fetched
  pr/4418.json                     classification: tags, facts, history
  pr/4418/2026-12-05_103033/       raw API data of the version updated at that time (UTC)
      pull.json  files.json  commits.json  status.json
```

`pr/NNNN.json` looks like:

```json
{
  "number": 4418, "title": "...", "author": "...", "createdAt": "...", "updatedAt": "...",
  "snapshot": "2026-12-05_103033",
  "tags": ["bad_title", "code_cpp", "first_time_contributor", ...],
  "facts": { "authorPriorCommits": 0, "ticket": "ICU-23526", "jiraStatus": "Accepted", "claState": "success", ... },
  "history": [
    { "prUpdatedAt": "2026-12-05T10:30:33Z", "reason": "first scan", "tags": [...], "added": [...], "removed": [...] }
  ]
}
```

Delete a PR's folder or `.json` to force a fresh look at it; delete `.cache` to start over.

## The checks

Each check is one class in `src/main/java/prjuggler/checks`; every tag name, regex and
path rule comes from `config/icu.json`.

| Tag | Check | Rule |
|---|---|---|
| `first_time_contributor` | `AuthorCheck` | 0 previous commits in the git log. The author is found by the emails/names of their commits in the PR and by their GitHub noreply email; merges don't count. |
| `bad_title` | `TitleCheck` | title doesn't match `title.pattern` (`ICU-nnnn description`, several tickets allowed) |
| `no_template` | `TemplateCheck` | fewer than `minMatches` of the template markers left in the description (first version, to polish) |
| `no_ticket` | `TicketCheck` | no `ICU-nnnn` in the title or the description (template boilerplate lines ignored) |
| `ticket_not_approved` | `TicketCheck` | Jira status not in `jira.approvedStatuses` |
| `ticket_not_found` | `TicketCheck` | Jira has no such ticket, or it is private (security issues): Jira can't tell them apart |
| `ai_slop` | `AiSlopCheck` | stub, always false |
| `no_cla` | `ClaCheck` | the `license/cla` commit status (cla-assistant) isn't `success` |
| `draft` | `DraftCheck` | draft PR |
| `src_*`, `code_*` | `FileRulesCheck` | one data-driven method over `fileRules`: path prefixes, extensions, optional regex; a `fallback` rule tags files no other rule of its `group` matched (`code_other`) |

The author's number of open PRs is computed from the open list and shown in the report.
To switch a tag off, set it to `""` in the config.

## Report

An HTML page plus its `report.css` and `report.js`, written next to it. All three come from
`src/main/resources/report/`: the page is the FreeMarker template `report.ftlh` (auto-escaped
HTML), filled with a `ReportModel` (Java records with every value already formatted, built by
`ReportModelBuilder`). To change the layout, edit the template; to show more data, add a field
to the model. Click a tag to show only the PRs with it, click again to hide
them, again to clear; free-text filter; sortable columns; per-PR timeline of tag changes.
PRs that changed but couldn't be downloaded yet (rate limit) are marked "outdated".

## Code layout

```
prjuggler/Main, Options        command line
prjuggler/Scanner              one run: fetch / classify / history / closed PRs
prjuggler/checks/*             the checks and the Classifier that runs them
prjuggler/config/Config        the rules file
prjuggler/github/*             REST client (pagination, rate limit, token)
prjuggler/jira/*               Jira client + cached ticket lookup
prjuggler/gitlog/*             git log parser + author commit index
prjuggler/cache/*              cache layout and PR state/history
prjuggler/report/HtmlReport    the report: runs the FreeMarker template, copies the CSS/JS
prjuggler/report/ReportModel*  the data the template shows, and its builder
resources/report/              report.ftlh (template), report.css, report.js
```
