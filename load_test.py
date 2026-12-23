"""Standard-library HTTP load smoke test. Run only against an isolated demo stack."""
import argparse
import concurrent.futures
import json
import statistics
import time
import urllib.error
import urllib.request
import uuid

def request(base, path, method="GET", token=None, data=None):
    headers = {"Accept": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    if data is not None:
        headers["Content-Type"] = "application/json"
        data = json.dumps(data).encode()
    started = time.perf_counter()
    try:
        with urllib.request.urlopen(urllib.request.Request(base + path, data=data, headers=headers, method=method), timeout=15) as response:
            return response.status, json.loads(response.read() or b"{}"), time.perf_counter() - started
    except urllib.error.HTTPError as error:
        return error.code, {}, time.perf_counter() - started

def stats(label, results, elapsed):
    times = sorted(x[2] * 1000 for x in results)
    counts = {code: sum(x[0] == code for x in results) for code in sorted({x[0] for x in results})}
    print(f"{label}: requests={len(results)} statuses={counts} throughput={len(results)/elapsed:.1f}/s mean={statistics.mean(times):.1f}ms p95={times[int(.95*(len(times)-1))]:.1f}ms")

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--base", default="http://localhost:8081")
    parser.add_argument("--course-id", type=int, required=True, help="Fresh course with 10 seats")
    parser.add_argument("--ttl-seconds", type=int, default=31, help="Wait for the default 30-second cache TTL")
    args = parser.parse_args()
    run = uuid.uuid4().hex[:8]
    tokens = []
    for i in range(100):
        username = f"load_{run}_{i}"
        code, body, _ = request(args.base, "/auth/register", "POST", data={"username": username, "email": f"{username}@example.test", "password": "DemoPassword123!"})
        if code != 201:
            raise RuntimeError(f"registration {i} failed with HTTP {code}; use an isolated demo stack")
        tokens.append(body["token"])
    path = f"/courses/{args.course_id}/enrollments"
    started = time.perf_counter()
    with concurrent.futures.ThreadPoolExecutor(max_workers=100) as pool:
        results = list(pool.map(lambda token: request(args.base, path, "POST", token=token), tokens))
    stats("distinct students", results, time.perf_counter() - started)
    code, course, _ = request(args.base, f"/public/courses/{args.course_id}")
    print("course state:", {key: course.get(key) for key in ("id", "capacity", "enrolledCount")})
    assert code == 200 and sum(x[0] == 201 for x in results) == 10 and course["enrolledCount"] == 10
    started = time.perf_counter()
    with concurrent.futures.ThreadPoolExecutor(max_workers=20) as pool:
        duplicates = list(pool.map(lambda _: request(args.base, path, "POST", token=tokens[0]), range(20)))
    stats("duplicate student", duplicates, time.perf_counter() - started)
    assert all(x[0] == 409 for x in duplicates)
    read_path = f"/public/courses/{args.course_id}"
    time.sleep(args.ttl_seconds)
    started = time.perf_counter()
    cold = [request(args.base, read_path)]
    stats("cold detail read", cold, time.perf_counter() - started)
    started = time.perf_counter()
    with concurrent.futures.ThreadPoolExecutor(max_workers=20) as pool:
        reads = list(pool.map(lambda _: request(args.base, read_path), range(100)))
    stats("warm reads", reads, time.perf_counter() - started)

if __name__ == "__main__":
    main()
