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
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.logging.Logger;

import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.WebAddress;
import org.jtools.jtests.core.port.TestExecutor;
import org.jtools.jtests.core.port.TestExecutor.TestExecutionException;
import org.jtools.jtests.core.plan.PlanEdit;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.script.JavaNames;
import org.jtools.jtests.core.script.JUnitTestWriter;
import org.jtools.jtests.core.script.SuiteWriter;
import org.jtools.jtests.core.step.InvalidStepException;

/**
 * Each site's tests and suites: a test Build saved, or one written by hand in the workspace, and the suites made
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

    /** The site's tests, each with its last result in the runs listed, and the suites that run it. */
    public List<SavedTest> tests(String siteId) {
        sites.require(siteId);
        List<String> suites = workspace.suiteNames(siteId);
        List<TestSuite> suitesRead = suites.stream().map(name -> {
            try {
                return workspace.suite(siteId, name);
            } catch (IllegalArgumentException unreadable) {
                // a suite's file broken by hand: the tests are listed all the same, as in no suite
                return new TestSuite(name, "", List.of());
            }
        }).toList();
        List<RunRecord> runs = workspace.runs(siteId, Workspace.RUNS_LISTED);
        return workspace.javaClasses(siteId).stream().filter(name -> !suites.contains(name)).map(name -> {
            Optional<TestRecord> record = workspace.testRecord(siteId, name);
            Optional<LastResult> last = lastResult(runs, name);
            return new SavedTest(name, record.map(TestRecord::request).orElse(""), record.map(TestRecord::created).orElse(""),
                    record.map(TestRecord::checks).orElse(-1), record.isEmpty(),
                    last.map(LastResult::status).orElse(""), last.map(LastResult::at).orElse(""),
                    record.map(TestRecord::plan).isPresent(), record.map(saved -> editedByHand(siteId, name, saved)).orElse(false),
                    suitesRead.stream().filter(suite -> suite.tests().contains(name)).map(TestSuite::name).toList());
        }).toList();
    }

    /**
     * A test's plan, to play in Demo: refused for a test that has none — written by hand, or by JTests 1.0.0 — and
     * for one whose file was edited by hand since, which its plan no longer describes. It is on the site's address as
     * it is now ({@link TestPlan#rebasedOn}): Build and Demo go where the site is, its file following once JTests next
     * writes it.
     */
    public TestPlan plan(String siteId, String name) {
        Site site = sites.require(siteId);
        TestRecord record = workspace.testRecord(siteId, name).orElseThrow(() -> new JTestsException(
                "The test " + name + " was written by hand: it has no plan to show."));
        if (record.plan() == null) throw new JTestsException("The test " + name + " has no plan to show: it was saved before plans were kept.");
        if (editedByHand(siteId, name, record)) {
            throw new JTestsException("The test " + name + " was edited by hand since it was saved: its plan no longer says what it does.");
        }
        return onTheSiteNow(site, record.plan());
    }

    /** A plan moved onto the site's address as it is now: the same site, perhaps in another environment than its own. */
    private static TestPlan onTheSiteNow(Site site, TestPlan plan) {
        return plan.rebasedOn(WebAddress.parse(site.url()));
    }

    /**
     * Edits a test's plan ({@link TestPlan#edited}) — its steps reordered, deleted, explained otherwise, an expected
     * result dropped — and writes its file again from it; refused, the test kept as it was, when the file does not
     * compile.
     */
    public SavedTest editPlan(String siteId, String name, List<PlanEdit> edits) {
        synchronized (lock) {
            TestPlan edited = plan(siteId, name).edited(edits);
            writeFromPlan(siteId, edited, workspace.source(siteId, name));
            LOG.info(() -> "plan edited: " + siteId + "/" + name);
            return savedTest(siteId, name);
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
     * Why that name cannot be a new test or suite of the site — not a Java class name, or a test's or suite's
     * already —; null when it can. The one rule for a new name: the page asks it as the name is typed, and a new test
     * or suite is saved only under a name it accepts.
     */
    public String nameRefusal(String siteId, String name) {
        String className = name == null ? "" : name.strip();
        String refusal = JavaNames.refusal(className);
        if (refusal != null) return refusal;
        boolean taken = tests(siteId).stream().anyMatch(test -> test.name().equals(className))
                || suites(siteId).stream().anyMatch(suite -> suite.name().equals(className));
        return taken ? "This site already has a test or suite named " + className + "." : null;
    }

    /**
     * Saves the test Build works on as it stands: a new test added, or the file of one JTests saved before written
     * again from its plan — refused for a name a suite, or a test written or edited by hand, has; and when the file
     * does not compile, the test then kept as it was.
     */
    public SavedTest save(String siteId, TestPlan given) {
        synchronized (lock) {
            // a test Build loaded before the site's address changed is written at the address it has now
            TestPlan test = onTheSiteNow(sites.require(siteId), given);
            String name = test.className();
            if (!workspace.hasClass(siteId, name)) return add(siteId, test);
            TestPlan kept = plan(siteId, name);   // refuses a class that is not a test JTests wrote, as it wrote it
            String previous = workspace.source(siteId, name);
            // unchanged: its file keeps its date, and the last run its marks
            if (kept.equals(test) && previous.equals(JUnitTestWriter.write(test))) return savedTest(siteId, name);
            writeFromPlan(siteId, test, previous);
            LOG.info(() -> "test kept: " + siteId + "/" + name);
            return savedTest(siteId, name);
        }
    }

    /**
     * Adds a new test, under its class name: refused when the name cannot be a new test's ({@link #nameRefusal}), and
     * when the test does not compile — nothing is kept then.
     */
    private SavedTest add(String siteId, TestPlan test) {
        String name = test.className();
        String refusal = nameRefusal(siteId, name);
        if (refusal != null) throw new JTestsException(refusal);
        writeFromPlan(siteId, test, null);
        LOG.info(() -> "test saved: " + siteId + "/" + name);
        return savedTest(siteId, name);
    }

    /**
     * Puts a test read from a JTests file in the site ({@link TestTransfer}): its plan, on the site's address as it is
     * now, written as JTests writes its tests — a new test, or in place of the site's test of that name, whatever that
     * one was (written or edited by hand, saved without its plan). Refused for a name a suite has, or one a new test
     * cannot have; and when the file does not compile, the site's test then as it was. {@code created}: when the test
     * was first saved, where it was made.
     */
    SavedTest putPlan(String siteId, TestPlan given, String created) {
        synchronized (lock) {
            TestPlan test = onTheSiteNow(sites.require(siteId), given);
            String name = test.className();
            String previous = previousSource(siteId, name);
            writeFromPlan(siteId, test, previous, created);
            LOG.info(() -> "test imported: " + siteId + "/" + name);
            return savedTest(siteId, name);
        }
    }

    /**
     * Puts Java written by hand, read from a JTests file, in the site as a test written by hand: a new test, or in
     * place of the site's test of that name, its record deleted: JTests did not write it. Refused as
     * {@link #putPlan} is.
     */
    SavedTest putJava(String siteId, String name, String source) {
        synchronized (lock) {
            sites.require(siteId);
            String previous = previousSource(siteId, name);
            workspace.writeSource(siteId, name, source);
            compileOrRestore(siteId, name, previous);
            workspace.deleteTestRecord(siteId, name);
            LOG.info(() -> "test written by hand imported: " + siteId + "/" + name);
            return savedTest(siteId, name);
        }
    }

    /** The source of the site's test that an imported one takes the place of; null for a name that can be a new test's. */
    private String previousSource(String siteId, String name) {
        if (isSuite(siteId, name)) throw new JTestsException("A suite of this site is named " + name + ".");
        if (workspace.hasClass(siteId, name)) return workspace.source(siteId, name);
        String refusal = nameRefusal(siteId, name);
        if (refusal != null) throw new JTestsException(refusal);
        return null;
    }

    /**
     * Writes a test's file from its plan, then its record — what it was asked, when it was first saved, its plan, its
     * file's fingerprint —; refused, the test as it was, when the file does not compile. {@code previous}: its source
     * until now; null for a new test, saved now.
     */
    private void writeFromPlan(String siteId, TestPlan plan, String previous) {
        writeFromPlan(siteId, plan, previous, previous == null ? Instant.now().toString()
                : workspace.testRecord(siteId, plan.className()).orElseThrow().created());
    }

    /** The same, the test first saved at {@code created}. */
    private void writeFromPlan(String siteId, TestPlan plan, String previous, String created) {
        String name = plan.className();
        String source = JUnitTestWriter.write(plan);
        workspace.writeSource(siteId, name, source);
        compileOrRestore(siteId, name, previous);
        workspace.writeTestRecord(siteId, name, new TestRecord(plan.request(), created, plan.checks(),
                keepable(siteId, plan) ? plan : null, hash(source)));
    }

    /**
     * Brings up to date, before a run, the files of these tests that JTests wrote and nobody edited since: one whose
     * plan, on the site's address as it is now, no longer writes the file as it is — the site moved to another
     * environment, or JTests writes its tests otherwise — is written again from it, its record with it, so that what
     * runs is what the plan says, where the site is. A test written or edited by hand, a suite, and a test saved before
     * plans were kept are left as they are; one whose new file does not compile too, the log saying why.
     */
    void bringUpToDate(String siteId, List<String> names) {
        Site site = sites.require(siteId);
        for (String name : names) {
            Optional<TestRecord> record = workspace.testRecord(siteId, name);
            if (record.isEmpty() || record.get().plan() == null || record.get().sourceHash() == null || !workspace.hasClass(siteId, name)) continue;
            String source = workspace.source(siteId, name);
            if (!record.get().sourceHash().equals(hash(source))) continue;
            TestPlan plan = onTheSiteNow(site, record.get().plan());
            if (JUnitTestWriter.write(plan).equals(source)) continue;
            try {
                writeFromPlan(siteId, plan, source);
                LOG.info(() -> "test written again for " + site.url() + ": " + siteId + "/" + name);
            } catch (JTestsException refused) {
                LOG.warning(() -> "test " + siteId + "/" + name + " left as it was: " + refused.getMessage());
            }
        }
    }

    /** The site's test of that name, as {@link #tests} lists it. */
    private SavedTest savedTest(String siteId, String name) {
        return tests(siteId).stream().filter(test -> test.name().equals(name)).findFirst().orElseThrow();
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

    /**
     * Creates a suite of the site's tests, in that order, and writes its Java class: refused, as a new test is, for a
     * name the site has already — a test's or a suite's —, which a creation must never replace.
     */
    public TestSuite createSuite(String siteId, String name, String title, List<String> tests) {
        synchronized (lock) {
            String refusal = nameRefusal(siteId, name);
            if (refusal != null) throw new JTestsException(refusal);
            return saveSuite(siteId, name, title, tests);
        }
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
        Path check = workspace.compileFolder(siteId, Workspace.newRunId());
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
