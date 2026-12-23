# Course Distributor implementation report

## Outcome

The original application had a direct `course_students` relationship with no capacity control, Hibernate schema updates, a broken datasource username/password mapping, no Redis, and a legacy like route that accepted a caller-selected user ID. The completed code adds a versioned course counter and an explicit enrollment table, Flyway migrations, transaction-scoped enrollment with bounded fresh-transaction retries, public course-detail cache-aside, author ownership checks for updates/deletion, JWT hardening, Compose definitions for all four services, an opt-in demo seed, frontend enrollment controls, Postman examples, and a reproducible load script. Existing profile, follow, authentication, liking, and multipart course creation routes remain.

## Database and concurrency

V1 creates a fresh PostgreSQL schema. On an existing nonempty schema, Flyway baselines at version 1. V2 copies old course/student pairs into the new enrollment table, creates unique and foreign-key constraints, initializes counts and capacity, and adds indexes. V3 deduplicates old likes and adds a unique pair index. No database volume or row was intentionally deleted in this workspace. An existing database must be backed up and its migration verified before deployment.

Enrollment and cancellation use `TransactionTemplate`. An attempt reads PostgreSQL, changes the enrollment and course count, flushes, and commits together. `@Version` rejects a stale course writer; the service makes at most fifteen further attempts, each in a fresh transaction. The unique student/course key prevents duplicate records. Full, duplicate, and missing-identity failures are permanent and receive 409/404. Cancellation addresses only the authenticated student's row. This guarantee relies on PostgreSQL behavior that was not integration-tested here. A competing transaction can still return 409 after the bounded retries. The public cache is never used for seat decisions.

## Cache and security

Only public course detail DTOs are cached at `course:v1:{id}` with a default 30-second TTL. Reads fall back to PostgreSQL on Redis errors. Creation, update, deletion, enrollment, and cancellation evict affected detail entries after successful transactions. An eviction failure or a concurrent cold miss can leave stale display data until TTL; there is no single-flight stampede control. Paginated list responses are uncached.

BCrypt remains the password encoder. JWT signature/expiry validation returns unauthenticated requests to the 401 flow; token logging was removed. The secret and CORS origins are environment-driven. Enrollment IDs come from the security context, and only course authors may update/delete courses. The legacy like route checks the supplied user ID against the principal; a new self-like route avoids it. Every authenticated user can create a course; instructor-only role policy is not implemented. Local-storage tokens remain an XSS exposure if the frontend develops an injection vulnerability.

## Verification and actual measurements

| Check | Actual result |
|---|---|
| `course-distributor/.\mvnw.cmd clean verify -q` | Passed; 10 tests, 0 failures, 0 errors, 0 skipped |
| `course-distributor-frontend/npm run build` | Passed; Vite built 115 modules and a 295.17 kB JS asset |
| `course-distributor-frontend/npm run lint` | Exit 0 after fixing React hook dependency warnings |
| Postman JSON parsing and `git diff --check` | Passed |
| `docker compose config --quiet` | Passed |
| Docker image builds/startup | Not run: Docker daemon pipe unavailable |
| PostgreSQL connection and migration integration | Not run: localhost:5432 connection timed out; no isolated database available |
| Redis integration, EXPLAIN ANALYZE, concurrent load | Not run: services unavailable |
| Python load-script syntax | Python 3.11.9 `py_compile` passed |

No throughput, latency, query-plan, or production-scale performance improvement is claimed. The new unit tests cover business outcomes, retry behavior, author ownership, and Redis failure, but do not substitute for real PostgreSQL concurrency and rollback tests.

## Remaining limitations

- Verify V1/V2/V3 on a copy of the existing PostgreSQL data; table and column names were inferred from the JPA mapping.
- Run isolated PostgreSQL and Redis integration tests, including 100 requests for ten seats, duplicate races, rollback, cache invalidation, and uniqueness enforcement.
- Measure `EXPLAIN (ANALYZE, BUFFERS)` on representative data. The lower-name B-tree index does not accelerate leading-wildcard substring search.
- Add an enrollment-membership read endpoint so a page reload shows the correct button state. The server already rejects duplicate actions safely.
- Shared object storage is needed for uploads with multiple API instances. Rate limiting, token revocation, and instructor-only course creation are future work.
- Course deletion is blocked by any enrollment history or likes through foreign keys; the current API returns 409 rather than cascading historical records.

## Run and study

From `course-distributor/`, copy `.env.example` to `.env`, set a local PostgreSQL password and a Base64 JWT secret of at least 32 random bytes, then run `docker compose up --build -d` when Docker Desktop is available. Compose maps frontend 3000, API 8081, PostgreSQL 5433, and Redis 6380 on localhost. Never use `docker compose down -v` on data to be retained. For IntelliJ, use the environment settings in `README.md` and run `CourseDistributorApplication`. Run `python load_test.py --base http://localhost:8081 --course-id <fresh-ten-seat-id>` only on an isolated demo database.

Recommended reading: `EnrollmentService` → `V2__enrollments.sql` → `SecurityConfig` and JWT classes → `CourseService` and `CourseCache` → `EnrollmentController` → `EnrollmentServiceTest` → `INTERVIEW_GUIDE.md`.

## Complete file inventory

Root files:

```text
.gitignore                         created
README.md                          rewritten
INTERVIEW_GUIDE.md                 created
IMPLEMENTATION_REPORT.md           created
load_test.py                       created
postman_collection/CourseDistributor.postman_collection.json  rewritten
```

Backend infrastructure:

```text
course-distributor/.env.example                                created
course-distributor/Dockerfile                                  modified
course-distributor/docker-compose.yml                          rewritten
course-distributor/pom.xml                                     modified
course-distributor/src/main/resources/application.yaml         modified
course-distributor/src/main/resources/db/migration/V1__legacy_schema.sql        created
course-distributor/src/main/resources/db/migration/V2__enrollments.sql          created
course-distributor/src/main/resources/db/migration/V3__unique_course_likes.sql  created
```

Backend Java files, all under `course-distributor/src/main/java/course/course_distributor/`:

```text
config/DemoSeeder.java                 created
config/SecurityConfig.java             modified
controller/AuthController.java         modified
controller/CourseController.java       modified
controller/EnrollmentController.java   created
controller/LikeController.java         modified
controller/PublicController.java       modified
controller/UserController.java         modified
dto/CourseResponse.java                modified
dto/EnrollmentResponse.java            created
dto/RegisterRequest.java               modified
dto/UpdateCourseRequest.java           created
entity/Course.java                     modified
entity/Enrollment.java                 created
entity/User.java                       modified
exception/ApiException.java            created
exception/GlobalExceptionHandler.java modified
repository/CourseRepository.java       modified
repository/EnrollmentRepository.java   created
security/JwtAuthenticationFilter.java  modified
security/JwtTokenProvider.java         modified
service/AuthServiceImpl.java           modified
service/CourseCache.java               created
service/CourseService.java             modified
service/EnrollmentService.java         created
service/LikeService.java               modified
service/UserService.java               modified
```

Backend tests, under `course-distributor/src/test/java/course/course_distributor/`:

```text
CourseDistributorApplicationTests.java  removed (required live DB without isolation)
CourseSecurityAndCacheTest.java         created
EnrollmentServiceTest.java              created
```

Frontend files, all under `course-distributor-frontend/`:

```text
Dockerfile                     created
nginx.conf                     created
src/components/CourseCard.tsx  modified
src/components/Navbar.tsx      modified
src/contexts/AuthContext.tsx   modified
src/pages/Courses.tsx          modified
src/pages/EditProfile.tsx      modified
src/pages/Followers.tsx        modified
src/pages/Following.tsx        modified
src/pages/Profile.tsx          modified
src/pages/Register.tsx         modified
src/pages/UserProfile.tsx      modified
src/services/CourseService.ts  modified
src/services/api.ts            modified
src/types/course.ts            modified
```
