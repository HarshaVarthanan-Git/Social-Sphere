# Social Sphere

A Java social-network prototype built with the JDK HTTP server and server-rendered HTML. It demonstrates social interactions without a framework or external database.

## Features

- Registration, sign-in, session cookies, and logout.
- Posts with text and media URLs, editing/deleting own posts, likes, comments, and shares.
- Profile editing, following, groups, and group membership.
- A feed ordered by a heuristic combining follows, interests, interactions, and distance.
- Nearby discovery from stored coordinates. No machine-learning service is used.

## Architecture

```mermaid
flowchart LR
  Browser --> HTTP[JDK HttpServer / Router]
  HTTP --> Handlers[SocialSphere handlers and HTML renderers]
  Handlers --> Store[(In-memory Store)]
```

`src/SocialSphere.java` contains the router, handlers, renderers, nested models, and in-memory store. `src/Password.java` isolates password hashing and verification. The server uses one request executor to keep mutable collections consistent. This is a deliberate small-demo tradeoff. `scripts/run.sh` compiles into ignored `build/classes`; checked-in `out/*.class` files are retained but never used by the script or tests.

The store contains users, posts, comments, follows, likes, groups and sessions. There is no HTTP API schema: the application serves HTML and accepts form posts at routes such as `/posts`, `/profile` and `/groups`.

## Prerequisites and setup

JDK 17+ with `java` and `javac` on PATH. There are no Maven/Gradle or third-party Java dependencies.

```sh
sh scripts/run.sh
# Optional host/port override:
HOST=127.0.0.1 PORT=9090 sh scripts/run.sh
```

Open `http://127.0.0.1:8080`. `.env.example` documents process variables; it is not loaded automatically. The login page offers explicitly seeded demonstration accounts, or you can register a synthetic account. All data is lost when the process stops.

## Tests

With Python 3.9+ and a JDK:

```sh
python3 tests/http_test.py
```

The suite compiles source with `--release 17` into a temporary directory, starts the real HTTP server on an ephemeral loopback port, and exercises registration, authentication, post ownership/CRUD, escaping, groups, malformed/oversized forms, and page rendering. It does not use external media services.

## Known limitations

- In-memory data and sessions disappear on restart; there is no persistence or pagination.
- Privacy choices are stored but do not enforce feed/people/nearby visibility.
- Cookie lifetime is not matched by server-side expiry. There are no CSRF tokens, rate limits, or production TLS configuration.
- The single request executor avoids concurrent collection mutation but makes slow requests block others. Request bodies are capped at 64 KiB; connection deadlines and aggregate resource limits remain necessary.
- Seeded accounts are public demo accounts. Do not expose this prototype as a real social service.
- Media URLs cause the browser to contact third parties; the application does not store or moderate media.

## Review and validation

See [audit findings](docs/AUDIT.md) and the [source/history inventory](docs/INVENTORY.md) for evidence, unresolved risks, and verification boundaries. CI definitions are included, but no GitHub Actions run has occurred for this local branch. No deployment or production-readiness claim is made.

## Screenshot

![Feed with seeded demonstration accounts](docs/screenshots/feed.png)
