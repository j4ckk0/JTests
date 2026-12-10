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

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.logging.Logger;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.OwnAddress;
import org.jtools.jtests.core.port.TestExecutor;
import org.jtools.jtests.core.port.TestExecutor.TestExecutionException;
import org.jtools.jtests.core.plan.TestPlan;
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
            if (current != null && current.status() == RunStatus.RUNNING) throw new JTestsException("A run is under way: wait for it, or stop it.");
            boolean ofSuite = suite != null && !suite.isEmpty();
            List<String> classes = ofSuite ? List.of(suite) : tests == null ? List.of() : List.copyOf(tests);
            if (classes.isEmpty()) throw new JTestsException("Choose the tests to run, or a suite.");
            List<String> testsRun = new ArrayList<>();
            for (String name : classes) {
                if (!workspace.hasClass(siteId, name)) throw new JTestsException("This site has no test or suite " + name + ".");
                testsRun.addAll(library.isSuite(siteId, name) ? workspace.suite(siteId, name).tests() : List.of(name));
            }
            library.bringUpToDate(siteId, testsRun);
            Credentials login = sites.login(siteId);
            boolean logsIn = testsRun.stream().anyMatch(name -> TestEnvironment.readsLogin(workspace.source(siteId, name)));
            if (logsIn && login.isEmpty()) throw new JTestsException("These tests log in: give the login of " + site.name() + " for this session first.");
            String id = Workspace.newRunId();
            Map<String, String> browser = browserEnvironment.get();
            Map<String, String> environment = TestEnvironment.forRun(browser, site.url(), logsIn ? login : Credentials.none(), watch,
                    workspace.runFolder(siteId, id));
            String title = ofSuite ? workspace.suite(siteId, suite).title() : String.join(", ", classes);
            TestRun run = new TestRun(id, siteId, title, browser.getOrDefault(TestEnvironment.CHANNEL, "chromium"), classes, login);
            current = run;
            Thread.ofPlatform().name("jtests-run").daemon().start(() -> execute(run, classes, environment));
            return run;
        }
    }

    /** A run: the one under way, or one the workspace kept. */
    public RunRecord find(String siteId, String id) {
        TestRun live = current;
        if (live != null && live.id().equals(id) && live.siteId().equals(siteId)) return live.record();
        if (!Workspace.isRunId(id)) throw new JTestsException("\"" + id + "\" is not a run.");
        return workspace.runs(sites.require(siteId).id(), Workspace.RUNS_LISTED * 10).stream().filter(run -> run.id().equals(id))
                .findFirst().orElseThrow(() -> new JTestsException("No run " + id + " for this site."));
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
        return RunReport.markdown(run, sites.require(siteId), plans, screenshots(siteId, id));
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

    /** Stops the run under way, its browser with it. */
    public void cancel(String id) {
        TestRun live = current;
        if (live == null || !live.id().equals(id) || !live.cancel("Stopped by the user.")) throw new JTestsException("This run is not under way.");
    }

    /** The program's end: a run under way is stopped. */
    void close() {
        TestRun live = current;
        if (live != null) live.cancel("JTests stopped.");
    }

    private void execute(TestRun run, List<String> classes, Map<String, String> environment) {
        Path build = workspace.compileFolder(run.siteId(), run.id());
        try {
            executor.compile(workspace.javaFolder(run.siteId()), classes, build);
            if (run.status() != RunStatus.RUNNING) return;
            TestExecutor.Execution started = executor.start(build, classes, environment, run);
            run.attach(started);
            boolean passed = started.await();
            RunRecord ran = run.record();
            // each end below is kept only if the run is still under way: a stop, told first, stays
            if (!passed || ran.failed() > 0) run.end(RunStatus.FAILED, null);
            else switch (ran.statusWithoutFailure()) {
                case ERROR -> run.end(RunStatus.ERROR, "No test ran: is it a JUnit test class, with a @Test method?");
                case SKIPPED -> run.end(RunStatus.SKIPPED, ran.passed() == 0 ? "Every test was skipped."
                        : ran.skipped() + " of " + ran.testClasses().size() + " tests did not run: a run passes only when each of its tests did.");
                default -> run.end(RunStatus.PASSED, null);
            }
        } catch (TestExecutionException | RuntimeException failed) {
            run.end(RunStatus.ERROR, failed.getMessage());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            run.end(RunStatus.CANCELLED, "Interrupted.");
        } finally {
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
        }
    }
}
