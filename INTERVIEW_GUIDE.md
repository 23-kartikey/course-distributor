# Course Distributor: Technical Study Guide

This guide describes the repository as implemented. The backend has six passing unit tests; PostgreSQL and Redis integration, Docker startup, and load results were not verified in the current environment.

## Introductions

**30 seconds.** Course Distributor is a Spring Boot and React course catalog with JWT login, PostgreSQL enrollment records, limited seats, and Redis course-detail caching. Enrollment uses a transaction, a unique student/course constraint, and a versioned course counter so concurrent requests cannot silently overwrite each other.

**Two minutes.** A user registers with a BCrypt-hashed password and receives a signed JWT. Spring Security checks that token on protected routes. The public course list is paged; course detail follows cache-aside. An authenticated student enrolls through a service that reads PostgreSQL, rejects active duplicates or full courses, updates an `enrollment` row and course count, then flushes and commits. Hibernate's `@Version` prevents lost updates, and conflicts retry in a fresh transaction at most fifteen times. Redis is evicted after successful changes. Flyway migrates existing join-table enrollment data. Actuator exposes health and metrics. Docker Compose defines the app, PostgreSQL, Redis, and frontend, although container startup has not been verified here.

**Five-minute walkthrough.** Begin at `SecurityConfig` and `JwtAuthenticationFilter`: the API is stateless and uses the database user ID in the token. Continue to `EnrollmentController`: the request never supplies a student ID; the principal supplies it. `EnrollmentService` opens a `TransactionTemplate` transaction for each attempt, checks student and course existence, handles an existing active or cancelled row, checks capacity, increments the course counter, and flushes. The `course.version` column makes simultaneous updates conflict. A loser rolls back and rereads fresh state; permanent errors return 409 or 404. The `enrollment` table's unique key and foreign keys add database protection. `CourseCache` stores only a public course DTO for 30 seconds and falls back to PostgreSQL on Redis failure. The frontend sends bearer tokens and shows seats, enrollment, and likes. Flyway version 2 copies historical rows. The design favors simple single-database consistency; no distributed lock is required.

**Problem.** A direct many-to-many link cannot represent timestamp/status and does not itself enforce capacity. A read-then-insert under concurrent HTTP threads can overbook unless the database serializes the relevant decision.

**Reading order.** `V2__enrollments.sql` → `Course` and `Enrollment` → `EnrollmentRepository` → `EnrollmentService` → `EnrollmentController` → `SecurityConfig` and JWT classes → `CourseService` and `CourseCache` → React `CourseCard` → tests.

## Implementation walkthrough

### Enrollment and migration

The original `course_students` join table had no status, timestamp, count, or capacity. Flyway V2 adds `course.capacity`, `enrolled_count`, and `version`, creates `enrollment`, copies distinct legacy pairs as ACTIVE, and computes counts. Its unique key enforces one row per student/course; cancelled rows can be reactivated. To build this from scratch: define constraints first, map the entity with lazy references, write a service transaction, flush before returning, then simulate two requests on the last seat against PostgreSQL. The operation is O(1) indexed lookups and writes per attempt, excluding database contention and index maintenance. A rare conflict adds up to fifteen more attempts. Failure of any SQL statement rolls back both row and counter. The migration should be dry-run on a copy of a real database before deployment; that was not possible here.

### Optimistic locking and transactions

`Course.version` is checked in the SQL UPDATE predicate. If two transactions read version 4, the first changes it to 5; the second updates zero rows and Hibernate reports a conflict. `EnrollmentService.enroll` catches Spring's optimistic-lock exception *outside* the `TransactionTemplate`; calling `execute` again starts a new transaction and persistence context. Retrying within a failed transaction would reuse a rollback-only context and stale entity state. Cancellation uses the same pattern. A permanent duplicate/full/missing result is never retried. Alternatives: `SELECT ... FOR UPDATE` via pessimistic locking, or a single conditional SQL `UPDATE course SET enrolled_count=enrolled_count+1 WHERE enrolled_count<capacity` plus row insert in one transaction. Pessimistic locking may have steadier performance on one extremely popular course, but forces waiting. Java `synchronized` fails across two server processes and cannot protect direct database writers. The database's READ COMMITTED isolation permits non-repeatable reads and phantoms in general; the version check and unique constraint protect this specific invariant. Locks are held for the duration of database updates; transactions touch one course to reduce deadlock risk. PostgreSQL MVCC stores row versions and supplies statement snapshots; UPDATE still coordinates concurrent row writers.

### Cache and query path

`CourseService.getCourse` asks `CourseCache.get` for `course:v1:{id}`. On miss it loads a course by primary key, maps to a public DTO, and sets a TTL. It never caches a user profile or enrollment decision. Redis errors are caught, counted, and cause a database read. Successful enrollment/cancellation evicts after the transaction returns. A failed eviction allows stale display until TTL, so the browser's seat count is informative only. A cold burst can send multiple DB queries because there is no single-flight stampede protection; a primary-key read with 30-second TTL was chosen over distributed coordination. The list endpoint uses database pagination and optional substring search; it does not load all courses. The lower-name B-tree index does not accelerate leading-wildcard substring search. For a large catalog, measure `EXPLAIN (ANALYZE, BUFFERS)` before adding `pg_trgm` and a GIN index. No plan or measured speedup is claimed.

### Authentication and authorization

`AuthServiceImpl` hashes registration passwords with BCrypt. At login, Spring's authentication manager verifies credentials and `JwtTokenProvider` signs a JWT whose subject is the user ID and whose expiry is configured. `JwtAuthenticationFilter` verifies signature/expiration and looks up the current user on each request. Spring Security makes protected routes require authentication. `EnrollmentController` uses the principal's ID; `/me` cancellation cannot target someone else. The legacy two-ID like route checks ownership, while the simpler one-ID route derives identity. Every authenticated user can currently create a course; role-based instructor approval is *not* implemented. To build this independently, configure a stateless filter chain, a `UserDetailsService`, BCrypt, a strong external secret, bearer token parsing, a 401 entry point, owner checks, and 403 handling. JWT is signed, not encrypted: do not put secrets in its payload. Local-storage tokens can be stolen by XSS. Invalid tokens must never be logged.

### API, frontend, observability, seeding, and Docker

Course create preserves the multipart endpoint and accepts optional capacity. Author-only PUT and DELETE use a transaction and evict course detail after commit; deletion is rejected while enrollment rows or likes reference the course. Public list accepts `page`, `size`, `search`, and allowed sort fields; size is capped at 50. Error advice maps business errors and authentication failures to meaningful statuses. React's Axios client adds bearer tokens, clears expired tokens on 401, and provides loading/error states. The browser does not yet fetch membership, so after reload its enrollment button may say “Enroll” for an already enrolled student; the server returns 409 safely. Micrometer counters cover enrollment outcomes, conflicts, retries, and cache behavior; standard HTTP timers report latency without user-ID labels. `DemoSeeder` is disabled by default and creates repeatable sample users, courses, and one enrollment only when `DEMO_SEED_ENABLED=true` and `DEMO_PASSWORD` is set. Compose uses named PostgreSQL and uploads volumes and localhost-only host ports. The database volume must not be deleted during development.

## Computer science connections

**Java and OS.** Entities and services demonstrate OOP and dependency injection: controllers depend on services, services on repository interfaces. Exceptions distinguish permanent business failures from retryable version conflicts. Sets in the original like relationship avoid duplicate in-memory entries; database uniqueness is still necessary across threads. Each HTTP request usually runs on a server thread in one JVM process. Scheduling may interleave reads and writes, creating a race in the seat-allocation critical section. The database provides atomicity and mutual exclusion at the row update; Java `synchronized` would cover only one process. A DB call blocks its request thread and occupies a pool connection. Multiple processes or instances share PostgreSQL constraints and version checks. Neither thread safety nor correctness follows merely from using `@Transactional`.

**DBMS.** Atomicity means enrollment and count commit or roll back together. Consistency means SQL constraints and application checks maintain invariants. Isolation determines which concurrent changes are visible. Durability comes from PostgreSQL's commit machinery, subject to its deployment and storage configuration. READ COMMITTED prevents dirty reads but allows non-repeatable reads and phantoms; optimistic version checks guard the course update. Foreign keys protect identity references. The unique pair prevents duplicate active rows and duplicate cancelled rows. The schema normalizes enrollment as its own relation; capacity and count are denormalized for fast availability and must stay transactionally synchronized. B-tree indexes speed selective equality/range probes, while every insert/update pays index maintenance. A composite index's leftmost column matters. `EXPLAIN ANALYZE` is the way to observe real plan, rows, buffers, and timings. Lazy JPA associations avoid unnecessary eager loading, but mapping `author.id` for each course should be checked for N+1 selects with SQL logging on a real database. A connection pool caps simultaneous database sessions; exhausting it increases wait time.

**Networks.** Browser and API speak HTTP over TCP, ideally HTTPS/TLS outside localhost. REST paths identify resources; status codes distinguish success, auth failure, missing resources, and conflicts. Every JWT request sends an Authorization header; this differs from cookie-based auth and avoids server session storage. CORS controls browser cross-origin access, not API authorization. Network latency makes every extra DB/Redis round trip visible. Redis timeouts are set to 500 ms to limit impact. HTTP, database, and Redis connections should be pooled by their respective clients. A load balancer can distribute stateless API requests, but all instances must share the same PostgreSQL and JWT secret and must handle cache invalidation.

**System design.** This is a modular monolith with horizontal scaling potential at the API tier. Read-heavy detail is cached; write-heavy enrollment remains in PostgreSQL. Cache-aside trades occasional misses and stale display for simple failure behavior. TTL is time-based eviction; explicit deletion improves freshness after writes. Cache stampedes occur when many misses arrive together. A larger catalog might use request coalescing, jittered TTL, or prewarming after measurement. Two instances can compete safely because the version predicate and constraints live in PostgreSQL. Database contention remains a bottleneck for one hot course. Fault tolerance is partial: Redis outage degrades latency; PostgreSQL outage blocks enrollment. There is no queue, distributed lock, or eventual consistency for seat allocation.

## Project-specific interview questions

1. **What happens on the last seat?** Both requests may read the same count, but only one versioned course update commits. The loser retries, sees full, and receives 409.
2. **Why is `@Transactional` alone insufficient?** READ COMMITTED transactions can each read a free seat before either commits; a concurrency control mechanism is still required.
3. **How does `@Version` work?** Hibernate updates by ID and old version, increments the version, and reports zero updated rows as a conflict.
4. **Why not `synchronized`?** It does not coordinate separate JVMs or SQL clients; PostgreSQL does.
5. **What happens on conflict?** The attempt rolls back, the service counts it, and runs a fresh transaction up to fifteen more times.
6. **Why a fresh transaction?** The failed transaction is rollback-only and its entity snapshot is stale.
7. **What if two application instances enroll?** Both share the same database version column and unique constraints, so the same rule applies.
8. **What stops duplicate enrollment?** The service checks active rows and the unique `(student_id,course_id)` constraint is the final guard.
9. **Why keep cancelled rows?** They preserve enrollment history and allow reactivation without a second pair row.
10. **How is capacity released?** Cancellation changes status and decrements the same versioned course within one transaction.
11. **Can a failed transaction leave a count increment?** PostgreSQL rolls back both enrollment and course update; the unit test does not prove this against a real DB yet.
12. **Why is Redis not authoritative?** Cache entries can be stale or unavailable; only the transactional PostgreSQL row determines a seat.
13. **What if eviction fails?** Course detail can show an old count until its configured TTL expires; enrollment remains correct.
14. **What if Redis is down?** `CourseCache` catches errors and reads PostgreSQL, increasing read load and latency.
15. **What is a cache hit here?** A successful `GET course:v1:{id}` yields the public DTO without a course SELECT.
16. **What is a cache miss?** The service queries PostgreSQL, then best-effort stores the DTO with TTL.
17. **Why cache-aside over write-through?** It keeps writes independent of Redis; callers populate only requested detail records.
18. **What is a stampede?** Many concurrent misses query PostgreSQL before one cache fill becomes visible; no coalescing exists yet.
19. **How does MVCC work here?** PostgreSQL gives statements a snapshot of committed row versions; competing updates still coordinate on the row.
20. **Which isolation level is used?** The database default READ COMMITTED, with explicit version and unique checks for the enrollment invariant.
21. **Are dirty reads possible?** PostgreSQL READ COMMITTED does not expose uncommitted data.
22. **Can non-repeatable reads occur?** Yes, separate statements in one READ COMMITTED transaction may observe a newer committed row.
23. **Can phantoms occur?** Yes, a repeated predicate can find newly committed rows; the unique key protects duplicate enrollment.
24. **What is a lost update?** One writer overwrites another's count; the course version predicate rejects the stale writer.
25. **When choose pessimistic locking?** Sustained high conflict on one course may make serial waiting cheaper than repeated optimistic aborts.
26. **What is the deadlock risk?** Transactions locking multiple resources in different orders can deadlock; enrollment modifies one course and one pair row.
27. **What does the check constraint do?** It rejects negative counts and counts above capacity even if an application bug reaches SQL.
28. **Why a foreign key?** It prevents enrollments referencing deleted or nonexistent users/courses.
29. **Why an enrollment entity?** It stores status and timestamp and supports explicit constraints and cancellation.
30. **Why retain `course_students`?** V2 copies historical rows, then leaves the old table in place to avoid destructive migration.
31. **What does Flyway baseline do?** It marks a preexisting nonempty schema at version 1, then applies version 2; a fresh DB applies both.
32. **What migration risk remains?** Actual legacy schema may differ from assumptions; test V2 against a backup before production.
33. **Why B-tree indexes?** Equality and ordered probes on selective columns are efficient, usually logarithmic plus result scanning.
34. **Why can indexes slow writes?** Every changed indexed value requires additional index maintenance and storage.
35. **Why a composite enrollment index?** `(course_id,status)` supports counting active rows for one course; leftmost order matters.
36. **Does the lower-name index speed substring search?** Generally no for `%term%`; measure a trigram index if catalog size warrants it.
37. **How would you analyze a query?** Run `EXPLAIN (ANALYZE, BUFFERS)` on representative data and compare actual rows, time, and I/O.
38. **What is N+1?** Loading N courses then issuing one author query each; this DTO mapping needs real SQL-log verification.
39. **Why paginate?** It bounds rows, serialization work, and response size; this API caps page size at 50.
40. **How is a password stored?** As a BCrypt hash with per-hash salt, never plaintext in the user table.
41. **What is a JWT?** A signed header, payload, and signature; this app uses user ID as subject and an expiry claim.
42. **Is JWT encrypted?** No. Clients can decode payload; signature protects integrity, not secrecy.
43. **How is expiry enforced?** JJWT parsing validates expiration during bearer-token validation.
44. **What does the filter do?** It reads Authorization, validates the JWT, resolves user details, and sets the security context.
45. **Authentication versus authorization?** Authentication establishes the user; ownership checks decide which resources that user may modify.
46. **Who may cancel enrollment?** Only the authenticated user's `/me` enrollment; there is no arbitrary student ID parameter.
47. **Who may create courses?** Currently any authenticated user; instructor-only RBAC is a known future improvement.
48. **Why 401 versus 403?** 401 means no valid authentication; 403 means an authenticated user is forbidden, such as mismatched legacy like ID.
49. **How does the app avoid logging secrets?** Token and bearer-header log statements were removed; passwords are never intentionally logged.
50. **What is a CORS origin?** An allowed browser origin configured with `CORS_ORIGINS`; it is not a server-side access control boundary.
51. **Why is local storage a risk?** Injected JavaScript could read the token; strict XSS prevention and alternate storage would reduce exposure.
52. **What happens when JWT secret changes?** Previously issued tokens no longer verify; use coordinated rotation across instances.
53. **How are course reads cached?** A detail DTO is serialized to JSON under `course:v1:{id}` for 30 seconds by default.
54. **Why version the cache key?** Changing DTO format can use a new prefix and avoid decoding old cache values.
55. **Why does enrollment evict after commit?** Evicting before a rollback would cause unnecessary misses; successful commit changes displayed count.
56. **What if a response is lost after commit?** The client may retry and receive 409 duplicate; it can query membership in a future API.
57. **What does idempotency mean here?** Repeated cancellation of a cancelled row has no further effect; repeated enrollment returns conflict.
58. **How are metrics labeled?** Counters use fixed names without user IDs or course IDs to avoid high cardinality.
59. **How would you scale to a million users?** Measure DB and cache workloads; add replicas for catalog reads, connection limits, better search indexing, shared uploads, and hot-course contention strategy. Keep seat writes on one authoritative primary.
60. **What is unverified?** Actual migration on legacy data, real concurrent PostgreSQL behavior, Redis integration, Docker startup, query plans, and load performance.

## Live demonstration (PowerShell)

From the repository root, prepare Compose secrets and start the stack:

```powershell
Set-Location .\course-distributor
Copy-Item .env.example .env
[Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
# Edit .env and replace both placeholders, using the generated secret for JWT_SECRET.
docker compose up --build -d
$base = 'http://localhost:8081'
$student = Invoke-RestMethod -Method Post -Uri "$base/auth/register" -ContentType 'application/json' -Body '{"username":"student_demo","email":"student_demo@example.test","password":"DemoPassword123!"}'
$token = $student.token
$headers = @{Authorization="Bearer $token"}
$login = Invoke-RestMethod -Method Post -Uri "$base/auth/login" -ContentType 'application/json' -Body '{"usernameOrEmail":"student_demo","password":"DemoPassword123!"}'
$course = Invoke-RestMethod -Method Post -Uri "$base/courses/new" -Headers $headers -Form @{name='Limited Seats Demo';shortDescription='Ten seat concurrency example';description='Demo';capacity='10'}
$id = $course.id
Invoke-RestMethod -Method Post -Uri "$base/courses/$id/enrollments" -Headers $headers
# Repeat the preceding command: HTTP 409 duplicate.
Invoke-RestMethod -Uri "$base/public/courses/$id"
Invoke-RestMethod -Method Delete -Uri "$base/courses/$id/enrollments/me" -Headers $headers
Invoke-RestMethod -Uri "$base/public/courses/$id"
docker compose exec postgres psql -U kartikey -d course_distributor -c "SELECT id,student_id,course_id,status FROM enrollment WHERE course_id=$id"
docker compose exec redis redis-cli GET "course:v1:$id"
Invoke-WebRequest -Uri "$base/actuator/prometheus" -Headers $headers | Select-Object -ExpandProperty Content
.\mvnw.cmd clean verify
Set-Location ..
python .\load_test.py --base http://localhost:8081 --course-id $id
```

For the load script, create a *fresh* ten-seat course after any manual enrollment and do not cancel or prefill it. The script registers 100 persistent demo users; run it only against an isolated demo database. It asserts exactly ten successful requests and checks the public count. `docker compose exec postgres psql ... -c "EXPLAIN (ANALYZE, BUFFERS) SELECT * FROM enrollment WHERE course_id=$id AND status='ACTIVE'"` shows a plan on your own data. There are no saved benchmark numbers in this repository.
