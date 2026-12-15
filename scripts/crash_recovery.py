import json
import time
import uuid
import subprocess
import urllib.request

BASE = "http://localhost:8081/api/v1/workflows"

def api(path="", method="GET", data=None):
    req = urllib.request.Request(
        BASE + path,
        data=json.dumps(data).encode() if data is not None else None,
        headers={"Content-Type": "application/json"},
        method=method
    )
    with urllib.request.urlopen(req, timeout=5) as response:
        return json.load(response)

workflow = api("", "POST", {
    "name": "Worker crash recovery experiment",
    "idempotencyKey": str(uuid.uuid4()),
    "tasks": [
        {"key": "prepare", "type": "NOOP"},
        {
            "key": "work",
            "type": "DELAY",
            "payload": '{"milliseconds":2000}',
            "maxAttempts": 3,
            "dependsOn": ["prepare"]
        },
        {
            "key": "finish",
            "type": "NOOP",
            "dependsOn": ["work"]
        }
    ]
})

wid = workflow["id"]
print("Workflow ID:", wid)

api("/" + wid + "/start", "POST")

detected = False
deadline = time.monotonic() + 20

while time.monotonic() < deadline:
    state = api("/" + wid)
    work = next(t for t in state["tasks"] if t["key"] == "work")

    if work["status"] == "RUNNING":
        detected = True
        break

    time.sleep(0.05)

if not detected:
    raise SystemExit("Could not detect running task. No crash injected.")

print("Running task detected. Terminating FaultLine application.")

start = time.monotonic()

try:
    subprocess.run(
        ["docker", "compose", "kill", "app"],
        check=True
    )
finally:
    subprocess.run(
        ["docker", "compose", "up", "-d", "app"],
        check=True
    )

while time.monotonic() - start < 90:
    try:
        state = api("/" + wid)
        print("Workflow status:", state["status"])

        if state["status"] in ("COMPLETED", "FAILED"):
            break
    except Exception:
        pass

    time.sleep(1)
else:
    raise SystemExit("Recovery test timed out.")

events = api("/" + wid + "/events")

expired = any(
    e["type"] == "TASK_EXECUTION_EXPIRED"
    for e in events
)

print("\n===== CRASH RECOVERY RESULTS =====")
print("Final status:", state["status"])
print("Elapsed recovery seconds:", round(time.monotonic()-start, 2))
print("Expired execution detected:", expired)

for task in state["tasks"]:
    print(task["key"], task["status"],
          "attempts:", task["attemptCount"])

prepare = next(t for t in state["tasks"] if t["key"] == "prepare")
work = next(t for t in state["tasks"] if t["key"] == "work")

passed = (
    state["status"] == "COMPLETED"
    and expired
    and prepare["attemptCount"] == 1
    and work["attemptCount"] >= 2
)

print("Crash recovery validation:", "PASS" if passed else "FAIL")
