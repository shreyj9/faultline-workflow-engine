# FaultLine — Distributed Workflow Recovery Engine

FaultLine is an open-source workflow orchestration and failure
recovery engine built with Java 21, Spring Boot, MySQL and Redis.

It executes dependency-aware DAG workflows, detects abandoned
executions, retries failed tasks and preserves completed work
during selective workflow recovery.

## Validation Results

| Metric | Result |
|---|---:|
| Automated tests | 26 passing |
| Benchmark workflows | 200/200 completed |
| Benchmark tasks | 1,000/1,000 completed |
| Task completion rate | 100% |
| Benchmark duration | 11.48 seconds |
| End-to-end throughput | 87.09 tasks/sec |
| Application crash recovery | 34.73 seconds |
| Two-instance failover | 34.92 seconds |

Results were measured locally using Docker-backed MySQL and Redis
on an Apple Silicon MacBook Air. See [validation details](docs/validation.md).

## Core Features

- Dependency-aware DAG scheduling
- Cycle and duplicate dependency validation
- Deterministic topological replay planning
- Idempotent workflow submission
- Pessimistic database locking for workflow state transitions
- Redis leases with unique execution ownership
- Durable execution tokens and expiration tracking
- Automatic recovery of abandoned task executions
- Validated cross-instance worker failover
- Stale execution update protection
- Exponential-backoff retries and dead-letter handling
- Selective recovery preserving completed tasks and results
- Full workflow replay
- Append-only execution event history
- HTTP monitoring with latency measurements
- Interactive workflow operations dashboard
- Swagger/OpenAPI documentation
- Docker Compose and GitHub Actions CI

## Architecture

```text
Applications / Operations Dashboard
                 |
          Spring Boot REST API
                 |
          Workflow Service
                 |
          MySQL durable state
                 |
     Dependency-aware Scheduler
                 |
          Redis task leases
                 |
        Asynchronous workers
                 |
      Task execution / retries
                 |
       Recovery and event history
```

## Quick Start

Requirements: Docker and Docker Compose.

```bash
git clone https://github.com/shreyj9/faultline-workflow-engine.git
cd faultline-workflow-engine
docker compose up -d --build
```

Open:

- Dashboard: http://localhost:8081/dashboard.html
- Swagger: http://localhost:8081/swagger-ui.html
- Health: http://localhost:8081/actuator/health

The NOOP, ECHO, DELAY and FAIL handlers work independently
of external applications.

HTTP_PROBE requires a reachable configured HTTP endpoint.
The default target is the locally hosted RepoLens API.

Configure an alternative trusted target using the
FAULTLINE_PROBE_URL environment variable for the application.

## Task Types

| Type | Purpose |
|---|---|
| NOOP | Successful execution |
| ECHO | Return supplied payload |
| DELAY | Simulated processing delay |
| FAIL | Intentional failure for recovery testing |
| HTTP_PROBE | Monitor a configured HTTP endpoint |

## Workflow API

| Method | Endpoint |
|---|---|
| POST | /api/v1/workflows |
| GET | /api/v1/workflows/{id} |
| POST | /api/v1/workflows/{id}/start |
| GET | /api/v1/workflows/{id}/events |
| GET | /api/v1/workflows/{id}/replay-plan |
| POST | /api/v1/workflows/{id}/replay |
| POST | /api/v1/workflows/{id}/resume |

## Failure Recovery

FaultLine stores an execution token and deadline for each
running task in MySQL.

When an execution expires, the recovery scheduler detects
the abandoned task and schedules another attempt, subject
to its retry budget.

Stale execution tokens cannot overwrite newer task state.

Selective recovery resets unfinished tasks while preserving
completed tasks and their outputs.

## Real Application Demonstration

FaultLine successfully executed an HTTP availability monitoring
workflow against the locally running RepoLens API.

The workflow captured HTTP response status and latency and
completed its dependent tasks.

## Testing

Requires Java 21 and Maven.

```bash
mvn clean test
```

## Reproduce Benchmarks

Start the Docker Compose application before running:

```bash
python3 scripts/benchmark.py
```

To reproduce application crash recovery:

```bash
python3 scripts/crash_recovery.py
```

Warning: the crash recovery script intentionally terminates
and restarts the FaultLine application container. Do not run
it while important workflows are executing.

## Design Trade-offs and Limitations

- MySQL is the durable source of workflow and task state.
- Redis provides temporary execution coordination.
- Execution recovery uses fixed deadlines.
- Long-running task heartbeat renewal is not implemented.
- Execution is not guaranteed exactly once for external effects.
- Application restart recovery and controlled two-instance
  failover have been validated locally.
- Benchmarks use local synthetic workloads.
- The API is intended for trusted local development.
  Authentication is not currently implemented.
- Production deployment and external user adoption have
  not yet been established.

## License

MIT

## Real-world telemetry processing integration

FaultLine orchestrates a three-stage GPS processing
pipeline using the independent Navigation Telemetry
Validator project through an HTTP processing adapter.

Pipeline:
1. Inspect GPS observations and verify dataset identity.
2. Execute geographic and temporal anomaly validation.
3. Generate and persist a validation report.

### Verified integration results

| Metric | Result |
|---|---:|
| Real GPS observations | 5,908 |
| Trajectories | 5 |
| Potential anomalies flagged | 13 |
| End-to-end execution | 3.08 seconds |
| Processing stages completed | 3/3 |
| Repeated validation requests cached | 5/5 |
| Service outage dead-letter handling | PASS |
| Failed workflow recovery via resume | PASS |

### Reproduce the integration

Clone the Navigation Telemetry Validator repository:

https://github.com/shreyj9/navigation-telemetry-validator

Install its Python dependencies and obtain the GeoLife
dataset as described in that project's documentation.

Set NAVIGATION_HOME to the Navigation repository path.

Start FaultLine with Docker Compose.

Start the adapter using Navigation's Python environment:

    python -m uvicorn service:app \
      --app-dir integrations/navigation \
      --host 0.0.0.0 --port 8091

In a separate terminal, submit the workflow:

    python3 scripts/telemetry_workflow.py

Reports are stored in integrations/navigation/output/.

### Integration limitations

This integration was validated locally using real
historical GPS data, not live production traffic.
Sequential duplicate validation requests reuse persisted
results. Exactly-once execution under concurrent requests
is not guaranteed. The adapter is intended for trusted
local development environments only.
