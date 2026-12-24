# Stage 12-1 Search / Open Platform / Knowledge Base API E2E summary

- RID: `1PFLM7`
- Time: 2026-12-24T15:16:44.422Z
- Checks: **68/68 PASS**

| # | Item | Check | Result |
| --- | --- | --- | --- |
| 1 | setup | admin login works and /auth/me carries the V12 permissions | PASS |
| 2 | setup | Flyway latest version is V12 success=1 (V1–V11 untouched) | PASS |
| 3 | setup | all 9 Stage 12-1 tables exist | PASS |
| 4 | setup | search_document uses a MySQL FULLTEXT (ngram) index over title+content | PASS |
| 5 | setup | V12 adds 20 capability permissions and grants all to SUPER_ADMIN (total permissions 158) | PASS |
| 6 | setup | 5 new menus exist (开放平台/应用管理/Webhook/知识库/知识库), effective menus = role1 menus = 154 | PASS |
| 7 | setup | /auth/me exposes 开放平台 and 知识库 menus to the admin | PASS |
| 8 | setup | public developer guide is readable without login (HTML with HMAC guide) | PASS |
| 9 | setup | public OpenAPI 3 JSON is readable without login and lists the signed API | PASS |
| 10 | F1 | business create (customer) → MySQL search_document has the record after commit | PASS |
| 11 | F1 | MySQL FULLTEXT MATCH...AGAINST returns the newly indexed customer | PASS |
| 12 | F1 | business create (opportunity) → search_document has OPPORTUNITY with the new title | PASS |
| 13 | F1 | global search returns grouped CUSTOMER + OPPORTUNITY hits with title/snippet/url | PASS |
| 14 | F1 | business update → the index title is updated (no stale document) | PASS |
| 15 | F1 | business delete → the search document is soft-deleted | PASS |
| 16 | F2 | global search filters by row-level data scope: SELF user cannot see the admin-created customer | PASS |
| 17 | F2 | SELF user finds only the customer they created; admin sees both visible customers | PASS |
| 18 | F2 | a user without search:global:use is rejected with 403 even though they can list customers | PASS |
| 19 | F2 | search results also require the resource capability: a KB-only user gets 0 customer hits | PASS |
| 20 | F2 | after clearing the index, search returns no customer hits | PASS |
| 21 | F2 | POST /search/rebuild repopulates the index from CRM + knowledge-base contributors | PASS |
| 22 | F2 | index rebuild is recorded by @AuditLog (module=search, action=index-rebuild) | PASS |
| 23 | F3 | creating an app returns AppKey + one-time AppSecret (sk_…) | PASS |
| 24 | F3 | AppSecret is returned only once; detail/list never expose it and the DB stores AES-GCM ciphertext | PASS |
| 25 | F3 | valid AppKey HMAC-SHA256 signature → 200 signed ping with app identity | PASS |
| 26 | F3 | replaying the same valid nonce/timestamp/signature is rejected with 401 | PASS |
| 27 | F3 | tampered signature is rejected with 401 | PASS |
| 28 | F3 | timestamp outside the ±300s window is rejected with 401 | PASS |
| 29 | F3 | disabled app rejects formerly valid signatures (401) | PASS |
| 30 | F3 | rotating AppSecret invalidates the old secret and returns a new one that works | PASS |
| 31 | F3 | per-AppKey Redis fixed-window rate limit: first 3 calls pass with decreasing X-RateLimit-Remaining, 4th returns 429 + Retry-After | PASS |
| 32 | F3 | the rate counter is really stored in Redis (open:rl:* key reaches 4) | PASS |
| 33 | F3 | OAuth2 authorization_code → access token → bearer userinfo works | PASS |
| 34 | F3 | OAuth access tokens are stored only as SHA-256 hashes (plaintext never persisted) | PASS |
| 35 | F3 | authorization code is single-use: second exchange is rejected (401) | PASS |
| 36 | F3 | open platform management requires open:app:list (reader gets 403) | PASS |
| 37 | F3 | open platform writes are audited via @AuditLog(module=open) | PASS |
| 38 | F4 | creating a webhook subscription returns a one-time whsec_ signing secret | PASS |
| 39 | F4 | webhook secret is not returned again and is stored as AES-GCM ciphertext | PASS |
| 40 | F4 | a committed customer.created event immediately creates a webhook delivery HTTP request | PASS |
| 41 | F4 | webhook request carries X-Webhook-Signature = sha256 hex(HMAC(secret, timestamp + "." + rawBody)) | PASS |
| 42 | F4 | webhook payload contains the event id/type/aggregate id/title and no secret header leaks | PASS |
| 43 | F4 | first failed delivery is logged PENDING with attempts=1, HTTP 500, nextRetryAt set | PASS |
| 44 | F4 | manual retry #1 re-attempts (2nd HTTP 500) and increments attempts to 2, still PENDING | PASS |
| 45 | F4 | manual retry #2 gets HTTP 200 → SUCCESS, attempts=3, deliveredAt set | PASS |
| 46 | F4 | retry #2 uses a fresh timestamp and a correct signature over the same payload | PASS |
| 47 | F4 | an already-SUCCESS delivery cannot be manually retried again (400) | PASS |
| 48 | F4 | delivery logs keep one row with final SUCCESS state and all 3 attempts | PASS |
| 49 | F4 | the delivery outcome is persisted (status/attempts/http/delivered_at) | PASS |
| 50 | F4 | a disabled webhook subscription receives no new delivery | PASS |
| 51 | F4 | webhook create/retry/disable writes are audited | PASS |
| 52 | F5 | published KB document enters the index; reader finds it by full-text search, outsider gets 0 hits (space ROLES) | PASS |
| 53 | F5 | reader can read the document content directly; outsider gets 404 for doc, list and space | PASS |
| 54 | F5 | knowledge-base 越权不可见: outsider gets 404 for private space/doc/docs list and the tree list hides the space | PASS |
| 55 | F5 | document-level RESTRICTED visibility works: outsider cannot search/list/read it, reader can | PASS |
| 56 | F5 | reader without kb:doc:edit cannot modify a document (403) | PASS |
| 57 | F5 | a draft is not readable by a read-only outsider and is not indexed | PASS |
| 58 | F5 | publish creates version 1 with status PUBLISHED and immediately indexes it | PASS |
| 59 | F5 | editing a published document returns it to DRAFT and removes it from the search index | PASS |
| 60 | F5 | re-publishing creates v2 and re-indexes the updated content | PASS |
| 61 | F5 | version history lists newest first: v2 with updated content then v1 with original content | PASS |
| 62 | F5 | rollback to v1 appends new published version v3 (content of v1), history stays [3,2,1] | PASS |
| 63 | F5 | after rollback the search index serves v1 content and no longer returns the v2 content | PASS |
| 64 | F5 | the version table is append-only: 3 rows persisted for the document | PASS |
| 65 | F5 | changing a space to ROLES re-indexes published docs: reader finds it, outsider loses both search and direct read | PASS |
| 66 | F5 | audit log records KB writes (space-create, doc-create, doc-publish, doc-rollback, space-update) | PASS |
| 67 | F5 | KB content is indexed in search_document with doc_type=KB_DOC and permission kb:doc:read | PASS |
| 68 | F5 | rebuild contributor knowledge-base restores published docs while keeping private/restricted filtering | PASS |

Meta: keyword=`S121PFLM7`, appId=`2136118864476315650`, webhookId=`2136118866250506241`, docId=`2136118875167596545`. Secrets are intentionally not recorded.
