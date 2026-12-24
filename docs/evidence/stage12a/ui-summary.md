# Stage 12-1 Search / Open Platform / Knowledge Base UI smoke summary

- RID: `1PL9XE` (E2E RID `1PFLM7`)
- Time: 2026-12-24T15:21:18.193Z
- Checks: **21/21 PASS**
- pageerror: 0; 5xx responses: 0; screenshots: 14

| # | Check | Result |
| --- | --- | --- |
| 1 | login: admin logged into the real Web GUI | PASS |
| 2 | header: ⌘K global search trigger is present after login | PASS |
| 3 | global search: grouped hits appear for the E2E customer/opportunity keyword | PASS |
| 4 | global search: result chrome shows total, engine and timing | PASS |
| 5 | global search: clicking a hit navigates to its business route with query preserved | PASS |
| 6 | global search: Meta+K opens and closes the ⌘K dialog | PASS |
| 7 | open app page: lists the E2E app with AppKey, once-only secret prefix and rate limit | PASS |
| 8 | open app page: the list shows only the secret prefix column, never a secret reveal dialog/plaintext | PASS |
| 9 | open app page: creating an app reveals a one-time sk_ AppSecret in a warning dialog | PASS |
| 10 | open app page: the UI-created app appears in the refreshed table | PASS |
| 11 | webhook page: lists the E2E subscription with its events and URL | PASS |
| 12 | webhook page: the delivery log dialog shows SUCCESS with attempts 3 and HTTP 200 | PASS |
| 13 | knowledge base: space selector + tree show the private space folder and document | PASS |
| 14 | knowledge base: tree opens the published Markdown document and renders its content | PASS |
| 15 | knowledge base: unified full-text search returns the published document | PASS |
| 16 | knowledge base: editing in the Markdown dialog saves as DRAFT and shows the new content | PASS |
| 17 | knowledge base: publishing via confirm dialog returns the doc to PUBLISHED (new version) | PASS |
| 18 | knowledge base: version dialog lists the new published version and v1, with a rollback action | PASS |
| 19 | knowledge base: rolling back to v1 restores the original content and marks the doc PUBLISHED again | PASS |
| 20 | UI smoke: no pageerror occurred in any browser step | PASS |
| 21 | UI smoke: no HTTP 5xx response occurred in any browser step | PASS |

Screenshots: `ui-01-global-search-results.png`, `ui-02-global-search-hit-navigation.png`, `ui-03-open-app-list.png`, `ui-04-open-app-secret-once.png`, `ui-05-open-app-list-after-create.png`, `ui-06-webhook-list.png`, `ui-07-webhook-deliveries.png`, `ui-08-kb-tree.png`, `ui-09-kb-document.png`, `ui-10-kb-search-results.png`, `ui-11-kb-draft-after-edit.png`, `ui-12-kb-after-publish.png`, `ui-13-kb-versions.png`, `ui-14-kb-after-rollback.png`
