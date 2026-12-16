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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.jtools.jtests.core.Platform;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Versions;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.port.TestExecutor;
import org.jtools.jtests.core.port.TestExecutor.TestExecutionException;
import org.jtools.jtests.core.script.JUnitTestWriter;
import org.jtools.jtests.core.script.SuiteWriter;
import org.jtools.jtests.core.workbench.TransferFile.TransferredTest;

/**
 * A site's tests and suites taken out of JTests, and brought in. Out: a JTests file ({@link TransferFile}), a Maven
 * or Gradle project ({@link JavaBuildProject}), a Playwright Test project ({@link PlaywrightProject}), or a ready-to-run
 * suite ({@link RunnableSuite}) written to the exports folder. In: a JTests file, once a preview has said what the
 * import would do.
 *
 * <p>The import's rules, one decision for the preview and the import alike ({@link #decide}). A plan is data: read
 * with the checks of a model's answer, moved onto the site's address, its Java written by JTests. Java written by hand
 * is code that runs on this computer when its test runs: imported only when the user says they trust where the file
 * comes from. A name the site has already is replaced, or kept as it is, as the user chooses — never a test by a
 * suite, nor a suite by a test. A suite is written by JTests from its list, once each of its tests is the site's.
 */
public final class TestTransfer {

    private static final Logger LOG = Logger.getLogger(TestTransfer.class.getName());

    /**
     * What an export is: a JTests file, a project of the tests for Maven or Gradle, or a Playwright Test project in
     * TypeScript — of the tests JTests wrote from their plan only.
     */
    public enum Format {
        JTESTS, MAVEN, GRADLE, PLAYWRIGHT;

        public String jsonName() { return name().toLowerCase(Locale.ROOT); }

        public static Optional<Format> fromJsonName(String name) {
            for (Format format : values()) if (format.jsonName().equals(name)) return Optional.of(format);
            return Optional.empty();
        }
    }

    /** An export: the file's name, its media type and its bytes, as a download gives them. */
    public record Export(String fileName, String contentType, byte[] bytes) {}

    /** A ready-to-run suite, written: its file, in the exports folder, its name and size, and the platform it runs on. */
    public record RunnableExport(Path file, String fileName, long size, Platform platform) {}

    /** The names of the files a ready-to-run export writes: what the download of one accepts, and nothing else. */
    private static final Pattern RUNNABLE_FILE = Pattern.compile("[a-z0-9][a-z0-9-]{0,39}-[A-Za-z][A-Za-z0-9]{0,63}-(linux|windows)\\.(tar\\.gz|zip)");

    /**
     * What the user chose for an import: whether the tests and suites the site has already, under a name the file
     * has too, are replaced (else they are kept as they are); whether Java written by hand is imported — they trust
     * where the file comes from.
     */
    public record Choices(boolean replace, boolean trustHandWritten) {}

    /** What an import does with a test or a suite: adds it, replaces the site's of that name, or leaves it out. */
    public enum Action {
        ADD, REPLACE, SKIP;

        public String jsonName() { return name().toLowerCase(Locale.ROOT); }
    }

    /**
     * A test of the file: what it does, whether it is Java written by hand and why it has no plan, whether the site
     * has a test of that name, and what the import does with it — with why, when it is left out.
     */
    public record TestItem(String name, String request, boolean handWritten, String note, boolean exists, Action action, String reason) {

        TestItem leftOut(String why) { return new TestItem(name, request, handWritten, note, exists, Action.SKIP, why); }
    }

    /** A suite of the file: its title and tests, whether the site has a suite of that name, and what the import does with it. */
    public record SuiteItem(String name, String title, List<String> tests, boolean exists, Action action, String reason) {

        SuiteItem leftOut(String why) { return new SuiteItem(name, title, tests, exists, Action.SKIP, why); }
    }

    /**
     * What an import of a file does, test by test and suite by suite: before it, for the user's choices — the
     * preview —, or once done. With what the file says of itself: the site it was exported from, the JTests that
     * wrote it, and when.
     */
    public record ImportReport(String fromSite, String fromUrl, String jtests, String exportedAt, List<TestItem> tests, List<SuiteItem> suites) {

        /** How many of its tests are Java written by hand: the import asks the user's trust for them. */
        public long handWritten() { return tests.stream().filter(TestItem::handWritten).count(); }
    }

    private final Workspace workspace;
    private final Sites sites;
    private final TestLibrary library;
    private final TestExecutor executor;
    /** What a ready-to-run suite carries from this JTests: found when one is made, refused with why when missing. */
    private final Supplier<RunnableParts> runnableParts;
    /** The workbench's one lock: no test or suite changes between what an import decides and what it does. */
    private final Object lock;
    /** A ready-to-run suite being written: one at a time, each a few hundred megabytes. */
    private final AtomicBoolean writingRunnable = new AtomicBoolean();

    TestTransfer(Workspace workspace, Sites sites, TestLibrary library, TestExecutor executor, Supplier<RunnableParts> runnableParts, Object lock) {
        this.workspace = workspace;
        this.sites = sites;
        this.library = library;
        this.executor = executor;
        this.runnableParts = runnableParts;
        this.lock = lock;
    }

    // out

    /**
     * Exports these tests and suites of the site — a suite's tests with it —, in that format. A project holds the
     * tests' Java as JTests writes them now: the tests it wrote and nobody edited are first brought up to date, as
     * before a run, so that they read the site's address from {@code JTESTS_SITE_URL}.
     */
    public Export export(String siteId, List<String> testNames, List<String> suiteNames, Format format) {
        synchronized (lock) {
            // a project of Java takes the tests' files brought up to date; the others, their plans on the site's address now
            Chosen chosen = choose(siteId, testNames, suiteNames, format == Format.MAVEN || format == Format.GRADLE);
            Site site = chosen.site();
            String now = Instant.now().truncatedTo(ChronoUnit.SECONDS).toString();
            String base = site.id() + "-tests";
            LOG.info(() -> "exported as " + format.jsonName() + ": " + siteId + "/" + chosen.names());
            if (format == Format.JTESTS) {
                return new Export(base + ".jtests.json", "application/json; charset=utf-8",
                        file(site, chosen.tests(), chosen.suites(), now).write().getBytes(StandardCharsets.UTF_8));
            }
            if (format == Format.PLAYWRIGHT) {
                PlaywrightProject.Contents contents = new PlaywrightProject.Contents(site, chosen.suites(), plans(site, chosen.tests()));
                return new Export(base + "-" + format.jsonName() + ".zip", "application/zip",
                        ArchiveOut.zipped(projectName(site), PlaywrightProject.files(contents, now.substring(0, 10))));
            }
            JavaBuildProject.Contents contents = contents(site, chosen.tests(), chosen.suites());
            return new Export(base + "-" + format.jsonName() + ".zip", "application/zip",
                    ArchiveOut.zipped(JavaBuildProject.artifact(contents), JavaBuildProject.files(contents, format, now.substring(0, 10))));
        }
    }

    /**
     * Exports these tests and suites of the site as a ready-to-run suite ({@link RunnableSuite}), for the platform
     * this JTests runs on, into the exports folder ({@link Workspace#exportsFolder()}), a file of the same name
     * replaced: the tests brought up to date and compiled as a run compiles them, under the workbench's lock; the
     * archive written after it, a few hundred megabytes, the workbench free meanwhile. Refused, nothing written,
     * when a part it carries or its licence is missing, when a class does not compile, and while another is written.
     */
    public RunnableExport exportRunnable(String siteId, List<String> testNames, List<String> suiteNames) {
        if (!writingRunnable.compareAndSet(false, true)) throw new JTestsException("A ready-to-run suite is being written: wait for it to end.");
        Path build = null;
        try {
            RunnableParts parts = runnableParts.get();
            RunnableSuite.check(parts);
            RunnableSuite.Contents contents;
            String name;
            synchronized (lock) {
                Chosen chosen = choose(siteId, testNames, suiteNames, true);
                contents = RunnableSuite.Contents.of(contents(chosen.site(), chosen.tests(), chosen.suites()));
                name = RunnableSuite.name(chosen.site(), chosen.tests(), chosen.suites(), parts.platform());
                build = workspace.compileFolder(siteId, Workspace.newRunId());
                executor.compile(workspace.javaFolder(siteId), List.copyOf(contents.project().sources().keySet()), build);
            }
            String fileName = name + parts.platform().extension();
            Path folder = Files.createDirectories(workspace.exportsFolder());
            Path file = folder.resolve(fileName), partial = folder.resolve(fileName + ".part");
            try {
                RunnableSuite.write(partial, name, contents, build, parts, Instant.now().truncatedTo(ChronoUnit.SECONDS).toString().substring(0, 10));
                Files.move(partial, file, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(partial);
            }
            long size = Files.size(file);
            LOG.info(() -> "exported ready to run: " + siteId + "/" + contents.classesRun() + " to " + file + ", " + size + " bytes");
            return new RunnableExport(file, fileName, size, parts.platform());
        } catch (TestExecutionException refused) {
            throw new JTestsException("The tests do not compile:\n" + refused.getMessage());
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        } finally {
            writingRunnable.set(false);
            if (build != null) Workspace.deleteTree(build);
        }
    }

    /** A ready-to-run suite written before, by its file's name, to download it: refused for any other name. */
    public Path exportedFile(String fileName) {
        if (fileName == null || !RUNNABLE_FILE.matcher(fileName).matches()) throw new JTestsException("\"" + fileName + "\" is not a ready-to-run suite's file.");
        Path file = workspace.exportsFolder().resolve(fileName);
        if (!Files.isRegularFile(file)) throw new JTestsException("No ready-to-run suite " + fileName + " in " + workspace.exportsFolder() + ".");
        return file;
    }

    /** What an export takes: the site, the suites chosen, and the tests — those chosen and the suites' —, by name. */
    private record Chosen(Site site, List<SavedTest> tests, List<TestSuite> suites, Set<String> names) {}

    /**
     * The site and what is chosen of it, each test once: refused for a test or suite it does not have.
     * {@code upToDate}: the tests JTests wrote and nobody edited written again first, as before a run — what an export
     * of Java takes.
     */
    private Chosen choose(String siteId, List<String> testNames, List<String> suiteNames, boolean upToDate) {
        Site site = sites.require(siteId);
        List<TestSuite> suites = new ArrayList<>();
        for (String name : new LinkedHashSet<>(suiteNames)) {
            if (!library.isSuite(siteId, name)) throw new JTestsException("This site has no suite " + name + ".");
            suites.add(workspace.suite(siteId, name));
        }
        Set<String> names = new LinkedHashSet<>(testNames);
        suites.forEach(suite -> names.addAll(suite.tests()));
        if (names.isEmpty()) throw new JTestsException("Choose the tests, or the suites, to export.");
        if (upToDate) library.bringUpToDate(siteId, List.copyOf(names));
        Map<String, SavedTest> onSite = library.tests(siteId).stream().collect(Collectors.toMap(SavedTest::name, Function.identity()));
        List<SavedTest> tests = new ArrayList<>();
        for (String name : names) {
            SavedTest test = onSite.get(name);
            if (test == null) throw new JTestsException("This site has no test " + name + ".");
            tests.add(test);
        }
        return new Chosen(site, tests, suites, names);
    }

    /** The JTests file of these tests and suites: a test JTests wrote and nobody edited as its plan, on the site's address now; any other as its Java. */
    private TransferFile file(Site site, List<SavedTest> tests, List<TestSuite> suites, String now) {
        List<TransferredTest> entries = tests.stream().map(test -> test.demoable()
                ? TransferredTest.ofPlan(test.name(), test.request(), test.created(), library.plan(site.id(), test.name()))
                : TransferredTest.ofJava(test.name(), test.request(), test.created(), workspace.source(site.id(), test.name()), whyJava(test))).toList();
        return new TransferFile(Versions.JTESTS, now, site.name(), site.url(), entries, suites);
    }

    /** Why a test goes as its Java: what JTests can say of how it was written. */
    private static String whyJava(SavedTest test) {
        if (test.writtenByHand()) return "written by hand";
        if (test.editedByHand()) return "edited by hand since JTests wrote it";
        return "saved by JTests without its plan";
    }

    /**
     * The plans of these tests, on the site's address now, for a project in another language than Java: refused,
     * naming them, when some have none that says what they do — written or edited by hand, or saved without it.
     */
    private List<TestPlan> plans(Site site, List<SavedTest> tests) {
        List<String> withoutPlan = tests.stream().filter(test -> !test.demoable()).map(SavedTest::name).toList();
        if (!withoutPlan.isEmpty()) {
            throw new JTestsException(String.join(", ", withoutPlan) + (withoutPlan.size() == 1 ? " has" : " have")
                    + " no plan that says what " + (withoutPlan.size() == 1 ? "it does" : "they do")
                    + " (Java written or edited by hand, or saved without its plan): JTests writes in TypeScript only the tests it wrote from their plan. "
                    + "Leave " + (withoutPlan.size() == 1 ? "it" : "them") + " out, or export a Maven or Gradle project.");
        }
        return tests.stream().map(test -> library.plan(site.id(), test.name())).toList();
    }

    /** A project's contents: each class's Java as the workspace holds it, and whether JTests wrote each as it writes them now. */
    private JavaBuildProject.Contents contents(Site site, List<SavedTest> tests, List<TestSuite> suites) {
        Map<String, String> sources = new LinkedHashMap<>();
        boolean writtenByJTests = true;
        for (SavedTest test : tests) {
            String source = workspace.source(site.id(), test.name());
            sources.put(test.name(), source);
            writtenByJTests &= test.demoable() && source.equals(JUnitTestWriter.write(library.plan(site.id(), test.name())));
        }
        for (TestSuite suite : suites) {
            String source = workspace.source(site.id(), suite.name());
            sources.put(suite.name(), source);
            writtenByJTests &= source.equals(SuiteWriter.write(suite.name(), suite.title(), suite.tests()));
        }
        return new JavaBuildProject.Contents(site, tests, suites, sources, writtenByJTests);
    }

    // in

    /** What importing that JTests file into the site would do, with these choices: nothing is imported. */
    public ImportReport preview(String siteId, String text, Choices choices) {
        synchronized (lock) {
            sites.require(siteId);
            return decide(siteId, TransferFile.read(text), choices);
        }
    }

    /**
     * Imports a JTests file into the site, as {@link #preview} says, with these choices: what was done, test by test
     * and suite by suite. A file JTests cannot read is refused whole, nothing imported. A test whose Java does not
     * compile is left out, saying why, and so is a suite holding a test left out that the site does not have.
     */
    public ImportReport importFile(String siteId, String text, Choices choices) {
        synchronized (lock) {
            sites.require(siteId);
            TransferFile file = TransferFile.read(text);
            ImportReport planned = decide(siteId, file, choices);
            Map<String, TransferredTest> inFile = file.tests().stream().collect(Collectors.toMap(TransferredTest::name, Function.identity()));
            List<TestItem> tests = new ArrayList<>();
            for (TestItem item : planned.tests()) {
                if (item.action() == Action.SKIP) {
                    tests.add(item);
                    continue;
                }
                TransferredTest test = inFile.get(item.name());
                try {
                    if (test.isJava()) library.putJava(siteId, test.name(), test.source());
                    else library.putPlan(siteId, test.plan(), created(test.created()));
                    tests.add(item);
                } catch (JTestsException refused) {
                    tests.add(item.leftOut(refused.getMessage()));
                }
            }
            List<SuiteItem> suites = new ArrayList<>();
            for (SuiteItem item : suites(file, choices, tests, testNames(siteId), Set.copyOf(workspace.suiteNames(siteId)))) {
                if (item.action() == Action.SKIP) {
                    suites.add(item);
                    continue;
                }
                try {
                    library.saveSuite(siteId, item.name(), item.title(), item.tests());
                    suites.add(item);
                } catch (JTestsException refused) {
                    suites.add(item.leftOut(refused.getMessage()));
                }
            }
            LOG.info(() -> "imported into " + siteId + ": " + tests.stream().filter(test -> test.action() != Action.SKIP).map(TestItem::name).toList()
                    + ", suites " + suites.stream().filter(suite -> suite.action() != Action.SKIP).map(SuiteItem::name).toList());
            return new ImportReport(planned.fromSite(), planned.fromUrl(), planned.jtests(), planned.exportedAt(), tests, suites);
        }
    }

    /** What an import of the file into the site does with each test and suite, for these choices. */
    private ImportReport decide(String siteId, TransferFile file, Choices choices) {
        Set<String> siteTests = testNames(siteId);
        Set<String> siteSuites = Set.copyOf(workspace.suiteNames(siteId));
        List<TestItem> tests = new ArrayList<>();
        for (TransferredTest test : file.tests()) {
            String name = test.name();
            boolean exists = siteTests.contains(name);
            TestItem item = new TestItem(name, test.request(), test.isJava(), test.isJava() ? test.note() : "", exists,
                    exists ? Action.REPLACE : Action.ADD, "");
            if (siteSuites.contains(name)) item = item.leftOut("A suite of this site is named " + name + ".");
            else if (test.isJava() && !choices.trustHandWritten()) {
                item = item.leftOut("Java written by hand, which runs on this computer when the test runs: imported only if you trust where the file comes from.");
            } else if (exists && !choices.replace()) item = item.leftOut("This site has a test " + name + ": it is kept as it is.");
            tests.add(item);
        }
        return new ImportReport(file.siteName(), file.siteUrl(), file.jtests(), file.exportedAt(), tests, suites(file, choices, tests, siteTests, siteSuites));
    }

    /**
     * What becomes of the file's suites, once the tests' fate is known: a suite is written once each of its tests is
     * the site's — there already, or imported from the file.
     */
    private static List<SuiteItem> suites(TransferFile file, Choices choices, List<TestItem> tests, Set<String> siteTests, Set<String> siteSuites) {
        Map<String, TestItem> fromFile = tests.stream().collect(Collectors.toMap(TestItem::name, Function.identity()));
        List<SuiteItem> suites = new ArrayList<>();
        for (TestSuite suite : file.suites()) {
            String name = suite.name();
            boolean exists = siteSuites.contains(name);
            SuiteItem item = new SuiteItem(name, suite.title(), suite.tests(), exists, exists ? Action.REPLACE : Action.ADD, "");
            String missing = suite.tests().stream().filter(test -> !siteTests.contains(test)
                    && (!fromFile.containsKey(test) || fromFile.get(test).action() == Action.SKIP)).findFirst().orElse(null);
            if (siteTests.contains(name)) item = item.leftOut("A test of this site is named " + name + ".");
            else if (exists && !choices.replace()) item = item.leftOut("This site has a suite " + name + ": it is kept as it is.");
            else if (missing != null) {
                item = item.leftOut(fromFile.containsKey(missing) ? "It holds " + missing + ", which is left out: " + fromFile.get(missing).reason()
                        : "It holds " + missing + ", which is neither in the file nor on this site.");
            }
            suites.add(item);
        }
        return suites;
    }

    private Set<String> testNames(String siteId) {
        return library.tests(siteId).stream().map(SavedTest::name).collect(Collectors.toSet());
    }

    /** When an imported test was first made, as its file says it; now, when it says nothing JTests can read. */
    private static String created(String given) {
        try {
            return Instant.parse(given).toString();
        } catch (DateTimeParseException | NullPointerException unreadable) {
            return Instant.now().toString();
        }
    }

    /** The name of a project of the site's tests, and of its folder: the site's id, which is a folder name already. */
    static String projectName(Site site) { return site.id() + "-tests"; }
}
