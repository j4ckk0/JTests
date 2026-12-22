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

import org.jtools.jtests.core.OneLine;
import org.jtools.jtests.core.port.TestExecutor.TestOutcome;
import org.jtools.jtests.core.port.TestExecutor.TestResult;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.script.JUnitTestWriter;
import org.jtools.jtests.core.plan.PlanStep;

/**
 * A run's report, in Markdown, to hand over as a bug report: passed or not, then for each failed test the step that
 * failed, what was expected and what happened, the steps to reproduce it, the page's address, title and screenshot,
 * what the browser told, its trace's file, the stack trace; and the run's site, browser and times. Every text in it
 * comes from the run, which is scrubbed of the site's login; a screenshot shows the page as it was, which cannot be.
 */
public final class RunReport {

    /** The output's last lines the report keeps: where a failure is usually told. */
    static final int OUTPUT_LINES = 40;
    /** What the browser told that the report keeps of a failed test: its last lines. */
    static final int TOLD_LINES = 30;

    private RunReport() {}

    /**
     * The report of {@code run}, made on {@code site}; {@code plans} the plans of its tests, by class, when they have
     * one; {@code failures} what its failed tests left, by class (RunEvidence), beside the report.
     */
    public static String markdown(RunRecord run, Site site, Map<String, TestPlan> plans, Map<String, RunEvidence.Failure> failures) {
        StringBuilder md = new StringBuilder();
        md.append("# Test report: ").append(OneLine.of(run.title())).append("\n\n");
        md.append("**Result: ").append(verdict(run)).append("**");
        if (!run.error().isEmpty()) md.append(": ").append(OneLine.of(run.error().english()));
        md.append("\n\n");
        md.append("| | |\n|---|---|\n");
        md.append("| Site | ").append(OneLine.cell(site.name())).append(" (").append(OneLine.cell(site.url())).append(") |\n");
        md.append("| Browser | ").append(OneLine.cell(run.browser().isEmpty() ? "chromium" : run.browser())).append(" |\n");
        md.append("| Run | ").append(OneLine.cell(run.id())).append(", ").append(OneLine.cell(run.startedAt()))
                .append(run.endedAt().isEmpty() ? "" : " to " + OneLine.cell(run.endedAt())).append(" |\n");
        md.append("| Tests | ").append(run.passed()).append(" passed, ").append(run.failed()).append(" failed, ")
                .append(run.skipped()).append(" not run |\n\n");
        for (String testClass : run.testClasses()) {
            TestOutcome outcome = run.outcomeOf(testClass).orElse(TestOutcome.SKIPPED);
            if (outcome != TestOutcome.FAILED) {
                md.append("## ").append(testClass).append(": ").append(outcome == TestOutcome.PASSED ? "passed" : "not run").append("\n\n");
                continue;
            }
            failure(md, run, testClass, plans.get(testClass), failures.get(testClass));
        }
        if (!run.output().isEmpty()) {
            List<String> output = run.output();
            md.append("## The run's output, its last lines\n\n```\n");
            output.subList(Math.max(0, output.size() - OUTPUT_LINES), output.size()).forEach(line -> md.append(line).append('\n'));
            md.append("```\n");
        }
        return md.toString();
    }

    private static void failure(StringBuilder md, RunRecord run, String testClass, TestPlan plan, RunEvidence.Failure left) {
        List<TestResult> results = run.results().stream().filter(result -> result.testClass().equals(testClass)).toList();
        TestResult failed = results.stream().filter(result -> result.outcome() == TestOutcome.FAILED).findFirst().orElseThrow();
        int number = JUnitTestWriter.stepNumber(failed.testMethod());
        // a step's display name is numbered already: "4. Save it"
        String name = number > 0 ? OneLine.of(failed.displayName()).replaceFirst("^" + number + "\\.\\s*", "") : OneLine.of(failed.displayName());
        md.append("## ").append(testClass).append(": failed").append(number > 0 ? " at step " + number : "").append(": ").append(name).append("\n\n");
        Optional<PlanStep> step = planStep(plan, number);
        step.map(PlanStep::expected).ifPresent(expected -> md.append("**Expected:** ").append(OneLine.of(expected.caption()))
                .append(" (`").append(expected.describe()).append("`)\n\n"));
        md.append("**What happened:** ").append(failed.message() == null ? "no message" : OneLine.of(failed.message())).append("\n\n");
        md.append("**Steps to reproduce**\n\n");
        if (plan != null && number > 0) {
            md.append(TestPlan.OPEN_STEP).append(". Open ").append(plan.url()).append('\n');
            if (plan.hasLogin()) md.append(TestPlan.LOGIN_STEP).append(". ").append(plan.loginByHand() ? "Log in by hand" : "Log in").append('\n');
            for (int i = 0; i < plan.steps().size() && plan.stepNumber(i) <= number; i++) {
                int n = plan.stepNumber(i);
                PlanStep each = plan.steps().get(i);
                md.append(n).append(". ").append(OneLine.of(each.action().caption())).append(" (`").append(each.action().describe()).append("`)");
                if (each.expected() != null) md.append(": expected ").append(OneLine.of(each.expected().caption()));
                md.append(n == number ? " **← fails here**" : "").append('\n');
            }
        } else {
            for (TestResult result : results) {
                if (result.outcome() == TestOutcome.SKIPPED || result.outcome() == TestOutcome.ABORTED) break;
                md.append("- ").append(OneLine.of(result.displayName())).append(result == failed ? " **← fails here**" : "").append('\n');
            }
        }
        md.append('\n');
        if (left != null) evidence(md, number, left);
        if (failed.trace() != null && !failed.trace().isBlank()) {
            md.append("<details><summary>Stack trace</summary>\n\n```\n").append(failed.trace().strip()).append("\n```\n\n</details>\n\n");
        }
    }

    private static void evidence(StringBuilder md, int number, RunEvidence.Failure left) {
        if (!left.pageUrl().isEmpty()) {
            md.append("**The page then:** `").append(code(left.pageUrl())).append('`');
            if (!left.pageTitle().isEmpty()) md.append(", titled `").append(code(left.pageTitle())).append('`');
            md.append("\n\n");
        }
        if (left.screenshot() != null) {
            md.append("![The page when step ").append(number).append(" failed](").append(left.screenshot()).append(")\n\n");
            md.append("_The screenshot shows the page as it was: what it displayed is not scrubbed._\n\n");
        }
        if (!left.told().isEmpty()) {
            List<RunEvidence.Told> told = left.told();
            md.append("**What the browser told** (console errors and warnings, page errors, requests failed or refused)");
            if (told.size() > TOLD_LINES) md.append(", its last ").append(TOLD_LINES).append(" lines");
            md.append("\n\n```\n");
            for (RunEvidence.Told line : told.subList(Math.max(0, told.size() - TOLD_LINES), told.size())) {
                md.append("step ").append(line.step()).append("  ").append(line.kind()).append("  ").append(fenced(OneLine.of(line.text()))).append('\n');
            }
            md.append("```\n\n");
        }
        if (left.trace() != null) {
            md.append("**Trace:** `").append(left.trace()).append("`, the steps after the login up to this one, for Playwright's Trace Viewer")
                    .append(" (`npx playwright show-trace ").append(left.trace()).append("`). It holds the pages as the site showed them,")
                    .append(" its cookies included. JTests scrubbed the login from its text; its pictures show the pages as they were:")
                    .append(" what they displayed is not scrubbed.\n\n");
        }
    }

    /** A site's text inside a code span: a backtick would end it. */
    private static String code(String text) {
        return OneLine.of(text).replace('`', '\'');
    }

    /** A site's text inside a fenced block: three backticks would end it. */
    private static String fenced(String text) {
        return text.replace("```", "'''");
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
}
