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

## Extended 1,000-task benchmark

- Workflows submitted: 200
- Workflows completed: 200
- Workflows failed: 0
- Tasks completed: 1,000
- Task attempts: 1,000
- Completion rate: 100%
- Elapsed time: 11.48 seconds
- End-to-end throughput: 87.09 tasks/second

The benchmark includes workflow submission, dependency-aware
execution, database persistence and API polling overhead.
Results represent one local synthetic benchmark run.

## Multi-instance failover validation

Two independent FaultLine application containers shared
the same MySQL database and Redis server.

The primary container was forcibly terminated during
task execution. The secondary instance recovered the
abandoned execution without restarting the primary.

- Application instances: 2
- Final workflow status: COMPLETED
- Failover time: 34.92 seconds
- Expired execution detected: true
- Preparation task attempts: 1
- Interrupted task attempts: 2
- Final task attempts: 1
- Failover validation: PASS

This was a controlled local cross-instance failover
experiment, not a production availability guarantee.

## Navigation telemetry integration - December 17, 2026

- 5,908 real GPS observations across five trajectories.
- Three HTTP processing stages completed in 3.08 seconds.
- 13 potential anomalies flagged.
- Five repeated validation requests reused cached results.
- Original validation file contents and modification
  timestamp remained unchanged.
- Service unavailability exhausted five retry attempts
  and correctly triggered dead-letter handling.
- After restoring the service, the resume endpoint
  recovered the original failed workflow successfully.
- All 26 existing automated tests continued to pass.

The integration reuses Navigation's existing GPS validator
without modifying its source code.
