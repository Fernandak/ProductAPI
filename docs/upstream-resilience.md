# PA-04 — Upstream failure contract

DEC-013, refs #3. Stacked on PR #5 because it already externalizes the Feign URL, fixes the update payload, and introduces the isolated WireMock dependency. Review this delta against that branch; integrate only after the parent PR has separate human approval. No automatic merge or rebase.

Defaults: 2 s connect and 5 s read timeout (milliseconds, configurable); no automatic Feign retries, including writes. Feign payload logging disabled. Fixed sanitized messages and status-only failure logs. Upstream 404 maps to 404, 400/422 to 400, 409 to 409, 429/503 to 503, other HTTP errors to 502; timeout to 504, transport unavailable to 503, decoding failure or absent result to 502. Error responses use Spring ProblemDetail and never include the upstream error body. Successful results are preserved, including an empty list.

A timed-out mutation has an unknown outcome: clients must not retry automatically. Reconciliation/idempotency keys and distributed observability are follow-up work; the upstream may be a simulation and no persistence guarantee is claimed. Existing dependency versions unchanged. This patch validates decodability and presence, not the complete external business schema. No external service contacted during tests. No production deployment or issue closure.
