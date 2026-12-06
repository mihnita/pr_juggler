<#--
  The PR report page. The data is a prjuggler.report.ReportModel (see that class for the fields).
  .ftlh: everything printed with ${...} is HTML-escaped automatically.
-->
<#macro chip c><span class="chip ${c.category}"<#if c.title??> title="${c.title}"</#if>>${c.tag}</span></#macro>
<#macro dateCell d><td class="date" data-sort="${d.sortKey?c}" title="${d.dateTime} UTC">${d.date}<small>${d.age}</small></td></#macro>
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>${repoName} · open PRs</title>
<link rel="stylesheet" href="report.css">
<script src="report.js" defer></script>
</head>
<body>

<header>
  <h1>${repoName} <span>open pull requests</span></h1>
  <p class="meta">
    Generated ${generatedAt} UTC · ${openCount} open · ${classifiedCount} classified
    <#if pendingCount gt 0> · <b>${pendingCount} not downloaded yet</b></#if>
    <#if staleCount gt 0> · <b>${staleCount} with newer changes not downloaded yet</b></#if>
    <#if rateLimited> · stopped by the GitHub rate limit<#if rateLimitResetAt??> (resets ${rateLimitResetAt} UTC)</#if></#if>
  </p>
</header>

<section class="controls">
  <input id="q" type="search" placeholder="Filter by number, title, author, ticket…">
  <span id="shown"></span>
  <button id="reset" type="button">Clear filters</button>
  <div class="tagbar" title="Click a tag: show only PRs with it; again: hide PRs with it; again: off">
    <#list tagFilters as f>
    <button type="button" class="chip filter ${f.category}" data-tag="${f.tag}">${f.tag} <b>${f.count}</b></button>
    </#list>
  </div>
</section>

<table id="prs">
<thead>
  <tr>
    <th data-type="num">PR</th>
    <th>Title</th>
    <th>Author</th>
    <th>Ticket</th>
    <th data-type="num">Created</th>
    <th data-type="num">Updated</th>
    <th data-type="num">Files</th>
    <th class="nosort">Tags</th>
    <th data-type="num">History</th>
  </tr>
</thead>
<tbody>
<#list rows as r>
<tr<#if r.pending> class="pending"</#if> data-tags="${r.tagsAttr}" data-search="${r.search}">
  <td data-sort="${r.number?c}"><a href="${r.url}">#${r.number?c}</a></td>

  <td class="title">
    <#if r.draft><span class="badge">draft</span></#if>
    ${r.title}
    <#if r.pending><span class="badge warn">not downloaded yet</span></#if>
    <#if r.outdatedSince??><span class="badge warn" title="The PR changed since; the tags are from the version of ${r.outdatedSince}">outdated</span></#if>
  </td>

  <td class="author">
    <a href="https://github.com/${r.author.login}">${r.author.login}</a>
    <small><#if r.author.firstTime><span class="badge people">first time</span> </#if>${r.author.details}</small>
  </td>

  <#if r.ticket??>
  <td class="ticket" data-sort="${r.ticket.key}">
    <a href="${r.ticket.url}"<#if r.ticket.summary??> title="${r.ticket.summary}"</#if>>${r.ticket.key}</a>
    <#if r.ticket.status??><small><span class="status ${r.ticket.statusClass}">${r.ticket.status}</span></small></#if>
  </td>
  <#elseif r.pending>
  <td></td>
  <#else>
  <td class="ticket" data-sort=""><span class="none">—</span></td>
  </#if>

  <@dateCell r.created/>
  <@dateCell r.updated/>

  <#if r.files??>
  <td class="num" data-sort="${r.files?c}">${r.files?c}</td>
  <#else>
  <td></td>
  </#if>

  <td class="tags"><#list r.tags as c><@chip c/></#list></td>

  <#if r.history??>
  <td class="history" data-sort="${r.history.items?size?c}">
    <details>
      <summary>${r.history.summary}</summary>
      <ol>
        <li><time>${r.history.createdDate}</time> PR created</li>
        <#list r.history.items as h>
        <li>
          <time title="Scanned ${h.scannedAt}">${h.date}</time> ${h.reason}
          <#if h.sameTags><span class="none">(same tags)</span></#if>
          <#list h.initialTags as c><@chip c/></#list>
          <#list h.added as t><span class="delta add">+${t}</span></#list>
          <#list h.removed as t><span class="delta del">−${t}</span></#list>
        </li>
        </#list>
      </ol>
    </details>
  </td>
  <#else>
  <td data-sort="0"></td>
  </#if>
</tr>
</#list>
</tbody>
</table>
<p id="empty" hidden>No PR matches the filter.</p>
</body>
</html>
