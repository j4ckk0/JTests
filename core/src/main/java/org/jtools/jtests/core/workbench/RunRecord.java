package org.jtools.jtests.core.workbench;

/*-
 * #%L
 * JTests core
 * %%
 * Copyright (C) 2026 - 2027 jtools.org
 * %%
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * 
 *      http://www.apache.org/licenses/LICENSE-2.0
 * 
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 * #L%
 */

import java.util.List;
import java.util.Optional;

import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.port.TestExecutor.TestOutcome;
import org.jtools.jtests.core.port.TestExecutor.TestResult;

/**
 * A run as it stands, or as the workspace keeps it once ended: what it ran, how it went, each test method's result —
 * a step's, in a test JTests wrote — and the end of its output, every text scrubbed of the site's credentials.
 * {@code endedAt} and {@code error} are empty while it runs; {@code running} names the test method under way.
 */
public record RunRecord(String id, String siteId, String title, String browser, List<String> classes, RunStatus status, String startedAt,
                        String endedAt, String running, Said error, List<TestResult> results, List<String> output) {

    public RunRecord {
        classes = List.copyOf(classes);
        results = List.copyOf(results);
        output = List.copyOf(output);
        if (error == null) error = Said.NOTHING;
    }

    /** The tests that passed: a test is its class, whose steps each give a result. */
    public int passed() { return count(TestOutcome.PASSED); }

    public int failed() { return count(TestOutcome.FAILED); }

    /** Skipped, or aborted by a failed assumption: not run. */
    public int skipped() { return count(TestOutcome.SKIPPED) + count(TestOutcome.ABORTED); }

    /** The test classes that gave results, in the order they did. */
    public List<String> testClasses() {
        return results.stream().map(TestResult::testClass).distinct().toList();
    }

    /**
     * How a test class ended in this run, its steps' results together: failed if one failed; else aborted or skipped
     * if one did not run — a login by hand run without a window, the steps after it —, for a test passes only when
     * every one of its steps did; passed then.
     */
    public Optional<TestOutcome> outcomeOf(String testClass) {
        List<TestOutcome> outcomes = results.stream().filter(result -> result.testClass().equals(testClass)).map(TestResult::outcome).toList();
        if (outcomes.isEmpty()) return Optional.empty();
        if (outcomes.contains(TestOutcome.FAILED)) return Optional.of(TestOutcome.FAILED);
        if (outcomes.contains(TestOutcome.ABORTED)) return Optional.of(TestOutcome.ABORTED);
        if (outcomes.contains(TestOutcome.SKIPPED)) return Optional.of(TestOutcome.SKIPPED);
        return Optional.of(TestOutcome.PASSED);
    }

    /**
     * How a run that ended went, no test failed and nothing broken: passed only when every test it ran passed — one
     * skipped or aborted (a login by hand, run without a window) leaves it skipped, not passed —; an error when none ran.
     * The one rule of JTests' runs and of a ready-to-run suite's.
     */
    public RunStatus statusWithoutFailure() {
        if (results.isEmpty()) return RunStatus.ERROR;
        return skipped() > 0 ? RunStatus.SKIPPED : RunStatus.PASSED;
    }

    private int count(TestOutcome wanted) {
        return (int) testClasses().stream().filter(testClass -> outcomeOf(testClass).orElse(null) == wanted).count();
    }
}
