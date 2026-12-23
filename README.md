# Course Distributor

Course Distributor is a Java 21, Spring Boot 4, PostgreSQL, Redis, and React course catalog. Its central problem is allocating a limited number of seats while requests arrive concurrently. PostgreSQL owns enrollment decisions; Redis accelerates public course detail reads.

## Architecture

```mermaid
flowchart LR
  Browser[React browser] --> API[Spring Boot API]
  API --> Security[JWT filter and Spring Security]
  Security --> Service[Course and enrollment services]
  Service --> PG[(PostgreSQL)]
  Service --> Redis[(Redis detail cache)]
  API --> Metrics[Actuator and Prometheus metrics]
```

```mermaid
erDiagram
  USERS ||--o{ COURSE : authors
  USERS ||--o{ ENROLLMENT : owns
  COURSE ||--o{ ENROLLMENT : contains
  USERS }o--o{ COURSE : likes
  USERS }o--o{ ROLE : has
  COURSE { bigint id PK
    int capacity
    int enrolled_count
    bigint version
  }
  ENROLLMENT { bigint id PK
    bigint student_id FK
    bigint course_id FK
    timestamp enrolled_at
    string status
  }
```

```mermaid
sequenceDiagram
  participant S as Student
  participant A as API
  participant D as PostgreSQL
  S->>A: POST /courses/{id}/enrollments with JWT
  A->>D: Begin transaction; read course and enrollment
  A->>D: Check duplicate and capacity; insert/update enrollment and versioned course
  alt competing update
    D-->>A: Optimistic conflict; roll back
    A->>D: Retry in a fresh transaction, at most fifteen times
  end
  D-->>A: Commit
  A->>A: Evict detail cache entry
  A-->>S: 201 or 409
```

```mermaid
sequenceDiagram
  participant U as User
  participant A as API
  participant D as PostgreSQL
  U->>A: POST /auth/login
  A->>D: Find user and BCrypt hash
  A-->>U: Signed JWT with subject=user ID and expiry
  U->>A: Authorization: Bearer JWT
  A->>A: Verify signature and expiry
  A->>D: Resolve current user and roles
  A-->>U: Authorized response
```

```mermaid
sequenceDiagram
  participant C as Client
  participant A as API
  participant R as Redis
  participant D as PostgreSQL
  C->>A: GET /public/courses/{id}
  A->>R: GET course:v1:{id}
  alt hit
    R-->>A: Public course DTO
  else miss or Redis unavailable
    A->>D: SELECT course
    D-->>A: Course
    A->>R: SET with 30-second TTL, best effort
  end
  A-->>C: Public course DTO
```

## Design and guarantees

`V1__legacy_schema.sql` creates a fresh schema. On a preexisting nonempty database Flyway baselines version 1, then `V2__enrollments.sql` copies rows from `course_students` into `enrollment`, initializes counters, and raises any legacy course capacity to its existing count. V3 deduplicates legacy likes and adds a unique pair index. Back up the database before applying a migration. The old join table is retained for historical compatibility; new enrollments use `enrollment` exclusively. `(student_id, course_id)` is unique. Foreign keys reject missing users and courses. A cancelled row can be reactivated. The `course` check constraint prevents negative or over-capacity counts.

Each enrollment attempt runs in a `TransactionTemplate` transaction. The service checks the authoritative database state, changes the enrollment and course count, flushes, and commits atomically. `@Version` makes the course update conditional on its previously read version. A conflict rolls back the entire attempt; at most fifteen retries execute in fresh transactions. Duplicate and full-course failures are permanent and are not retried. Cancellation uses the same versioned course update. With PostgreSQL's default READ COMMITTED isolation, MVCC gives each statement a committed snapshot; the version predicate prevents a lost update that transaction boundaries alone would allow. There is no application or distributed lock. Contention on popular courses can cause retries and HTTP 409 after the bound is exhausted. Pessimistic row locking would serialize contenders and may be preferable for sustained high contention, at the cost of waiting and potential deadlocks when several locks are acquired in inconsistent order. This implementation touches one course per transaction, reducing deadlock exposure.

Course detail uses cache-aside with `course:v1:{id}` keys and a configurable TTL. Hits avoid a course SELECT. Misses read PostgreSQL and populate Redis. Creation and successful enrollment or cancellation evict the affected key after commit. Redis errors fall back to PostgreSQL. If eviction fails, a stale detail can remain for at most the TTL; enrollment never trusts it. Concurrent cold misses can stampede the database; the short TTL and inexpensive primary-key read make a distributed single-flight mechanism premature. The paginated list is not cached. There is no write-through cache.

`course(author_id)`, `enrollment(course_id,status)`, and `course(lower(name))` have B-tree indexes. The unique enrollment index supports student/course lookups. Composite index order matters: `(course_id,status)` serves a course-specific status count, but not a status-only filter efficiently. Selectivity and table size determine whether PostgreSQL chooses an index or sequential scan. Each index adds write and storage cost. Search currently uses `LIKE %term%` through Spring Data, so the lower-name B-tree cannot accelerate general substring matches; a trigram index would be justified only after measuring a larger dataset. Paged queries avoid loading the full table. No `EXPLAIN ANALYZE` comparison or performance claim is made because an isolated PostgreSQL instance was unavailable during verification.

## Security

Registration hashes passwords with BCrypt. Login authenticates credentials and issues a signed, expiring JWT; its subject is the database user ID. The filter verifies signature and expiration, then resolves current user details. The API takes the enrollment actor from the security principal. Cancellation can address only `/me`; the legacy like route checks that its user ID matches the principal. `USER` roles exist, but course creation currently permits any authenticated user and there is no instructor approval workflow. Secrets come from environment variables. CORS origins are configurable. Tokens are stored in browser local storage, which remains vulnerable to XSS if an injection is introduced. HTTPS, rate limiting, refresh tokens, and token revocation are not implemented.

## API

| Method | Path | Purpose |
|---|---|---|
| POST | `/auth/register`, `/auth/login` | Register or obtain JWT |
| GET | `/public/courses?page=0&size=6&search=java&sort=name,asc` | Search and paginate; size 1–50 |
| GET | `/public/courses/{id}` | Cached public detail |
| POST | `/courses/new` | Multipart course creation; `name`, `shortDescription`, `description`, optional `thumbnail`, `capacity` |
| PUT, DELETE | `/courses/{id}` | Author-only update or deletion; deletion requires no enrollment history or likes |
| POST | `/courses/{id}/enrollments` | Enroll current user, 201 |
| DELETE | `/courses/{id}/enrollments/me` | Cancel current user's enrollment |
| POST | `/like/{courseId}` | Like as current user |
| GET | `/actuator/health`, `/actuator/prometheus` | Health; authenticated metrics |

Existing profile, follow, and legacy like endpoints remain. Duplicate or full enrollment returns 409; missing course returns 404; missing/invalid JWT returns 401. `POST` enrollment is not idempotent: repeating an active enrollment returns 409. Cancellation of an already cancelled row is idempotent.

Example registration body:

```json
{"username":"student1","email":"student1@example.test","password":"DemoPassword123!"}
```

Example enrollment response:

```json
{"id":1,"courseId":2,"studentId":3,"enrolledAt":"2026-12-22T12:00:00Z","status":"ACTIVE"}
```

## Run

Docker Compose maps localhost ports 5433, 6380, 8081, and 3000; port 5432 was occupied when inspected. Docker Desktop must be running. From `course-distributor/`, copy `.env.example` to `.env`, replace both placeholders, and create a Base64 JWT secret with at least 32 random bytes:

```powershell
Copy-Item .env.example .env
[Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
docker compose up --build -d
```

Paste the generated secret into `.env`. Do not run `docker compose down -v`; the named PostgreSQL volume contains application data. For IntelliJ development, start PostgreSQL and Redis with Compose, set `SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5433/course_distributor`, `SPRING_DATASOURCE_USERNAME=kartikey`, `SPRING_DATASOURCE_PASSWORD`, `REDIS_HOST=localhost`, `REDIS_PORT=6380`, and `JWT_SECRET`, then run `CourseDistributorApplication`. The default datasource URL is `jdbc:postgresql://localhost:5432/course_distributor`, and default HTTP port is 8080. Frontend: `cd course-distributor-frontend; npm ci; npm run dev` with `VITE_API_URL=http://localhost:8080/` if needed.

Configuration: `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, `REDIS_HOST`, `REDIS_PORT`, `JWT_SECRET` (Base64), `JWT_EXPIRATION_MS` (default 86400000), `CORS_ORIGINS`, and `COURSE_CACHE_TTL` (default `PT30S`). Opt-in `DEMO_SEED_ENABLED=true` and `DEMO_PASSWORD` (12 or more characters) create an instructor, three students, a one-seat course, a twenty-seat course, and one enrollment. Seeding is idempotent and disabled by default; use it only on a demo database. Existing PostgreSQL volumes retain their original database user and password; set `POSTGRES_USER` and `POSTGRES_PASSWORD` to those existing credentials before starting Compose.

## Verification and operations

Run `cd course-distributor; .\mvnw.cmd clean verify`, and `cd ../course-distributor-frontend; npm ci; npm run build`. The backend verification completed with 10 unit tests passing on Java 25. The frontend production build passed after four unused imports were removed. Docker daemon was unavailable during this work, so container startup and PostgreSQL/Redis integration behavior are unverified. No query plans or load measurements were collected; do not infer throughput from the source code.

The Postman collection contains authentication, creation, browsing, enrollment, cancellation, likes, and error examples. `load_test.py` registers 100 distinct users, submits concurrent requests to a fresh ten-seat course, checks exactly ten successes and final public count, repeats a duplicate request, and measures warm reads. Run `python load_test.py --base http://localhost:8081 --course-id <fresh-ten-seat-id>` against an isolated demo stack. It creates persistent demo users. It reports request count, status distribution, throughput, mean latency, and p95. Inspect exact database state with `docker compose exec postgres psql -U kartikey -d course_distributor -c "SELECT course_id,count(*) FROM enrollment WHERE status='ACTIVE' GROUP BY course_id"`. Cache hits, misses, and failures plus enrollment results, conflicts, and retries are Micrometer counters; standard HTTP latency and datasource metrics are exposed through `/actuator/prometheus` to authenticated clients. PostgreSQL and Redis health can be checked through their Compose health checks.

Known limitations: no verified database integration or concurrency benchmark in this environment; no enrollment membership lookup for refreshing frontend button state; no trigram search; local uploaded files require shared storage for horizontal scaling; no rate limiting or JWT revocation. These are suitable next improvements after a real PostgreSQL/Redis integration run, migration dry run on a backup, and measured query plans.
