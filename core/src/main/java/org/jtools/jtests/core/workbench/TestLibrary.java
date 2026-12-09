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

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Logger;

import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.port.TestExecutor;
import org.jtools.jtests.core.port.TestExecutor.TestExecutionException;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.script.JavaNames;
import org.jtools.jtests.core.script.PlaywrightTestWriter;
import org.jtools.jtests.core.script.SuiteWriter;
import org.jtools.jtests.core.step.GuideStep;
import org.jtools.jtests.core.step.InvalidStepException;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.step.StepParser;

/**
 * Each site's tests and suites: a test the chat saved, or one written by hand in the workspace, and the suites made
 * of them. A class is kept only once it compiles.
 */
public final class TestLibrary {

    private static final Logger LOG = Logger.getLogger(TestLibrary.class.getName());

    private final Workspace workspace;
    private final TestExecutor executor;
    private final Sites sites;
    /** The workbench's one lock: a test is not deleted while a suite takes it in, nor while its site is deleted. */
    private final Object lock;

    TestLibrary(Workspace workspace, TestExecutor executor, Sites sites, Object lock) {
        this.workspace = workspace;
        this.executor = executor;
        this.sites = sites;
        this.lock = lock;
    }

    // the tests

    /** The site's tests, each with its last result in the runs listed. */
    public List<SavedTest> tests(String siteId) {
        sites.require(siteId);
        List<String> suites = workspace.suiteNames(siteId);
        List<RunRecord> runs = workspace.runs(siteId, Workspace.RUNS_LISTED);
        return workspace.javaClasses(siteId).stream().filter(name -> !suites.contains(name)).map(name -> {
            Optional<TestRecord> record = workspace.testRecord(siteId, name);
            Optional<LastResult> last = lastResult(runs, name);
            return new SavedTest(name, record.map(TestRecord::request).orElse(""), record.map(TestRecord::created).orElse(""),
                    record.map(TestRecord::checks).orElse(-1), record.isEmpty(),
                    last.map(LastResult::status).orElse(""), last.map(LastResult::at).orElse(""),
                    record.map(TestRecord::plan).isPresent(), record.map(saved -> editedByHand(siteId, name, saved)).orElse(false));
        }).toList();
    }

    /**
     * A test's plan, to play in Demo: refused for a test that has none — written by hand, or by JTests 1.0.0 — and
     * for one whose file was edited by hand since, which its plan no longer describes.
     */
    public TestPlan plan(String siteId, String name) {
        sites.require(siteId);
        TestRecord record = workspace.testRecord(siteId, name).orElseThrow(() -> new JTestsException(
                "The test " + name + " was written by hand: it has no plan to show."));
        if (record.plan() == null) throw new JTestsException("The test " + name + " has no plan to show: it was saved before plans were kept.");
        if (editedByHand(siteId, name, record)) {
            throw new JTestsException("The test " + name + " was edited by hand since it was saved: its plan no longer says what it does.");
        }
        return record.plan();
    }

    /**
     * Edits a test's plan — its steps reordered, deleted, explained otherwise, an expected result dropped — and writes
     * its file again from it; refused, the test kept as it was, when the file does not compile.
     */
    public SavedTest editPlan(String siteId, String name, List<PlanEdit> edits) {
        synchronized (lock) {
            TestPlan plan = plan(siteId, name);
            // every step may go: the test still opens the site, and logs in
            if (edits == null) throw new JTestsException("No steps given: show the test again.");
            List<PlanStep> steps = new ArrayList<>();
            Set<Integer> taken = new HashSet<>();
            for (PlanEdit edit : edits) {
                if (edit.from() < 0 || edit.from() >= plan.steps().size() || !taken.add(edit.from())) {
                    throw new JTestsException("These are not the steps of " + name + "'s plan: show it again.");
                }
                String caption = edit.caption() == null ? "" : edit.caption().strip();
                int number = plan.stepNumber(steps.size());
                if (caption.isEmpty()) throw new JTestsException("Step " + number + " needs its explanation: what it does, for the person.");
                if (caption.length() > StepParser.MAX_CAPTION) {
                    throw new JTestsException("Step " + number + "'s explanation is longer than " + StepParser.MAX_CAPTION + " characters.");
                }
                PlanStep saved = plan.steps().get(edit.from());
                GuideStep action = saved.action();
                steps.add(new PlanStep(new GuideStep(action.action(), action.target(), action.value(), caption),
                        edit.keepExpected() ? saved.expected() : null));
            }
            TestPlan edited = new TestPlan(plan.className(), plan.request(), plan.url(), plan.origin(), plan.loginSteps(),
                    plan.loggedInByHand(), plan.start(), steps);
            String previous = workspace.source(siteId, name);
            String source = PlaywrightTestWriter.write(edited);
            workspace.writeSource(siteId, name, source);
            compileOrRestore(siteId, name, previous);
            TestRecord record = workspace.testRecord(siteId, name).orElseThrow();
            workspace.writeTestRecord(siteId, name, new TestRecord(record.request(), record.created(), edited.checks(), edited, hash(source)));
            LOG.info(() -> "plan edited: " + siteId + "/" + name);
            return tests(siteId).stream().filter(test -> test.name().equals(name)).findFirst().orElseThrow();
        }
    }

    /**
     * Whether a plan reads back as it is written, through the checks of a model's answer — a plan that does not (a
     * site that redirects to another one, say) would be left out on reading: the test is then kept without its plan,
     * and the log says why.
     */
    private static boolean keepable(String siteId, TestPlan plan) {
        try {
            if (PlanJson.read(plan.className(), plan.request(), PlanJson.of(plan)).equals(plan)) return true;
            LOG.warning(() -> "the plan of " + siteId + "/" + plan.className() + " does not read back as it is: kept without it");
        } catch (InvalidStepException | RuntimeException refused) {
            LOG.warning(() -> "the plan of " + siteId + "/" + plan.className() + " is kept without: " + refused.getMessage());
        }
        return false;
    }

    /** Whether a test's file changed since JTests wrote it from its plan: its fingerprint is no longer the one kept. */
    private boolean editedByHand(String siteId, String name, TestRecord record) {
        return record.sourceHash() != null && workspace.hasClass(siteId, name) && !record.sourceHash().equals(hash(workspace.source(siteId, name)));
    }

    /** A test's or a suite's Java source, as the workspace holds it: what runs. */
    public String source(String siteId, String className) {
        sites.require(siteId);
        return workspace.source(siteId, className);
    }

    /**
     * Saves a test the chat wrote, under its class name: refused when the name is taken or not a Java class name, and
     * when the test does not compile — nothing is kept then.
     */
    public SavedTest saveTest(String siteId, TestPlan test) {
        synchronized (lock) {
            sites.require(siteId);
            String name = test.className();
            String refusal = JavaNames.refusal(name);
            if (refusal != null) throw new JTestsException(refusal);
            if (workspace.hasClass(siteId, name)) throw new JTestsException("A test or suite of this site is named " + name + ": choose another name.");
            String source = PlaywrightTestWriter.write(test);
            workspace.writeSource(siteId, name, source);
            compileOrRestore(siteId, name, null);
            workspace.writeTestRecord(siteId, name, new TestRecord(test.request(), Instant.now().toString(), test.checks(),
                    keepable(siteId, test) ? test : null, hash(source)));
            LOG.info(() -> "test saved: " + siteId + "/" + name);
            return tests(siteId).stream().filter(saved -> saved.name().equals(name)).findFirst().orElseThrow();
        }
    }

    /**
     * Keeps the test the chat works on as it stands: a new test saved, or the file of one JTests saved before written
     * again from its plan — refused for a name a suite, or a test written or edited by hand, has; and when the file
     * does not compile, the test then kept as it was.
     */
    public SavedTest keepTest(String siteId, TestPlan test) {
        synchronized (lock) {
            sites.require(siteId);
            String name = test.className();
            if (!workspace.hasClass(siteId, name)) return saveTest(siteId, test);
            TestPlan kept = plan(siteId, name);   // refuses a class that is not a test JTests wrote, as it wrote it
            String previous = workspace.source(siteId, name);
            String source = PlaywrightTestWriter.write(test);
            // unchanged: its file keeps its date, and the last run its marks
            if (kept.equals(test) && previous.equals(source)) return tests(siteId).stream().filter(one -> one.name().equals(name)).findFirst().orElseThrow();
            workspace.writeSource(siteId, name, source);
            compileOrRestore(siteId, name, previous);
            TestRecord record = workspace.testRecord(siteId, name).orElseThrow();
            workspace.writeTestRecord(siteId, name, new TestRecord(test.request(), record.created(), test.checks(),
                    keepable(siteId, test) ? test : null, hash(source)));
            LOG.info(() -> "test kept: " + siteId + "/" + name);
            return tests(siteId).stream().filter(saved -> saved.name().equals(name)).findFirst().orElseThrow();
        }
    }

    /**
     * The test's last run, when it ran the test as it is now: the newest run of that test alone, started after its
     * file was last written — an older run's step 4 may be another step.
     */
    public Optional<RunRecord> lastRunOf(String siteId, String name) {
        sites.require(siteId);
        if (!workspace.hasClass(siteId, name)) return Optional.empty();
        Instant written = workspace.lastWritten(siteId, name);
        for (RunRecord run : workspace.runs(siteId, Workspace.RUNS_LISTED)) {
            if (!run.classes().equals(List.of(name))) continue;
            return Instant.parse(run.startedAt()).isAfter(written) ? Optional.of(run) : Optional.empty();
        }
        return Optional.empty();
    }

    /** Deletes a test, once no suite has it. */
    public void deleteTest(String siteId, String name) {
        synchronized (lock) {
            sites.require(siteId);
            if (tests(siteId).stream().noneMatch(test -> test.name().equals(name))) throw new JTestsException("This site has no test " + name + ".");
            for (TestSuite suite : suites(siteId)) {
                if (suite.tests().contains(name)) throw new JTestsException("The suite " + suite.name() + " has " + name + ": take it out first.");
            }
            workspace.deleteClass(siteId, name);
            workspace.deleteTestRecord(siteId, name);
        }
    }

    // the suites

    public List<TestSuite> suites(String siteId) {
        sites.require(siteId);
        return workspace.suiteNames(siteId).stream().map(name -> workspace.suite(siteId, name)).toList();
    }

    /** Saves a suite of the site's tests, in that order, and writes its Java class; a suite of that name is replaced. */
    public TestSuite saveSuite(String siteId, String name, String title, List<String> tests) {
        synchronized (lock) {
            sites.require(siteId);
            String refusal = JavaNames.refusal(name);
            if (refusal != null) throw new JTestsException(refusal);
            boolean replacing = workspace.suiteNames(siteId).contains(name);
            if (!replacing && workspace.hasClass(siteId, name)) throw new JTestsException("A test of this site is named " + name + ": choose another name.");
            if (tests == null || tests.isEmpty()) throw new JTestsException("A suite needs at least one test.");
            List<String> known = tests(siteId).stream().map(SavedTest::name).toList();
            for (String test : tests) if (!known.contains(test)) throw new JTestsException("This site has no test " + test + ".");
            String shown = title == null || title.isBlank() ? name : title.strip();
            String previous = replacing ? workspace.source(siteId, name) : null;
            workspace.writeSource(siteId, name, SuiteWriter.write(name, shown, tests));
            compileOrRestore(siteId, name, previous);
            TestSuite suite = new TestSuite(name, shown, List.copyOf(tests));
            workspace.writeSuite(siteId, suite);
            return suite;
        }
    }

    public void deleteSuite(String siteId, String name) {
        synchronized (lock) {
            sites.require(siteId);
            if (!isSuite(siteId, name)) throw new JTestsException("This site has no suite " + name + ".");
            workspace.deleteClass(siteId, name);
            workspace.deleteSuiteRecord(siteId, name);
        }
    }

    boolean isSuite(String siteId, String name) { return workspace.suiteNames(siteId).contains(name); }

    /**
     * Compiles a class just written; when it does not compile, javac's words refuse it and the class is as it was —
     * its previous source back, or none.
     */
    private void compileOrRestore(String siteId, String name, String previous) {
        Path check = workspace.buildFolder(siteId, Workspace.newRunId());
        try {
            executor.compile(workspace.javaFolder(siteId), List.of(name), check);
        } catch (TestExecutionException failed) {
            if (previous == null) workspace.deleteClass(siteId, name);
            else workspace.writeSource(siteId, name, previous);
            throw new JTestsException(name + " does not compile:\n" + failed.getMessage());
        } finally {
            Workspace.deleteTree(check);
        }
    }

    /** The source's fingerprint: a test file that no longer has it was edited by hand since it was written. */
    static String hash(String source) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(source.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /** A test's last result in a site's runs: how it ended, and when the run started. */
    private record LastResult(String status, String at) {}

    /** The test's result in the newest of these runs that ran it. */
    private static Optional<LastResult> lastResult(List<RunRecord> runs, String test) {
        for (RunRecord run : runs) {
            Optional<LastResult> found = run.outcomeOf(test).map(outcome -> new LastResult(outcome.jsonName(), run.startedAt()));
            if (found.isPresent()) return found;
        }
        return Optional.empty();
    }
}
