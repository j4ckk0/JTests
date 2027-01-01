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

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.port.TestExecutor;

/**
 * One run of tests or of a suite, as it goes and once it has ended: what it runs, its state, each test method's
 * result, the last lines its tests and browser wrote. Everything it is told is scrubbed of the site's credentials
 * before it is kept. Told from the run's thread, read from the server's: every method on its changing
 * state is synchronized.
 */
public final class TestRun implements TestExecutor.Listener {

    /** The output kept: the end of it, where a failure is told. */
    static final int MAX_OUTPUT_LINES = 300;

    private final String id;
    private final String siteId;
    private final String title;
    /** The browser it runs in: Playwright's Chromium, or this computer's Chrome or Edge. */
    private final String browser;
    private final List<String> classes;
    private final Credentials credentials;
    private final String startedAt = Instant.now().toString();
    private final List<TestExecutor.TestResult> results = new ArrayList<>();
    private final List<String> output = new ArrayList<>();
    private RunStatus status = RunStatus.RUNNING;
    private String running = "";
    private String endedAt = "";
    private Said error = Said.NOTHING;
    /** The run's JVM, once started: stopped with the run. */
    private TestExecutor.Execution execution;

    /** The login it was given: what its tests leave is scrubbed of it. */
    Credentials credentials() { return credentials; }

    TestRun(String id, String siteId, String title, String browser, List<String> classes, Credentials credentials) {
        this.id = id;
        this.siteId = siteId;
        this.title = title;
        this.browser = browser;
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
        results.add(new TestExecutor.TestResult(result.testClass(), result.testMethod(), credentials.scrub(result.displayName()), result.outcome(),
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
    synchronized boolean cancel(Said why) {
        if (status != RunStatus.RUNNING) return false;
        // taken before end(), which lets go of it
        TestExecutor.Execution started = execution;
        end(RunStatus.CANCELLED, why);
        if (started != null) started.cancel();
        return true;
    }

    /** Ends the run — the first end told is the one kept: a run stopped stays stopped, whatever its JVM does after. */
    synchronized void end(RunStatus ended, Said why) {
        if (status != RunStatus.RUNNING) return;
        execution = null;
        status = ended;
        error = why == null ? Said.NOTHING : why.scrubbed(credentials::scrub);
        running = "";
        endedAt = Instant.now().toString();
    }

    /** The run as it stands. */
    public synchronized RunRecord record() {
        return new RunRecord(id, siteId, title, browser, classes, status, startedAt, endedAt, running, error, results, output);
    }
}
