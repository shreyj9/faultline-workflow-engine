import json
import time
import uuid
import subprocess
from pathlib import Path
from concurrent.futures import ThreadPoolExecutor
from reliability_validation import api

request = {
    "name": "Database recovery and idempotency",
    "idempotencyKey": str(uuid.uuid4()),
    "tasks": [
        {"key": "prepare", "type": "NOOP"},
        {"key": "process", "type": "DELAY",
         "payload": '{"milliseconds":2000}',
         "dependsOn": ["prepare"]},
        {"key": "finish", "type": "DELAY",
         "payload": '{"milliseconds":2000}',
         "dependsOn": ["process"]},
        {"key": "finalize", "type": "NOOP",
         "dependsOn": ["finish"]}
    ]
}

workflow = api("", "POST", request)
wid = workflow["id"]

with ThreadPoolExecutor(max_workers=8) as pool:
    repeated = list(pool.map(
        lambda _: api("", "POST", request), range(8)
    ))

idempotent = all(
    w["id"] == wid and len(w["tasks"]) == 4
    for w in repeated
)

print("Concurrent repeated submissions:", "PASS" if idempotent else "FAIL")

api(f"/{wid}/start", "POST")

deadline = time.monotonic() + 30

while time.monotonic() < deadline:
    state = api(f"/{wid}")
    work = next(t for t in state["tasks"] if t["key"] == "process")
    if work["status"] == "RUNNING":
        break
    time.sleep(0.05)
else:
    raise RuntimeError("Could not observe running task")

print("Stopping MySQL during workflow execution.")

try:
    subprocess.run(["docker", "compose", "stop", "mysql"], check=True)
    time.sleep(5)

finally:
    restored = time.monotonic()
    subprocess.run(["docker", "compose", "start", "mysql"], check=True)

deadline = time.monotonic() + 120

while time.monotonic() < deadline:
    try:
        state = api(f"/{wid}")
        if state["status"] in ("COMPLETED", "FAILED"):
            break
    except Exception:
        pass
    time.sleep(1)
else:
    raise RuntimeError("Database recovery timed out")

tasks = state["tasks"]
prepare = next(t for t in tasks if t["key"] == "prepare")

result = {
    "workflow_id": wid,
    "repeated_submissions": 8,
    "idempotency_passed": idempotent,
    "final_status": state["status"],
    "recovery_seconds": round(time.monotonic() - restored, 2),
    "completed_work_preserved": (
        prepare["status"] == "COMPLETED"
        and prepare["attemptCount"] == 1
    ),
    "tasks": [
        {
            "key": t["key"],
            "status": t["status"],
            "attempts": t["attemptCount"]
        }
        for t in tasks
    ]
}

result["passed"] = (
    idempotent
    and state["status"] == "COMPLETED"
    and result["completed_work_preserved"]
    and all(t["status"] == "COMPLETED" for t in tasks)
)

Path("results/final-database-recovery.json").write_text(
    json.dumps(result, indent=2) + "\n"
)

print(json.dumps(result, indent=2))
print("Validation:", "PASS" if result["passed"] else "FAIL")
raise SystemExit(0 if result["passed"] else 1)
