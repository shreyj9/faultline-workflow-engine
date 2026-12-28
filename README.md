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

## Reliability and scalability validation

FaultLine includes reproducible experiments for worker failure,
cross-instance failover, Redis outages, and horizontal scaling.

### Local scalability results

Each configuration was evaluated using two trials of 100 DAG
workflows containing five NOOP tasks per workflow. Both worker
instances shared the same MySQL and Redis infrastructure.

| Metric | One worker | Two workers |
|---|---:|---:|
| Mean throughput (tasks/sec) | 82.28 | 147.37 |
| Mean trial p95 observed latency (seconds) | 5.481 | 3.107 |
| Completed tasks | 1,000 | 1,000 |
| Completion rate | 100% | 100% |
| Additional recorded task attempts | 0 | 0 |

Adding a second worker improved mean throughput by 79.1%
and reduced mean trial p95 observed workflow latency by 43.3%.

### Redis outage experiment

- Redis was deliberately stopped before workflow submission.
- No task attempts were recorded during the outage.
- Redis was restored without restarting the application.
- The workflow completed automatically in 2.21 seconds after
  initiating Redis restoration.
- All five tasks completed with one attempt each.

### Reproduce the experiments

Start the application:

```bash
docker compose up -d --build
```

After the health endpoint reports UP, run the single-worker benchmark:

```bash
python3 scripts/reliability_validation.py benchmark \
  --workers 1 --workflows 100 --trials 2 \
  --output results/reliability-single-worker.json
```

Run the Redis outage experiment:

```bash
python3 scripts/reliability_validation.py redis-outage \
  --output results/reliability-redis-outage.json
```

Start a second worker:

```bash
docker compose run -d --no-deps \
  --name faultline-validation-worker-2 \
  -p 127.0.0.1:8082:8080 app
```

After both instances report healthy, run:

```bash
python3 scripts/reliability_validation.py benchmark \
  --workers 2 --workflows 100 --trials 2 \
  --output results/reliability-two-workers.json
```

Remove the additional test worker when finished:

```bash
docker rm -f faultline-validation-worker-2
```

### Raw results

- [Single-worker benchmark](results/reliability-single-worker.json)
- [Two-worker benchmark](results/reliability-two-workers.json)
- [Redis outage experiment](results/reliability-redis-outage.json)

### Reliability guarantees and limitations

MySQL remains the durable source of workflow state. Redis supports
distributed worker coordination, while execution fencing protects
persisted task state against stale execution attempts.

Interrupted tasks may be retried. External task handlers must
therefore be designed to tolerate repeated execution, typically
through idempotency keys or deduplication.

These experiments demonstrate local orchestration performance
and specific recovery scenarios, not production-scale guarantees.
The benchmark uses synthetic NOOP tasks, two sequential trials
per configuration, and shared hardware. Observed workflow latency
includes client submission and polling overhead. Worker count is
configured externally and recorded by the benchmark as metadata.

The experiments do not establish exactly-once external side effects,
per-worker utilization, database high availability, or performance
on arbitrary workloads.

The Navigation Telemetry integration provides a separate practical
workload using real GPS observations.

### Benchmark environment

Local development environment:

- Processor: Apple M5
- Host memory (bytes): 17179869184
- Docker CPUs: 10
- Docker memory (bytes): 8319504384

## Extended scalability and observability evaluation

### Observability

FaultLine supports Prometheus instrumentation and a provisioned
six-panel Grafana dashboard covering:

- Available worker scrape targets
- Workflow and task event counters
- Recent event rates
- HTTP request throughput
- Mean HTTP request latency
- JVM heap usage by instance

Event counters use bounded event-type labels and are incremented
after successful transaction commits during normal transactional
execution.

### Extended horizontal scaling benchmark

Two trials of 100 five-task DAG workflows were executed for each
configuration using synthetic NOOP tasks.

| Metric | 1 worker | 2 workers | 4 workers |
|---|---:|---:|---:|
| Mean throughput (tasks/sec) | 81.37 | 111.84 | 205.84 |
| Mean trial p95 observed latency (seconds) | 5.726 | 4.277 | 2.098 |
| Completed tasks | 1,000 | 1,000 | 1,000 |
| Completion rate | 100% | 100% | 100% |
| Additional recorded attempts | 0 | 0 | 0 |

Four workers achieved approximately 2.53x single-worker throughput
and reduced mean trial p95 observed workflow latency by 63.4%.

All 3,000 benchmark tasks completed successfully.

### Database outage and idempotency experiment

MySQL was stopped after a running task was observed and then
restored.

- Workflow completed automatically after restoration.
- Recovery was observed in 29.26 seconds.
- Completed preparation work was preserved.
- The interrupted processing task completed on its second attempt.
- All other tasks completed on their first attempt.
- Eight concurrent repeated submissions using an existing
  idempotency key returned the same workflow ID.

### Run the monitoring environment

```bash
docker compose \
  -f docker-compose.yml \
  -f docker-compose.observability.yml \
  up -d --build
```

- Grafana: http://localhost:3001/d/faultline-observability
- Prometheus: http://localhost:9091
- Application metrics: http://localhost:8081/actuator/prometheus

Optional additional workers:

```bash
for n in 2 3 4; do
  docker compose run -d --no-deps \
    --name faultline-validation-worker-$n \
    -p 127.0.0.1:808$n:8080 app
done
```

Wait for each worker's health endpoint to report UP before
benchmarking.

### Reproduce validation

Use scripts/reliability_validation.py with identical workloads
and two trials for each externally configured worker count.

Remove additional workers before running:

```bash
python3 scripts/database_recovery.py
```

### Raw experimental results

- [One worker](results/final-single-worker.json)
- [Two workers](results/final-two-workers.json)
- [Four workers](results/final-four-workers.json)
- [Database recovery](results/final-database-recovery.json)

### Experimental limitations

These are controlled local experiments on shared hardware with
other development containers running. They do not establish
production-scale performance or exactly-once external side effects.

Repeated submission validation covered existing idempotency keys,
not simultaneous first-time submissions.

Prometheus counters are process-local and reset on restart.
Worker availability represents successful metric scrapes, not a
guarantee of scheduler health. The monitoring environment is
configured for local demonstration access, not public deployment.
