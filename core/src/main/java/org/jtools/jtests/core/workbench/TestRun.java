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

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.jtools.framework.support.Json;
import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.port.TestExecutor;

/**
 * One run of tests or of a suite, as it goes and once it has ended: what it runs, its state, each test's result, the
 * last lines its tests and browser wrote, and its summary. Everything it is told is scrubbed of the site's
 * credentials before it is kept. Told from the run's thread, read from the server's: every method on its changing
 * state is synchronized.
 */
public final class TestRun implements TestExecutor.Listener {

    /** The output kept: the end of it, where a failure is told. */
    static final int MAX_OUTPUT_LINES = 300;

    private final String id;
    private final String siteId;
    private final String title;
    private final List<String> classes;
    private final Credentials credentials;
    private final String startedAt = Instant.now().toString();
    private final List<TestExecutor.TestResult> results = new ArrayList<>();
    private final List<String> output = new ArrayList<>();
    private RunStatus status = RunStatus.RUNNING;
    private String running = "";
    private String endedAt = "";
    private String error = "";
    /** The run's JVM, once started: stopped with the run. */
    private TestExecutor.Execution execution;

    TestRun(String id, String siteId, String title, List<String> classes, Credentials credentials) {
        this.id = id;
        this.siteId = siteId;
        this.title = title;
        this.classes = List.copyOf(classes);
        this.credentials = credentials;
    }

    public String id() { return id; }

    public String siteId() { return siteId; }

    public synchronized RunStatus status() { return status; }

    @Override
    public synchronized void testStarted(String testClass, String displayName) {
        running = credentials.scrub(displayName);
    }

    @Override
    public synchronized void testFinished(TestExecutor.TestResult result) {
        results.add(new TestExecutor.TestResult(result.testClass(), credentials.scrub(result.displayName()), result.outcome(),
                result.durationMs(), credentials.scrub(result.message()), credentials.scrub(result.trace())));
        running = "";
    }

    @Override
    public synchronized void output(String line) {
        output.add(credentials.scrub(line));
        if (output.size() > MAX_OUTPUT_LINES) output.removeFirst();
    }

    /** The run's JVM, started: a run stopped before it was attached stops it at once. */
    synchronized void attach(TestExecutor.Execution started) {
        if (status != RunStatus.RUNNING) started.cancel();
        else execution = started;
    }

    /** Stops the run under way, its JVM and what it started with it; false if it had ended already. */
    synchronized boolean cancel(String why) {
        if (status != RunStatus.RUNNING) return false;
        end(RunStatus.CANCELLED, why);
        if (execution != null) execution.cancel();
        return true;
    }

    /** Ends the run — the first end told is the one kept: a run stopped stays stopped, whatever its JVM does after. */
    synchronized void end(RunStatus ended, String why) {
        if (status != RunStatus.RUNNING) return;
        execution = null;
        status = ended;
        error = why == null ? "" : credentials.scrub(why);
        running = "";
        endedAt = Instant.now().toString();
    }

    /** The run as JSON: what the API answers and the workspace keeps. */
    public synchronized Map<String, Object> toJson() {
        Map<String, Object> json = Json.obj();
        json.put("id", id);
        json.put("site", siteId);
        json.put("title", title);
        json.put("classes", classes);
        json.put("status", status.jsonName());
        json.put("startedAt", startedAt);
        json.put("endedAt", endedAt);
        json.put("running", running);
        json.put("error", error);
        json.put("passed", count(TestExecutor.TestOutcome.PASSED));
        json.put("failed", count(TestExecutor.TestOutcome.FAILED));
        json.put("skipped", count(TestExecutor.TestOutcome.SKIPPED) + count(TestExecutor.TestOutcome.ABORTED));
        json.put("results", results.stream().map(result -> {
            Map<String, Object> one = Json.obj();
            one.put("testClass", result.testClass());
            one.put("displayName", result.displayName());
            one.put("status", result.outcome().name().toLowerCase(Locale.ROOT));
            one.put("durationMs", result.durationMs());
            one.put("message", result.message());
            one.put("trace", result.trace());
            return one;
        }).toList());
        json.put("output", List.copyOf(output));
        return json;
    }

    synchronized int resultCount() { return results.size(); }

    synchronized int passedCount() { return (int) count(TestExecutor.TestOutcome.PASSED); }

    synchronized int failedCount() { return (int) count(TestExecutor.TestOutcome.FAILED); }

    private long count(TestExecutor.TestOutcome wanted) {
        return results.stream().filter(result -> result.outcome() == wanted).count();
    }
}
