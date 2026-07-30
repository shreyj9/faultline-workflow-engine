# FaultLine — Distributed Workflow Recovery Engine

FaultLine is a Java/Spring Boot service for submitting and executing dependency-aware DAG workflows. It uses MySQL for durable workflow state and Redis leases to prevent multiple workers from claiming the same task.

## Features

- Idempotent workflow submission
- DAG cycle and missing-dependency validation
- Dependency-aware asynchronous scheduling
- Redis worker leases with atomic compare-and-delete release
- Exponential-backoff retries and dead-letter handling
- Append-only event history
- Stable lexicographic topological replay plans
- MySQL, JPA, and Flyway persistence
- Swagger/OpenAPI documentation
- Docker Compose and GitHub Actions

## Built-in task types

- `NOOP`: returns success JSON
- `ECHO`: returns the task payload
- `DELAY`: sleeps up to 2 seconds; payload example: `{"milliseconds":250}`
- `FAIL`: always fails so retries and dead-letter behavior can be tested

## Run

```bash
docker compose up --build
```

Open:

- Swagger UI: `http://localhost:8080/swagger-ui.html`
- Health: `http://localhost:8080/actuator/health`

## Local development

```bash
docker compose up -d mysql redis
mvn clean test
mvn spring-boot:run
```

Use `requests.http` in IntelliJ or VS Code REST Client to create and inspect a workflow.

## Architecture

```text
REST API -> WorkflowService -> MySQL
                         |
                    DAG validation

Scheduler -> Redis lease -> Async execution -> Handler registry
                                      |
                               retry / DLQ / events
```


## Design decisions

- **MySQL is the durable source of truth.** Workflow, task, dependency, and event state survives application and Redis restarts.
- **Redis is used for expiring worker leases.** The compare-and-delete release script prevents one worker from releasing another worker's lease.
- **Tasks run only after dependencies complete.** The scheduler finds candidates, while the transactional claim step verifies dependency state before execution.
- **Retries use exponential backoff.** Exhausted tasks enter `DEAD_LETTER`, and the workflow moves to `FAILED`.
- **Replay plans are deterministic.** When several tasks are ready at once, lexicographic ordering produces a stable topological order.

## API overview

| Method | Endpoint | Purpose |
|---|---|---|
| `POST` | `/api/v1/workflows` | Create an idempotent DAG workflow |
| `GET` | `/api/v1/workflows/{id}` | Read workflow and task state |
| `POST` | `/api/v1/workflows/{id}/start` | Start execution |
| `GET` | `/api/v1/workflows/{id}/events` | Read event history |
| `GET` | `/api/v1/workflows/{id}/replay-plan` | Generate a stable replay order |
| `POST` | `/api/v1/workflows/{id}/replay` | Reset and replay the workflow |

## Tests

```bash
mvn clean test
```

The tests cover DAG validation, cycle rejection, stable topological ordering,
retry backoff, idempotent workflow creation, and replay-plan generation.
