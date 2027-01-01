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
import java.util.Map;
import java.util.Optional;

import org.jtools.jtests.core.port.TestExecutor.TestOutcome;
import org.jtools.jtests.core.port.TestExecutor.TestResult;
import org.jtools.jtests.core.script.JUnitTestWriter;

/**
 * A run as its page shows it: the run, what each failed test left at the step that failed, and the screenshots no such
 * step shows, which the page lists below the steps.
 */
public record RunDetail(RunRecord run, Map<String, RunEvidence.Failure> failures, Map<String, String> expected, List<String> otherScreenshots) {

    public RunDetail {
        failures = Map.copyOf(failures);
        expected = Map.copyOf(expected);
        otherScreenshots = List.copyOf(otherScreenshots);
    }

    /** What a test left at the step that failed, with what that step expected: only on that result, the one that failed. */
    public Optional<Evidence> evidence(TestResult result) {
        RunEvidence.Failure failure = failures.get(result.testClass());
        if (failure == null || result.outcome() != TestOutcome.FAILED || failure.step() != JUnitTestWriter.stepNumber(result.testMethod())) {
            return Optional.empty();
        }
        return Optional.of(new Evidence(failure, expected.getOrDefault(result.testClass(), "")));
    }

    /** A failed step's evidence, and its expected result as the test's plan says it now: empty when it has none. */
    public record Evidence(RunEvidence.Failure failure, String expected) {}
}
