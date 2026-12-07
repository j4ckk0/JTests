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

    /** How a run is, or ended. */
    public enum Status {
        RUNNING, PASSED, FAILED, CANCELLED,
        /** Every test was skipped: one that logs in by hand, run without a window. */
        SKIPPED,
        /** It could not run: a test that does not compile, a browser that is not installed. */
        ERROR;

        public String jsonName() { return name().toLowerCase(Locale.ROOT); }
    }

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
    private Status status = Status.RUNNING;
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

    public synchronized Status status() { return status; }

    @Override
    public synchronized void testStarted(String testClass, String displayName) {
        running = credentials.scrub(displayName);
    }

    @Override
    public synchronized void testFinished(TestExecutor.TestResult result) {
        results.add(new TestExecutor.TestResult(result.testClass(), credentials.scrub(result.displayName()), result.status(),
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
        if (status != Status.RUNNING) started.cancel();
        else execution = started;
    }

    /** Stops the run under way, its JVM and what it started with it; false if it had ended already. */
    synchronized boolean cancel(String why) {
        if (status != Status.RUNNING) return false;
        end(Status.CANCELLED, why);
        if (execution != null) execution.cancel();
        return true;
    }

    /** Ends the run — the first end told is the one kept: a run stopped stays stopped, whatever its JVM does after. */
    synchronized void end(Status ended, String why) {
        if (status != Status.RUNNING) return;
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
        json.put("passed", count(TestExecutor.Status.PASSED));
        json.put("failed", count(TestExecutor.Status.FAILED));
        json.put("skipped", count(TestExecutor.Status.SKIPPED) + count(TestExecutor.Status.ABORTED));
        json.put("results", results.stream().map(result -> {
            Map<String, Object> one = Json.obj();
            one.put("testClass", result.testClass());
            one.put("displayName", result.displayName());
            one.put("status", result.status().name().toLowerCase(Locale.ROOT));
            one.put("durationMs", result.durationMs());
            one.put("message", result.message());
            one.put("trace", result.trace());
            return one;
        }).toList());
        json.put("output", List.copyOf(output));
        return json;
    }

    synchronized int resultCount() { return results.size(); }

    synchronized int passedCount() { return (int) count(TestExecutor.Status.PASSED); }

    synchronized int failedCount() { return (int) count(TestExecutor.Status.FAILED); }

    private long count(TestExecutor.Status wanted) {
        return results.stream().filter(result -> result.status() == wanted).count();
    }
}
