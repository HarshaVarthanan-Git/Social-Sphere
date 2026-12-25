# Source and history inventory

Baseline: `a2de7b391b2486a4985b256eb2409178153fcb95`.

All 11 tracked files were inventoried; all text blobs across 2 reachable commits were scanned for credential-shaped literals. Application source was additionally inspected for routes, database access, authentication, output rendering, imports, and external services. This is a static review plus the tests documented in AUDIT.md, not a penetration test or proof that no secrets exist. Binary documents were classified without reproducing their contents; deleted/unreachable remote objects and external branches not fetched are outside scope.

| Original tracked path | Bytes in proposed tree | Classification |
| --- | ---: | --- |
| `README.md` | 3355 | source/configuration |
| `out/SocialSphere$Comment.class` | 1490 | generated binary (retained) |
| `out/SocialSphere$Group.class` | 738 | generated binary (retained) |
| `out/SocialSphere$Password.class` | 2338 | generated binary (retained) |
| `out/SocialSphere$Post.class` | 1272 | generated binary (retained) |
| `out/SocialSphere$Router.class` | 4062 | generated binary (retained) |
| `out/SocialSphere$Store.class` | 8686 | generated binary (retained) |
| `out/SocialSphere$User.class` | 1039 | generated binary (retained) |
| `out/SocialSphere.class` | 35397 | generated binary (retained) |
| `scripts/run.sh` | 188 | source/configuration |
| `src/SocialSphere.java` | 49964 | source/configuration |

## Metadata-only findings

No credential-shaped literal matched this limited pattern scan. This is not a clean bill of security.
