/**
 * A test's result as the server says it — passed, failed, aborted, skipped —, shown in the page's language: its text's
 * key. A result it does not know is shown as it is.
 */
export const OUTCOME: Record<string, string | undefined> = {
  passed: 'tests.outcome.passed',
  failed: 'tests.outcome.failed',
  aborted: 'tests.outcome.aborted',
  skipped: 'tests.outcome.skipped',
};
