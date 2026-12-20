import argparse
import json
import math
import subprocess
import time
import uuid
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from datetime import datetime, timezone

BASE = "http://localhost:8081/api/v1/workflows"


def api(path="", method="GET", data=None):
    request = urllib.request.Request(
        BASE + path,
        data=json.dumps(data).encode() if data is not None else None,
        headers={"Content-Type": "application/json"},
        method=method,
    )
    with urllib.request.urlopen(request, timeout=15) as response:
        return json.load(response)


def submit():
    started = time.monotonic()

    workflow = api("", "POST", {
        "name": "reliability-validation",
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
    api(f"/{wid}/start", "POST")
    return wid, started


def benchmark(count):
    start = time.monotonic()

    with ThreadPoolExecutor(max_workers=5) as pool:
        submitted = dict(pool.map(lambda _: submit(), range(count)))

    pending = dict(submitted)
    states = []
    latencies = []
    deadline = time.monotonic() + 120

    while pending:
        if time.monotonic() > deadline:
            raise RuntimeError("Benchmark timed out")

        for wid, submitted_at in list(pending.items()):
            state = api(f"/{wid}")

            if state["status"] in ("COMPLETED", "FAILED"):
                states.append(state)
                latencies.append(time.monotonic() - submitted_at)
                pending.pop(wid)

        if pending:
            time.sleep(0.25)

    elapsed = time.monotonic() - start
    tasks = [task for state in states for task in state["tasks"]]
    completed = sum(t["status"] == "COMPLETED" for t in tasks)
    attempts = sum(t["attemptCount"] for t in tasks)
    failed = sum(s["status"] == "FAILED" for s in states)
    extra_attempts = sum(
        max(0, t["attemptCount"] - 1) for t in tasks
    )

    latencies.sort()

    result = {
        "workflows": count,
        "completed_workflows": count - failed,
        "failed_workflows": failed,
        "total_tasks": len(tasks),
        "completed_tasks": completed,
        "elapsed_seconds": round(elapsed, 3),
        "tasks_per_second": round(completed / elapsed, 2),
        "p95_observed_workflow_latency_seconds": round(
            latencies[math.ceil(0.95 * len(latencies)) - 1], 3
        ),
        "task_attempts": attempts,
        "extra_attempts": extra_attempts,
        "completion_rate_percent": round(
            100 * completed / len(tasks), 2
        ),
        "passed": (
            completed == count * 5
            and failed == 0
            and attempts == count * 5
            and extra_attempts == 0
        )
    }

    return result


def redis_outage():
    print("Stopping FaultLine Redis...", flush=True)

    try:
        subprocess.run(
            ["docker", "compose", "stop", "redis"], check=True
        )

        wid, _ = submit()
        time.sleep(5)

        during = api(f"/{wid}")
        attempts_during = sum(
            task["attemptCount"] for task in during["tasks"]
        )

        print("Attempts during outage:", attempts_during)

    finally:
        print("Restoring Redis...", flush=True)
        restored = time.monotonic()
        subprocess.run(
            ["docker", "compose", "start", "redis"], check=True
        )

    while time.monotonic() - restored < 90:
        state = api(f"/{wid}")

        if state["status"] in ("COMPLETED", "FAILED"):
            break

        time.sleep(1)
    else:
        raise RuntimeError("Redis outage recovery timed out")

    tasks = state["tasks"]
    attempts = sum(t["attemptCount"] for t in tasks)

    return {
        "scenario": "redis_outage",
        "workflow_id": wid,
        "attempts_during_outage": attempts_during,
        "final_status": state["status"],
        "final_task_attempts": attempts,
        "recovery_seconds": round(time.monotonic() - restored, 2),
        "passed": (
            attempts_during == 0
            and state["status"] == "COMPLETED"
            and attempts == 5
            and all(t["status"] == "COMPLETED" for t in tasks)
        )
    }


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("mode", choices=["benchmark", "redis-outage"])
    parser.add_argument("--workers", type=int, default=1)
    parser.add_argument("--workflows", type=int, default=100)
    parser.add_argument("--trials", type=int, default=1)
    parser.add_argument("--output", required=True)

    args = parser.parse_args()

    if min(args.workers, args.workflows, args.trials) < 1:
        parser.error("Numeric arguments must be positive")

    results = {
        "timestamp": datetime.now(timezone.utc).isoformat(),
        "mode": args.mode,
        "configured_worker_count": args.workers,
        "trials": []
    }

    for trial in range(args.trials):
        print(f"\n===== TRIAL {trial + 1} =====", flush=True)

        result = (
            benchmark(args.workflows)
            if args.mode == "benchmark"
            else redis_outage()
        )

        results["trials"].append(result)
        print(json.dumps(result, indent=2), flush=True)

    results["passed"] = all(
        trial["passed"] for trial in results["trials"]
    )

    output = Path(args.output)
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps(results, indent=2) + "\n")

    print("\nResults saved to:", output)
    print("Validation:", "PASS" if results["passed"] else "FAIL")

    raise SystemExit(0 if results["passed"] else 1)
