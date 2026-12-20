# SearchHub Product Search

## 1. What this is

A local product search service built from the search-only parts of the SearchHub specification:

- **Backend (`backend/`)**: Spring Boot 3.5.16 (Java 21) API backed by MongoDB 7, exposing a public `GET /api/products/search` endpoint.
- **Frontend (`frontend/`)**: React + Vite + Bootstrap 5 search page calling the API through Vite's `/api` dev proxy.
- **Database and scripts (`docker-compose.yml`, `scripts/`)**: MongoDB 7 container, deterministic 50,007-document seed script with indexes, benchmark script, and `explain("executionStats")` script.

Login, JWT, roles, the visibility `PATCH` endpoint, and deployment are out of scope for this submission.

## 2. Prerequisites

- Java 21 (verified with OpenJDK 21 / Eclipse Adoptium 21.0.13.1)
- Maven (verified with 3.10.3)
- Node.js 22 (verified with v22.24.0) and npm (verified with 10.9.9)
- Docker with Compose v2 (Docker Desktop on Windows)

## 3. Quick start

All commands assume the repository root as the working directory.

Start MongoDB (bound to `127.0.0.1:27017`):

```powershell
docker compose up -d
```

Seed the 50,007 documents and create both compound indexes (the seed script is the single source of truth for indexes):

```powershell
docker compose cp scripts/seed.js mongo:/tmp/seed.js
docker compose exec mongo mongosh --quiet /tmp/seed.js
```

Expected final output from `seed.js`:

```text
Seeded catalog.products: total=50007, active=47506
Indexes: _id_, idx_active_nameKey_id, idx_active_category_nameKey_id
```

Run the backend and the frontend in separate terminals; both commands keep running.

Build and start the backend (`http://localhost:8080`):

```powershell
mvn -f backend\pom.xml package -DskipTests
java -jar backend\target\catalog-search-0.1.0-SNAPSHOT.jar
```

Install dependencies and start the frontend (`http://localhost:5173`):

```powershell
cd frontend
npm ci
npm run dev
cd ..
```

## 4. API reference

### `GET /api/products/search`

Public endpoint returning only active products (`active = true`), sorted by `nameKey` ascending then `_id` ascending, paginated in MongoDB.

| Parameter | Default | Rules |
|---|---|---|
| `q` | empty | Trimmed, lowercased with `Locale.ROOT`, max 80 UTF-16 code units after trimming. Literal prefix match against `nameKey` (regex characters are literal). Blank matches all active products. |
| `category` | empty | Trimmed. Empty or whitespace-only means all categories. Otherwise exact case-sensitive match: `TOOLS`, `OFFICE`, or `ELECTRONICS`. |
| `page` | `0` | ASCII digits only (`[0-9]+`), integer `0` to `1000` inclusive. Explicit empty `page=` returns `400`. |
| `size` | `20` | ASCII digits only (`[0-9]+`), integer `1` to `100` inclusive. Explicit empty `size=` returns `400`. |

Example request (`curl.exe` on Windows PowerShell, not the `curl` alias):

```powershell
curl.exe -s "http://localhost:8080/api/products/search?q=alpha&category=TOOLS&page=0&size=2"
```

Example `200 OK` response:

```json
{
  "items": [
    { "id": "FIX-001", "name": "Alpha Drill", "category": "TOOLS", "priceCents": 10000 },
    { "id": "FIX-002", "name": "Alpha Drill", "category": "TOOLS", "priceCents": 12000 }
  ],
  "page": 0,
  "size": 2,
  "total": 3,
  "totalPages": 2
}
```

Example special-character request (`+` must be URL-encoded as `%2B`):

```powershell
curl.exe -s "http://localhost:8080/api/products/search?q=A%2BB"
```

Example out-of-range valid page (`page=2` when `total=3, size=2`) returns `200 OK` with `"items": []` and unchanged `total` (`3`) and `totalPages` (`2`). When there are no matches, `total` and `totalPages` are both `0`.

Example `400 Bad Request` response (invalid input never returns `500`):

```json
{ "error": "category must be one of TOOLS, OFFICE, ELECTRONICS" }
```

Only public fields (`id`, `name`, `category`, `priceCents`) are returned; `nameKey`, `active`, and MongoDB internal fields are never exposed.

## 5. Tests

### Unit tests (no Docker needed)

Runs `SearchQueryParserTest` (30 pure JUnit 5 tests covering query normalization, max length, category allowlist, strict ASCII digit parsing, `page`/`size` bounds, code-point `upperBound` including supplementary characters and `U+10FFFF`, and `totalPages`):

```powershell
mvn -f backend\pom.xml test
```

### Integration tests (requires Docker running)

Runs `ProductSearchApiIT` via Maven Failsafe against a disposable Testcontainers `mongo:7` container seeded with the 7 fixtures plus 25 generated items (independent of your local Compose database). Covers A3–A7, regex metacharacters, 81-space `q`, blank `category`, public fields only, `FIX-004` exclusion, and index-independent tie-break sorting:

```powershell
mvn -f backend\pom.xml verify
```

On Windows, stop the running Spring Boot JAR before running `mvn verify`; otherwise the Maven repackage step can fail trying to rename the locked JAR file.

### End-to-end tests (Playwright)

Requires the full stack already running: MongoDB seeded with all 50,007 documents, backend on `http://localhost:8080`, and Vite on `http://localhost:5173`.

Run the 3 read-only Playwright journeys (search/filter/paging reset, rapid-typing debounce and stale-response race, empty and 500 error states):

```powershell
cd frontend
npx playwright install chromium
npm run test:e2e
cd ..
```

`npx playwright install chromium` only needs to be run once. Override the base URL with `E2E_BASE_URL` if needed (default `http://localhost:5173`).

## 6. Design decisions

- **Lexicographic range query on `nameKey` instead of regex.** Prefix matching uses `nameKey >= prefix` and `nameKey < upperBound(prefix)`, where `upperBound` increments the last Unicode code point (skipping the UTF-16 surrogate gap and trailing `U+10FFFF`). I considered an escaped regex, but chose the range query because it gives exact index bounds and needs no escaping logic.
- **Database-level filtering, sorting, and pagination.** `active = true`, optional `category`, `nameKey` bounds, `sort(nameKey asc, _id asc)`, `skip`, and `limit` all execute in MongoDB via `MongoTemplate`. No `findAll`, Java-side sorting, or client-side paging.
- **Indexes defined in one place only.** Both compound indexes — `{ active: 1, nameKey: 1, _id: 1 }` and `{ active: 1, category: 1, nameKey: 1, _id: 1 }` — live only in `scripts/seed.js`, and `spring.data.mongodb.auto-index-creation` is `false`.
- **Exact count vs. deep skip trade-offs.** `countDocuments` scans matching index entries with zero document fetches; on broad queries (`q=item`), it dominates latency compared to `find` (`20` keys/docs). Deep `skip` walks skipped index keys linearly without fetching documents; capping `page <= 1000` bounds that cost for this lab.
- **DTO mapping.** `ProductSearchService` loads `ProductDocument` and maps explicitly to `ProductDto` (`id`, `name`, `category`, `priceCents`) so internal fields cannot leak.
- **Validation and error handling.** Controller parameters are declared as raw `String`s so invalid values like `size=abc` or explicit empty `size=` go through `SearchQueryParser` (pure Java, no Spring) and return HTTP `400` with `{"error": "..."}` via `ApiExceptionHandler`.
- **Frontend state and race safety.** Typing is debounced by 300 ms, while category changes apply immediately (flushing the current input). The debounced `q` update and `page: 0` reset happen in a single `setSearch(...)` state update so typing from a later page never sends a stray request for the old query on page 0. Each request uses both an `AbortController` and an incrementing `requestIdRef` guard so aborted or stale responses never overwrite state, set errors, or clear a newer request's loading flag.

## 7. Assumptions

- **Fixture prices for `FIX-003` to `FIX-007`.** The spec example only lists prices for `FIX-001` (`10000`) and `FIX-002` (`12000`). Deterministic values used in `scripts/seed.js` and `ProductSearchApiIT`: `FIX-003: 15000`, `FIX-004: 9900`, `FIX-005: 2500`, `FIX-006: 2900`, `FIX-007: 1200`.
- **Generated items.** 50,000 items use zero-padded IDs (`ITEM-00001`..`ITEM-50000`) and names (`Item 00001`..`Item 50000`) so lexicographic `_id` order matches numeric order, rotating across `TOOLS`, `OFFICE`, and `ELECTRONICS`.
- **Inactive ratio.** Every 20th generated item (`i % 20 === 0`) is inactive (`2,500` inactive generated + `FIX-004` = `2,501` inactive, `47,506` active out of `50,007`).
- **Explicit empty numeric params.** Omitting `page` or `size` uses the defaults (`0` and `20`), whereas explicitly passing `page=` or `size=` returns `400`.
- **ASCII digits only.** `page` and `size` accept only `[0-9]+` before `Integer.parseInt`, rejecting `"+1"` and non-ASCII digits such as `"٣"` while allowing leading zeros like `"01"` (parsed as `1`).
- **`q` length measurement.** Measured after `trim()` in Java UTF-16 code units (`String.length()`).
- **Prefix ordering.** `upperBound` increments Unicode code points to match MongoDB's UTF-8 byte order (default binary collation).

## 8. Performance

Measured across 3 consecutive warmed runs (5 warm-up + 60 sequential requests each) against the same packaged Spring Boot JAR (default `INFO` logging) and the 50,007-document seed:

- **`broad-prefix (q=item, size=20)`**: p50 `28.08–35.52 ms`, p95 `32.61–57.81 ms` (spec diagnostic goal: `p95 <= 200 ms`).
- **`prefix-and-category (q=item&category=TOOLS, size=20)`**: p50 `16.75–18.01 ms`, p95 `21.27–41.29 ms`.
- **`deep-page (page=1000&size=100)` vs. `page-0-baseline (page=0&size=100)`**: p50 `49.73–53.47 ms` vs. `28.12–34.26 ms` (`~1.6×–1.8×` slower within each run).

Full environment details, all three raw benchmark outputs, `explain("executionStats")` output, and trade-off notes are in [docs/PERFORMANCE.md](docs/PERFORMANCE.md).

## 9. Known limitations and what I'd do with more time

- **`count` and `find` are two separate queries** (not atomic). Under concurrent writes, `total` and `items` could briefly disagree.
- **Out-of-range valid pages still execute `find`.** Skipping `find` when `total == 0` or `skip >= total` would avoid the deep-page index walk; that optimization was intentionally left out here.
- **No catch-all exception handler.** Unexpected failures (such as MongoDB being unreachable) fall back to Spring Boot's default error JSON instead of `{ "error": "..." }`.
- **Duplicated `MAX_PAGE`.** `MAX_PAGE = 1000` is defined independently in `SearchQueryParser` and `frontend/src/App.jsx`.
- **E2E scope.** Playwright runs on Chromium only and depends on the full 50,007-document seed (asserting totals such as `2376` and `2375` pages). It does not yet cover HTTP `400` error text, `A+B` through the browser, the `MAX_PAGE` cap message, or mobile viewports.
- **Larger catalogs.** With more data, I would replace offset `skip` with keyset/cursor pagination on `(nameKey, _id)` and consider cached or approximate/capped counts instead of exact `countDocuments` on broad queries.
- **Out of scope per the brief.** Authentication/RBAC, rate limiting, TLS, database authentication, and observability/metrics.

## 10. AI usage and verification

Gemini Helium wrote most of the application code, tests, scripts, and documentation.
I reviewed and approved or changed each plan, made the technical decisions, ran the commands and builds, verified the results, and handled the final submission.
