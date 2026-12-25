# Engineering audit — Social Sphere

Review date: 2026-12-22. Changes are local on `portfolio/engineering-review`. No source files were deleted, no history was rewritten, and nothing was pushed or deployed. See [INVENTORY.md](INVENTORY.md) for the original tracked-file list and metadata-only history scan.

The review combines whole-tree text scanning, source inspection, and focused regression tests. It does not establish that every business workflow works, that all security issues have been found, or that the application is production-ready. No real user data or live third-party credentials were used in tests.

## Proposed changes

- Bind to loopback by default; configure host and port through environment variables.
- Compile from source into ignored `build/classes`, including when the run script is invoked from another directory.
- Use a single request executor so mutable maps, lists, and sets are not accessed concurrently by twelve workers.
- Bound form bodies at 64 KiB, return 400 for malformed input, avoid exposing exception messages, and close exchanges.
- Reject empty/one-character profile names before they can break avatar rendering.
- Add black-box HTTP tests and JDK 17/21 CI definitions.

## Open findings

| Priority | Evidence | Remaining work |
| --- | --- | --- |
| High | `User.privacy` is only stored/rendered; feed/people/nearby queries do not enforce it | Define and test visibility semantics before claiming privacy controls. |
| High | Seeded public accounts; all users/posts/sessions stored in memory | Keep the app a local demo. Real use requires persistent storage, migrations, and removing seeded credentials from the production path. |
| High | Session map has no server-side expiry; forms lack CSRF tokens | Implement expiry, secure production cookies, CSRF protection, and rate limits. SameSite=Lax is not presented as complete CSRF protection. |
| Medium | Single request executor and unbounded data growth | Concurrent mutation is avoided at a throughput cost. Add request deadlines, aggregate limits, and pagination before enabling remote access. |
| Medium | User-provided coordinates and media URLs | Validate finite/ranged coordinates and URL schemes; clarify consent and remote-media policy. |
| Medium | One class contains routing, data model, HTML, and ranking | Extract components when adding persistence or new features; avoid introducing framework complexity solely for a portfolio. |
| Low | Eight `out/*.class` files are tracked | Retained pending explicit removal approval. New builds/tests never depend on them. |

## Dependencies and verification

- No third-party Java libraries or build-tool dependencies. Runtime dependencies are the JDK plus remote media used by the browser.
- Local JDK 26.0.1 compiled the source with `--release 17`.
- **11 HTTP tests passed**: registration/login/logout, wrong password, protected redirects, post CRUD, owner checks, HTML escaping, group creation, profile validation, malformed/oversized forms, and main-page rendering.
- Tests use temporary class output and synthetic accounts. They establish no throughput, uptime, privacy, or production-security claim.
- JDK 17/21 CI matrix and visual/browser behavior have not been run remotely or visually verified.
