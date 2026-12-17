import json
import time
import uuid
import urllib.request

BASE = "http://localhost:8081/api/v1/workflows"


def api(path="", method="GET", data=None):
    req = urllib.request.Request(
        BASE + path,
        data=json.dumps(data).encode()
            if data is not None else None,
        headers={"Content-Type": "application/json"},
        method=method
    )

    with urllib.request.urlopen(req, timeout=10) as response:
        return json.load(response)


run_id = uuid.uuid4().hex

tasks = []

for operation, dependencies in [
    ("inspect", []),
    ("validate", ["inspect"]),
    ("report", ["validate"])
]:
    tasks.append({
        "key": operation,
        "type": "HTTP_TASK",
        "payload": json.dumps({
            "operation": operation,
            "run_id": run_id
        }),
        "dependsOn": dependencies,
        "maxAttempts": 5
    })

workflow = api("", "POST", {
    "name": "GeoLife telemetry processing",
    "idempotencyKey": run_id,
    "tasks": tasks
})

wid = workflow["id"]

print("Workflow ID:", wid)
print("Run ID:", run_id)

started = time.monotonic()

api("/" + wid + "/start", "POST")

while time.monotonic() - started < 120:
    workflow = api("/" + wid)

    print("Workflow:", workflow["status"])

    if workflow["status"] in ("COMPLETED", "FAILED"):
        break

    time.sleep(1)
else:
    raise RuntimeError("Workflow timed out")

print("\n===== TELEMETRY WORKFLOW RESULTS =====")

for task in workflow["tasks"]:
    print(json.dumps(task, indent=2))

print("End-to-end seconds:",
      round(time.monotonic() - started, 2))

print("Final status:", workflow["status"])

if workflow["status"] != "COMPLETED":
    raise SystemExit(1)
