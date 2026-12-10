package org.jtools.jtests.core.workbench;

/*-
 * #%L
 * JTests core
 * %%
 * Copyright (C) 2026 jtools.org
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
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.script.PlaywrightTestWriter;
import org.jtools.jtests.core.plan.PlanStep;

/**
 * A run's report, in Markdown, to hand over as a bug report: passed or not, then for each failed test the step that
 * failed, what was expected and what happened, the steps to reproduce it, the page's screenshot, the stack
 * trace; and the run's site, browser and times. Every text in it comes from the run, which is scrubbed of the site's
 * login; a screenshot shows the page as it was, which cannot be.
 */
public final class RunReport {

    /** The output's last lines the report keeps: where a failure is usually told. */
    static final int OUTPUT_LINES = 40;

    private RunReport() {}

    /**
     * The report of {@code run}, made on {@code site}; {@code plans} the plans of its tests, by class, when they have
     * one; {@code screenshots} the names of the pictures its failed steps left, beside the report.
     */
    public static String markdown(RunRecord run, Site site, Map<String, TestPlan> plans, List<String> screenshots) {
        StringBuilder md = new StringBuilder();
        md.append("# Test report: ").append(oneLine(run.title())).append("\n\n");
        md.append("**Result: ").append(verdict(run)).append("**");
        if (!run.error().isEmpty()) md.append(": ").append(oneLine(run.error()));
        md.append("\n\n");
        md.append("| | |\n|---|---|\n");
        md.append("| Site | ").append(cell(site.name())).append(" (").append(cell(site.url())).append(") |\n");
        md.append("| Browser | ").append(cell(run.browser().isEmpty() ? "chromium" : run.browser())).append(" |\n");
        md.append("| Run | ").append(cell(run.id())).append(", ").append(cell(run.startedAt()))
                .append(run.endedAt().isEmpty() ? "" : " to " + cell(run.endedAt())).append(" |\n");
        md.append("| Tests | ").append(run.passed()).append(" passed, ").append(run.failed()).append(" failed, ")
                .append(run.skipped()).append(" not run |\n\n");
        for (String testClass : run.testClasses()) {
            TestOutcome outcome = run.outcomeOf(testClass).orElse(TestOutcome.SKIPPED);
            if (outcome != TestOutcome.FAILED) {
                md.append("## ").append(testClass).append(": ").append(outcome == TestOutcome.PASSED ? "passed" : "not run").append("\n\n");
                continue;
            }
            failure(md, run, testClass, plans.get(testClass), screenshots);
        }
        if (!run.output().isEmpty()) {
            List<String> output = run.output();
            md.append("## The run's output, its last lines\n\n```\n");
            output.subList(Math.max(0, output.size() - OUTPUT_LINES), output.size()).forEach(line -> md.append(line).append('\n'));
            md.append("```\n");
        }
        return md.toString();
    }

    private static void failure(StringBuilder md, RunRecord run, String testClass, TestPlan plan, List<String> screenshots) {
        List<TestResult> results = run.results().stream().filter(result -> result.testClass().equals(testClass)).toList();
        TestResult failed = results.stream().filter(result -> result.outcome() == TestOutcome.FAILED).findFirst().orElseThrow();
        int number = PlaywrightTestWriter.stepNumber(failed.testMethod());
        // a step's display name is numbered already: "4. Save it"
        String name = number > 0 ? oneLine(failed.displayName()).replaceFirst("^" + number + "\\.\\s*", "") : oneLine(failed.displayName());
        md.append("## ").append(testClass).append(": failed").append(number > 0 ? " at step " + number : "").append(": ").append(name).append("\n\n");
        Optional<PlanStep> step = planStep(plan, number);
        step.map(PlanStep::expected).ifPresent(expected -> md.append("**Expected:** ").append(oneLine(expected.caption()))
                .append(" (`").append(expected.describe()).append("`)\n\n"));
        md.append("**What happened:** ").append(failed.message() == null ? "no message" : oneLine(failed.message())).append("\n\n");
        md.append("**Steps to reproduce**\n\n");
        if (plan != null && number > 0) {
            md.append(TestPlan.OPEN_STEP).append(". Open ").append(plan.url()).append('\n');
            if (plan.hasLogin()) md.append(TestPlan.LOGIN_STEP).append(". ").append(plan.loginByHand() ? "Log in by hand" : "Log in").append('\n');
            for (int i = 0; i < plan.steps().size() && plan.stepNumber(i) <= number; i++) {
                int n = plan.stepNumber(i);
                PlanStep each = plan.steps().get(i);
                md.append(n).append(". ").append(oneLine(each.action().caption())).append(" (`").append(each.action().describe()).append("`)");
                if (each.expected() != null) md.append(": expected ").append(oneLine(each.expected().caption()));
                md.append(n == number ? " **← fails here**" : "").append('\n');
            }
        } else {
            for (TestResult result : results) {
                if (result.outcome() == TestOutcome.SKIPPED || result.outcome() == TestOutcome.ABORTED) break;
                md.append("- ").append(oneLine(result.displayName())).append(result == failed ? " **← fails here**" : "").append('\n');
            }
        }
        md.append('\n');
        String picture = testClass + "-step-" + number + ".png";
        if (number > 0 && screenshots.contains(picture)) {
            md.append("![The page when step ").append(number).append(" failed](").append(picture).append(")\n\n");
            md.append("_The screenshot shows the page as it was: what it displayed is not scrubbed._\n\n");
        }
        if (failed.trace() != null && !failed.trace().isBlank()) {
            md.append("<details><summary>Stack trace</summary>\n\n```\n").append(failed.trace().strip()).append("\n```\n\n</details>\n\n");
        }
    }

    private static Optional<PlanStep> planStep(TestPlan plan, int number) {
        if (plan == null) return Optional.empty();
        int index = number - plan.firstStepNumber();
        return index >= 0 && index < plan.steps().size() ? Optional.of(plan.steps().get(index)) : Optional.empty();
    }

    private static String verdict(RunRecord run) {
        return switch (run.status()) {
            case PASSED -> "PASSED";
            case FAILED -> "NOT PASSED";
            case SKIPPED -> run.passed() == 0 ? "NOT RUN (every step was skipped)" : "NOT PASSED (a test did not run)";
            case ERROR -> "NOT PASSED (it could not run)";
            case CANCELLED -> "STOPPED";
            case RUNNING -> "RUNNING";
        };
    }

    private static String oneLine(String text) {
        return text == null ? "" : text.replaceAll("[\\r\\n]+", " ").strip();
    }

    private static String cell(String text) {
        return oneLine(text).replace("|", "\\|");
    }
}
