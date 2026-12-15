import json
import time
import uuid
import subprocess
import urllib.request

PRIMARY = "http://localhost:8081/api/v1/workflows"
SECONDARY = "http://localhost:8082/api/v1/workflows"

def api(base, path="", method="GET", data=None):
    req = urllib.request.Request(
        base + path,
        data=json.dumps(data).encode() if data is not None else None,
        headers={"Content-Type": "application/json"},
        method=method
    )
    with urllib.request.urlopen(req, timeout=5) as response:
        return json.load(response)

# Pause the secondary instance so the primary claims the task.
subprocess.run(
    ["docker", "pause", "faultline-worker-2"],
    check=True
)

primary_killed = False

try:
    workflow = api(PRIMARY, method="POST", data={
        "name": "Multi-instance failover",
        "idempotencyKey": str(uuid.uuid4()),
        "tasks": [
            {"key": "prepare", "type": "NOOP"},
            {
                "key": "process",
                "type": "DELAY",
                "payload": '{"milliseconds":2000}',
                "maxAttempts": 3,
                "dependsOn": ["prepare"]
            },
            {
                "key": "finish",
                "type": "NOOP",
                "dependsOn": ["process"]
            }
        ]
    })

    wid = workflow["id"]
    print("Workflow ID:", wid, flush=True)

    api(PRIMARY, "/" + wid + "/start", "POST")

    deadline = time.monotonic() + 20

    while time.monotonic() < deadline:
        state = api(PRIMARY, "/" + wid)
        task = next(t for t in state["tasks"]
                    if t["key"] == "process")

        if task["status"] == "RUNNING":
            break

        time.sleep(0.05)
    else:
        raise RuntimeError("Running task not detected")

    print("Terminating primary worker.", flush=True)

    start = time.monotonic()

    subprocess.run(
        ["docker", "kill", "faultline-workflow-engine-app-1"],
        check=True
    )
    primary_killed = True

    subprocess.run(
        ["docker", "unpause", "faultline-worker-2"],
        check=True
    )

    print("Secondary worker taking over.", flush=True)

    while time.monotonic() - start < 90:
        state = api(SECONDARY, "/" + wid)

        if state["status"] in ("COMPLETED", "FAILED"):
            break

        time.sleep(1)
    else:
        raise RuntimeError("Failover timed out")

    events = api(SECONDARY, "/" + wid + "/events")

    expired = any(
        e["type"] == "TASK_EXECUTION_EXPIRED"
        for e in events
    )

    tasks = {t["key"]: t for t in state["tasks"]}

    passed = (
        state["status"] == "COMPLETED"
        and expired
        and tasks["prepare"]["attemptCount"] == 1
        and tasks["process"]["attemptCount"] == 2
        and tasks["finish"]["attemptCount"] == 1
    )

    print("\n===== MULTI-INSTANCE FAILOVER =====")
    print("Final status:", state["status"])
    print("Failover seconds:", round(time.monotonic()-start, 2))
    print("Expired execution detected:", expired)
    print("Primary remained stopped during recovery")

    for t in state["tasks"]:
        print(t["key"], t["status"],
              "attempts:", t["attemptCount"])

    print("Failover validation:", "PASS" if passed else "FAIL")

finally:
    subprocess.run(
        ["docker", "unpause", "faultline-worker-2"],
        capture_output=True
    )

    if primary_killed:
        subprocess.run(
            ["docker", "compose", "up", "-d", "app"],
            check=True
        )
