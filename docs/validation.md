# FaultLine V2 Validation

Validation performed December 14, 2026, on an Apple Silicon
MacBook Air using Docker Desktop, Java 21, MySQL and Redis.

## Automated tests

- Original test suite: 6 passing tests
- V2 test suite: 26 passing tests
- No failures, errors or skipped tests

## Synthetic DAG benchmark

- Workflows submitted: 20
- Workflows completed: 20
- Tasks completed: 100
- Task attempts: 100
- Completion rate: 100%
- Elapsed time: 2.42 seconds
- End-to-end throughput: 41.38 tasks/second

## Application crash recovery

The application container was forcibly terminated while a task
was running and subsequently restarted.

- Final workflow status: COMPLETED
- Elapsed recovery time: 34.73 seconds
- Expired execution detected: true
- Preparation task attempts: 1
- Interrupted task attempts: 2
- Final task attempts: 1
- Recovery validation: PASS

## Real application demonstration

FaultLine successfully executed an HTTP monitoring workflow
against the locally running RepoLens application.

## Limitations

- Benchmarks use synthetic tasks on a local machine.
- Crash recovery was validated through application restart,
  not simultaneous multi-instance worker failover.
- Execution tokens protect internal state, not exactly-once
  external side effects.
- Long-running execution heartbeat renewal is not implemented.
- External production deployment and user adoption have not
  been established.
