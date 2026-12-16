import { RunStatus } from '../api.service';

/*
 * The server's codes for a test's result and a run's status, each with its text's key: one map per place they are
 * shown, as each place words them. A code a map does not know is shown as it is.
 */

/** A test's last result in the Tests view, and a step's in Build: "aborted" said so. */
export const OUTCOME: Record<string, string | undefined> = {
  passed: 'tests.outcome.passed',
  failed: 'tests.outcome.failed',
  aborted: 'tests.outcome.aborted',
  skipped: 'tests.outcome.skipped',
};

/**
 * A test's or a step's result in a run's detail: aborted and skipped both read "not run", where the Tests view says
 * "aborted" (OUTCOME).
 */
export const RESULT_STATUS: Record<string, string> = {
  passed: 'runs.result.passed',
  failed: 'runs.result.failed',
  aborted: 'runs.result.notRun',
  skipped: 'runs.result.notRun',
};

/** A run's status in the Runs view: "passed", agreeing with a run in French. */
export const RUN_STATUS: Record<RunStatus, string> = {
  running: 'runs.status.running',
  passed: 'runs.status.passed',
  failed: 'runs.status.failed',
  cancelled: 'runs.status.cancelled',
  skipped: 'runs.status.skipped',
  error: 'runs.status.error',
};

/** A run's status as Build's test bar says it: "Test passed". */
export const BUILD_RUN: Record<RunStatus, string> = {
  running: 'build.run.running',
  passed: 'build.run.passed',
  failed: 'build.run.failed',
  cancelled: 'build.run.cancelled',
  skipped: 'build.run.skipped',
  error: 'build.run.error',
};
