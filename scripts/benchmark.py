import json
import time
import uuid
import urllib.request
from concurrent.futures import ThreadPoolExecutor

BASE = "http://localhost:8081/api/v1/workflows"

def api(path="", method="GET", data=None):
    req = urllib.request.Request(
        BASE + path,
        data=json.dumps(data).encode() if data is not None else None,
        headers={"Content-Type": "application/json"},
        method=method
    )
    with urllib.request.urlopen(req, timeout=15) as response:
        return json.load(response)

def submit(i):
    workflow = api("", "POST", {
        "name": f"benchmark-{i}",
        "idempotencyKey": str(uuid.uuid4()),
        "tasks": [
            {"key": "prepare", "type": "NOOP"},
            {"key": "process-a", "type": "NOOP",
             "dependsOn": ["prepare"]},
            {"key": "process-b", "type": "NOOP",
             "dependsOn": ["prepare"]},
            {"key": "process-c", "type": "NOOP",
             "dependsOn": ["prepare"]},
            {"key": "finish", "type": "NOOP",
             "dependsOn": ["process-a", "process-b", "process-c"]}
        ]
    })

    wid = workflow["id"]
    api("/" + wid + "/start", "POST")
    return wid

start = time.monotonic()

with ThreadPoolExecutor(max_workers=5) as pool:
    ids = list(pool.map(submit, range(200)))

print("Submitted 200 workflows containing 1000 tasks.")

while True:
    states = [api("/" + wid) for wid in ids]

    completed = sum(w["status"] == "COMPLETED" for w in states)
    failed = sum(w["status"] == "FAILED" for w in states)

    print(f"Completed: {completed}/200 | Failed: {failed}")

    if completed + failed == 200:
        break

    if time.monotonic() - start > 120:
        print("Benchmark timed out.")
        break

    time.sleep(1)

elapsed = time.monotonic() - start

tasks = [t for w in states for t in w["tasks"]]
finished = sum(t["status"] == "COMPLETED" for t in tasks)

print("\n===== BENCHMARK RESULTS =====")
print("Workflows submitted:", len(ids))
print("Workflows completed:", completed)
print("Workflows failed:", failed)
print("Tasks completed:", finished)
print("Elapsed seconds:", round(elapsed, 2))
print("Tasks per second:", round(finished / elapsed, 2))
print("Task attempts:", sum(t["attemptCount"] for t in tasks))
print("Completion rate:", f"{finished / len(tasks) * 100:.1f}%")
