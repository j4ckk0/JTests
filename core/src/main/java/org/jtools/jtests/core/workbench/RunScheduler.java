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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.logging.Logger;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.OwnAddress;
import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.port.TestExecutor.TestExecutionException;
import org.jtools.jtests.core.port.TestExecutor;
import org.jtools.jtests.core.port.TraceViewer;
import org.jtools.jtests.core.script.TestEnvironment;

/**
 * The runs of tests and suites: one at a time, in the background, each in a JVM of its own; the one under way, and
 * those the workspace keeps.
 */
public final class RunScheduler {

    private static final Logger LOG = Logger.getLogger(RunScheduler.class.getName());

    private final Workspace workspace;
    private final TestExecutor executor;
    private final Sites sites;
    private final TestLibrary library;
    private final Supplier<Map<String, String>> browserEnvironment;
    private final OwnAddress ownAddress;
    /** The workbench's one lock: a run starts on the tests as they are, none saved or deleted meanwhile. */
    private final Object lock;
    private volatile TestRun current;
    /** The runs whose thread has not yet written their record: one stopped may still be ending as the next starts. */
    private final Set<String> recording = ConcurrentHashMap.newKeySet();
    private volatile TraceViewer traceViewer = TraceViewer.NONE;

    RunScheduler(Workspace workspace, TestExecutor executor, Sites sites, TestLibrary library,
                 Supplier<Map<String, String>> browserEnvironment, OwnAddress ownAddress, Object lock) {
        this.workspace = workspace;
        this.executor = executor;
        this.sites = sites;
        this.library = library;
        this.browserEnvironment = browserEnvironment;
        this.ownAddress = ownAddress;
        this.lock = lock;
    }

    /**
     * Starts a run of tests, or of a suite — one run at a time —, in the background: the tests go to the site at its
     * address now ({@link TestEnvironment#SITE_URL}), the files JTests wrote brought up to date first
     * ({@link TestLibrary#bringUpToDate}); the site's login is given to the tests that log in, and refused to start
     * without one. {@code watch}: the browser shown, slowed down. A site kept from before that is JTests' own page now
     * is refused: its tests would act on this very program.
     */
    public TestRun start(String siteId, List<String> tests, String suite, boolean watch) {
        synchronized (lock) {
            Site site = sites.require(siteId);
            ownAddress.refuseItself(site.url());
            if (current != null && current.status() == RunStatus.RUNNING) throw new JTestsException(Said.of("runs.underWay"));
            boolean ofSuite = suite != null && !suite.isEmpty();
            List<String> classes = ofSuite ? List.of(suite) : tests == null ? List.of() : List.copyOf(tests);
            if (classes.isEmpty()) throw new JTestsException(Said.of("runs.chooseFirst"));
            List<String> testsRun = new ArrayList<>();
            for (String name : classes) {
                if (!workspace.hasClass(siteId, name)) throw new JTestsException(Said.of("library.noTestOrSuite", name));
                testsRun.addAll(library.isSuite(siteId, name) ? workspace.suite(siteId, name).tests() : List.of(name));
            }
            library.bringUpToDate(siteId, testsRun);
            Credentials login = sites.login(siteId);
            boolean logsIn = testsRun.stream().anyMatch(name -> TestEnvironment.readsLogin(workspace.source(siteId, name)));
            if (logsIn && login.isEmpty()) throw new JTestsException(Said.of("runs.loginFirst", site.name()));
            String id = Workspace.newRunId();
            Map<String, String> browser = browserEnvironment.get();
            Path folder = workspace.runFolder(siteId, id);
            Map<String, String> environment = TestEnvironment.forRun(browser, site.url(), logsIn ? login : Credentials.none(), watch,
                    folder, folder.resolve(RunEvidence.RAW));
            String title = ofSuite ? workspace.suite(siteId, suite).title() : String.join(", ", classes);
            TestRun run = new TestRun(id, siteId, title, browser.getOrDefault(TestEnvironment.CHANNEL, "chromium"), classes, login);
            current = run;
            recording.add(id);
            Thread.ofPlatform().name("jtests-run").daemon().start(() -> execute(run, classes, environment));
            return run;
        }
    }

    /** A run: the one under way, or one the workspace kept. */
    public RunRecord find(String siteId, String id) {
        TestRun live = current;
        if (live != null && live.id().equals(id) && live.siteId().equals(siteId)) return live.record();
        if (!Workspace.isRunId(id)) throw new JTestsException(Said.of("runs.notARun", id));
        return workspace.run(sites.require(siteId).id(), id).orElseThrow(() -> new JTestsException(Said.of("runs.noRun", id)));
    }

    /** The site's runs, the newest first: the one under way, then the kept ones. */
    public List<RunRecord> list(String siteId) {
        sites.require(siteId);
        List<RunRecord> runs = new ArrayList<>();
        TestRun live = current;
        if (live != null && live.siteId().equals(siteId) && live.status() == RunStatus.RUNNING) runs.add(live.record());
        for (RunRecord kept : workspace.runs(siteId, Workspace.RUNS_LISTED)) {
            if (runs.stream().noneMatch(run -> run.id().equals(kept.id()))) runs.add(kept);
        }
        return runs;
    }

    /** A run's report in Markdown, to hand over: see {@link RunReport}. */
    public String report(String siteId, String id) {
        RunRecord run = find(siteId, id);
        Map<String, TestPlan> plans = new HashMap<>();
        for (String testClass : run.testClasses()) {
            workspace.testRecord(siteId, testClass).map(TestRecord::plan).ifPresent(plan -> plans.put(testClass, plan));
        }
        return RunReport.markdown(run, sites.require(siteId), plans, failures(siteId, id));
    }

    /** The names of the screenshots a run's failed steps left. */
    public List<String> screenshots(String siteId, String id) {
        sites.require(siteId);
        return workspace.runScreenshots(siteId, id);
    }

    /** A screenshot a run's failed step left, as PNG. */
    public byte[] screenshot(String siteId, String id, String name) {
        sites.require(siteId);
        return workspace.runScreenshot(siteId, id, name);
    }

    /**
     * What each failed test of a run left where it failed: its screenshot, its trace, the page's address and title,
     * what the browser told (RunEvidence), by test class. Its trace and logs once the run has ended and they are
     * scrubbed; the screenshots at once.
     */
    public Map<String, RunEvidence.Failure> failures(String siteId, String id) {
        return workspace.runFailures(siteId, find(siteId, id));
    }

    /** A run as its page shows it ({@link RunDetail}). */
    public RunDetail detail(String siteId, String id) {
        RunRecord run = find(siteId, id);
        Map<String, RunEvidence.Failure> failures = workspace.runFailures(siteId, run);
        Map<String, String> expected = new HashMap<>();
        failures.values().forEach(failure -> expected.put(failure.testClass(), expected(siteId, failure.testClass(), failure.step())));
        // the screenshots shown under their step are not shown again below the steps
        List<String> others = screenshots(siteId, id).stream()
                .filter(name -> failures.values().stream().noneMatch(failure -> name.equals(failure.screenshot()))).toList();
        return new RunDetail(run, failures, expected, others);
    }

    /**
     * What a test's step expected, as its plan says now: its caption and its check, as the report says them; empty
     * for a step with no expected result, a test written by hand, or one no longer kept.
     */
    public String expected(String siteId, String testClass, int step) {
        return workspace.testRecord(siteId, testClass).map(TestRecord::plan).flatMap(plan -> plan.step(step))
                .map(PlanStep::expected).map(expected -> expected.caption() + " (" + expected.describe() + ")").orElse("");
    }

    /** The trace a run's failed test left, scrubbed, as a zip: for Playwright's Trace Viewer. */
    public byte[] trace(String siteId, String id, String testClass) {
        sites.require(siteId);
        try {
            return Files.readAllBytes(workspace.runTrace(siteId, id, testClass));
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        }
    }

    /** Where Playwright's Trace Viewer shows the trace a run's failed test left: an address on this computer. */
    public URI showTrace(String siteId, String id, String testClass) {
        sites.require(siteId);
        Path trace = workspace.runTrace(siteId, id, testClass);
        try {
            return traceViewer.show(trace);
        } catch (TraceViewer.Missing missing) {
            throw new JTestsException(Said.of("runs.noTraceViewer", Said.of("runs.traceViewerMissing")));
        } catch (IOException failed) {
            throw new JTestsException(Said.of("runs.noTraceViewer", Said.asIs(String.valueOf(failed.getMessage()))));
        }
    }

    void useTraceViewer(TraceViewer viewer) { this.traceViewer = viewer; }

    /** Stops the run under way, its browser with it. */
    public void cancel(String id) {
        TestRun live = current;
        if (live == null || !live.id().equals(id) || !live.cancel(Said.of("runs.stopped"))) throw new JTestsException(Said.of("runs.notUnderWay"));
    }

    /**
     * Deletes a run the workspace kept, what its tests left with it; a run under way, or ending, is refused. The tests whose
     * last result it was then show the run before it.
     */
    public void delete(String siteId, String id) {
        synchronized (lock) {
            sites.require(siteId);
            if (!Workspace.isRunId(id)) throw new JTestsException(Said.of("runs.notARun", id));
            if (recording.contains(id)) throw new JTestsException(Said.of("runs.deleteUnderWay"));
            workspace.deleteRun(siteId, id);
            TestRun live = current;
            if (live != null && live.id().equals(id)) current = null;
        }
    }

    /** The program's end: a run under way is stopped, the trace viewer closed. */
    void close() {
        TestRun live = current;
        if (live != null) live.cancel(Said.of("runs.programStopped"));
        traceViewer.close();
    }

    /** A run's traces and browser logs, scrubbed of the login it was given: before then, nothing shows them. */
    private void publishEvidence(TestRun run) {
        try {
            RunEvidence.publish(workspace.runFolder(run.siteId(), run.id()), run.credentials());
        } catch (RuntimeException | OutOfMemoryError unscrubbed) {
            // a trace too large to scrub is not kept, and the run still ends
            LOG.warning(() -> "run " + run.id() + "'s traces and browser logs not kept: " + unscrubbed);
        }
    }

    private void execute(TestRun run, List<String> classes, Map<String, String> environment) {
        Path build = workspace.compileFolder(run.siteId(), run.id());
        try {
            executor.compile(workspace.javaFolder(run.siteId()), classes, build);
            if (run.status() != RunStatus.RUNNING) return;
            TestExecutor.Execution started = executor.start(build, classes, environment, run);
            run.attach(started);
            boolean passed = started.await();
            // before the run ends, so the page finds them when it sees the end; a stopped run's come after it, and the page
            // reads the run again while they are pending
            publishEvidence(run);
            RunRecord ran = run.record();
            // each end below is kept only if the run is still under way: a stop, told first, stays
            if (!passed || ran.failed() > 0) run.end(RunStatus.FAILED, null);
            else switch (ran.statusWithoutFailure()) {
                case ERROR -> run.end(RunStatus.ERROR, Said.of("runs.noTestRan"));
                case SKIPPED -> run.end(RunStatus.SKIPPED, ran.passed() == 0 ? Said.of("runs.allSkipped")
                        : Said.of("runs.someSkipped", ran.skipped(), ran.testClasses().size()));
                default -> run.end(RunStatus.PASSED, null);
            }
        } catch (JTestsException refused) {
            run.end(RunStatus.ERROR, refused.said());
        } catch (TestExecutionException | RuntimeException failed) {
            // javac's diagnostics, a JVM's: words JTests did not write
            run.end(RunStatus.ERROR, failed.getMessage() == null ? Said.NOTHING : Said.asIs(failed.getMessage()));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            run.end(RunStatus.CANCELLED, Said.of("runs.interrupted"));
        } finally {
            // a run stopped or failed to start: what it left, scrubbed all the same
            publishEvidence(run);
            // whatever happened, the run is no longer under way: the next one can start
            run.end(RunStatus.ERROR, Said.of("runs.noResult"));
            // the record first: a build folder that will not go must not cost the run its record
            try {
                workspace.writeRun(run.record());
            } catch (RuntimeException unwritten) {
                LOG.warning(() -> "run " + run.id() + " not recorded: " + unwritten.getMessage());
            }
            try {
                Workspace.deleteTree(build);
            } catch (RuntimeException left) {
                LOG.warning(() -> "run " + run.id() + "'s build left in " + build + ": " + left.getMessage());
            }
            LOG.info(() -> "run " + run.id() + " " + run.status().jsonName());
            recording.remove(run.id());
        }
    }
}
