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
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.jtools.framework.support.Json;
import org.jtools.jtests.core.FileTrees;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.script.JavaNames;
import org.jtools.jtests.core.script.TestEnvironment;
import org.jtools.jtests.core.step.InvalidStepException;

/**
 * The user's tests on disk, one folder: the sites ({@code sites.json}), and for each site its Java classes — tests and
 * suites, what is compiled and run — ({@code sites/<id>/java/}), what JTests knows of each test and suite
 * ({@code tests/}, {@code suites/}), its runs ({@code runs/}) and its map ({@code site.md}). A test's {@code .java} is
 * the test: what is shown and what runs, edited by hand if the user wishes. No credential is ever written here. Every
 * name that becomes a path is checked first: a site's id, a class name, a run's id.
 */
public final class Workspace {

    private static final Logger LOG = Logger.getLogger(Workspace.class.getName());
    private static final Pattern SITE_ID = Pattern.compile("[a-z0-9][a-z0-9-]{0,39}");
    private static final Pattern CLASS_NAME = JavaNames.CLASS_NAME;
    private static final Pattern RUN_ID = Pattern.compile("[0-9]{8}-[0-9]{6}-[a-z0-9]{4}");
    /** How many past runs of a site are listed, and searched for a test's last result. */
    static final int RUNS_LISTED = 30;
    /** A failed step's screenshot, as the test class names it: {@code <class>-step-<n>.png}. */
    private static final Pattern SCREENSHOT = Pattern.compile("[A-Za-z_$][A-Za-z0-9_$]{0,99}" + Pattern.quote(TestEnvironment.SCREENSHOT_OF_STEP)
            + "[0-9]{1,3}" + Pattern.quote(TestEnvironment.SCREENSHOT));
    private static final DateTimeFormatter RUN_TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final String JAVA = ".java", JSON = ".json";
    /** What a name checked is the name of, said in a refusal. */
    private static final Said A_CLASS = Said.of("workspace.a.class"), A_RUN = Said.of("workspace.a.run"),
            A_SCREENSHOT = Said.of("workspace.a.screenshot"), A_SITE = Said.of("workspace.a.site"), A_TEST = Said.of("workspace.a.test");
    private static final String TESTS = "tests", SUITES = "suites", RUNS = "runs", DOCUMENTS = "documents";
    private static final String PROPOSED = "proposed" + JSON;

    private final Path root;

    public Workspace(Path root) {
        this.root = root.toAbsolutePath();
    }

    public Path root() { return root; }

    /**
     * The folder ready-to-run suites and the demos' movies are written to: beside the workspace, not in it —
     * {@code ~/.jtests/exports} beside {@code ~/.jtests/workspace} —, so that a workspace holds the user's tests only,
     * and a trial's {@code --workspace} keeps its exports beside it.
     */
    public Path exportsFolder() {
        Path parent = root.getParent();
        return parent == null ? root.resolve("exports") : parent.resolve("exports");
    }

    /**
     * The folder of the integrated models imported, with the llama.cpp that runs them: beside the workspace too —
     * {@code ~/.jtests/llm} —, so that a trial's {@code --workspace} imports its models beside it, not into the user's.
     */
    public Path llmFolder() {
        Path parent = root.getParent();
        return parent == null ? root.resolve("llm") : parent.resolve("llm");
    }

    /** The certificates trusted beyond the Java runtime's, beside the workspace too: {@code ~/.jtests/certificates}. */
    public Path certificatesFolder() {
        Path parent = root.getParent();
        return parent == null ? root.resolve("certificates") : parent.resolve("certificates");
    }

    /** The folder of the FFmpeg chosen or downloaded for the demos' movies, beside the workspace too: {@code ~/.jtests/ffmpeg}. */
    public Path ffmpegFolder() {
        Path parent = root.getParent();
        return parent == null ? root.resolve("ffmpeg") : parent.resolve("ffmpeg");
    }

    // the sites

    public List<Site> sites() {
        Path file = root.resolve("sites.json");
        if (!Files.exists(file)) return List.of();
        List<Site> sites = new ArrayList<>();
        if (Json.parse(read(file)) instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> site && site.get("id") instanceof String id && SITE_ID.matcher(id).matches()) {
                    sites.add(new Site(id, String.valueOf(site.get("name")), String.valueOf(site.get("url")),
                            Boolean.TRUE.equals(site.get("variantsMaySend"))));
                }
            }
        }
        return sites;
    }

    public void saveSites(List<Site> sites) {
        write(root.resolve("sites.json"), Json.write(sites.stream().map(site -> {
            Map<String, Object> json = Json.obj();
            json.put("id", site.id());
            json.put("name", site.name());
            json.put("url", site.url());
            if (site.variantsMaySend()) json.put("variantsMaySend", true);
            return json;
        }).toList()));
    }

    /** A site's map, as its {@code site.md} holds it: what its analysis found, and the user's notes; empty when it has none. */
    public String siteMap(String siteId) {
        Path file = siteMapFile(siteId);
        return Files.exists(file) ? read(file) : "";
    }

    public void writeSiteMap(String siteId, String markdown) { write(siteMapFile(siteId), markdown); }

    public Path siteMapFile(String siteId) { return site(siteId).resolve("site.md"); }

    /** The folder of a site's Java classes, its tests' and suites'. */
    public Path javaFolder(String siteId) { return site(siteId).resolve("java"); }

    /** The folder a run, or a save's compile check, compiles into; removed once it is done. */
    public Path compileFolder(String siteId, String runId) { return site(siteId).resolve("build").resolve(checked(RUN_ID, runId, A_RUN)); }

    /** Every class of the site's Java folder, by name. */
    public List<String> javaClasses(String siteId) {
        Path folder = javaFolder(siteId);
        if (!Files.isDirectory(folder)) return List.of();
        try (Stream<Path> files = Files.list(folder)) {
            return files.map(file -> file.getFileName().toString()).filter(name -> name.endsWith(JAVA))
                    .map(name -> name.substring(0, name.length() - JAVA.length()))
                    .filter(name -> CLASS_NAME.matcher(name).matches()).sorted().toList();
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        }
    }

    public boolean hasClass(String siteId, String className) {
        return Files.exists(javaFile(siteId, className));
    }

    /** When the class's file was last written. */
    public Instant lastWritten(String siteId, String className) {
        try {
            return Files.getLastModifiedTime(javaFile(siteId, className)).toInstant();
        } catch (IOException failed) {
            throw new JTestsException(Said.of("workspace.unreadable", className, failed.getMessage()));
        }
    }

    public String source(String siteId, String className) {
        Path file = javaFile(siteId, className);
        if (!Files.exists(file)) throw new JTestsException(Said.of("workspace.noClass", className));
        return read(file);
    }

    public void writeSource(String siteId, String className, String source) { write(javaFile(siteId, className), source); }

    public void deleteClass(String siteId, String className) { delete(javaFile(siteId, className)); }

    // what JTests knows of the tests and suites

    /**
     * A test's record; none for a test written by hand. Its plan is read with the checks of a model's answer: a plan
     * that does not pass them is left out, the test then has none (as a test saved by JTests 1.0.0).
     */
    public Optional<TestRecord> testRecord(String siteId, String name) {
        return object(recordFile(siteId, TESTS, name)).map(json -> {
            String request = text(json.get("request"));
            TestPlan plan = null;
            if (json.get("plan") instanceof Map<?, ?> stored) {
                try {
                    plan = PlanJson.read(name, request, stored);
                } catch (InvalidStepException | RuntimeException refused) {
                    LOG.warning(() -> "the plan of " + siteId + "/" + name + " is left out: " + refused.getMessage());
                }
            }
            return new TestRecord(request, text(json.get("created")), json.get("checks") instanceof Number checks ? checks.intValue() : -1,
                    plan, json.get("sourceHash") instanceof String hash ? hash : null);
        });
    }

    public void writeTestRecord(String siteId, String name, TestRecord test) {
        Map<String, Object> json = Json.obj();
        json.put("request", test.request());
        json.put("created", test.created());
        json.put("checks", test.checks());
        if (test.plan() != null) json.put("plan", PlanJson.of(test.plan()));
        if (test.sourceHash() != null) json.put("sourceHash", test.sourceHash());
        write(recordFile(siteId, TESTS, name), Json.write(json));
    }

    public void deleteTestRecord(String siteId, String name) { delete(recordFile(siteId, TESTS, name)); }

    /** The names of the site's suites, sorted. */
    public List<String> suiteNames(String siteId) { return recordNames(siteId, SUITES); }

    // the documents suites were proposed from: what the model proposed of each, never the document

    /** The names of the documents the site's suites were proposed from, sorted. */
    public List<String> documentNames(String siteId) { return recordNames(siteId, DOCUMENTS); }

    /** What was proposed from a document, as it was written; empty when it is not there. */
    public Optional<Map<?, ?>> documentRecord(String siteId, String name) { return object(recordFile(siteId, DOCUMENTS, name)); }

    public void writeDocumentRecord(String siteId, String name, Map<String, Object> json) {
        write(recordFile(siteId, DOCUMENTS, name), Json.write(json));
    }

    public void deleteDocumentRecord(String siteId, String name) { delete(recordFile(siteId, DOCUMENTS, name)); }

    /** Which of the tests proposed from the site's map were built, and what the site is for; empty when nothing was kept. */
    public Optional<Map<?, ?>> proposedTests(String siteId) { return object(site(siteId).resolve(PROPOSED)); }

    public void writeProposedTests(String siteId, Map<String, Object> json) { write(site(siteId).resolve(PROPOSED), Json.write(json)); }

    /** The names of a site's records in that folder, sorted. */
    private List<String> recordNames(String siteId, String kind) {
        Path folder = site(siteId).resolve(kind);
        if (!Files.isDirectory(folder)) return List.of();
        try (Stream<Path> files = Files.list(folder)) {
            return files.map(file -> file.getFileName().toString()).filter(name -> name.endsWith(JSON))
                    .map(name -> name.substring(0, name.length() - JSON.length()))
                    .filter(name -> CLASS_NAME.matcher(name).matches()).sorted().toList();
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        }
    }

    /** A suite as it was saved: its title and its tests, in their order; empty ones if its record is gone. */
    public TestSuite suite(String siteId, String name) {
        Map<?, ?> json = object(recordFile(siteId, SUITES, name)).orElse(Map.of());
        List<String> tests = json.get("tests") instanceof List<?> list ? list.stream().map(String::valueOf).toList() : List.of();
        return new TestSuite(name, text(json.get("title")), tests);
    }

    public void writeSuite(String siteId, TestSuite suite) {
        Map<String, Object> json = Json.obj();
        json.put("title", suite.title());
        json.put("tests", suite.tests());
        write(recordFile(siteId, SUITES, suite.name()), Json.write(json));
    }

    public void deleteSuiteRecord(String siteId, String name) { delete(recordFile(siteId, SUITES, name)); }

    // the runs

    public void writeRun(RunRecord run) {
        Map<String, Object> json = RunJson.of(run);
        write(site(run.siteId()).resolve(RUNS).resolve(checked(RUN_ID, run.id(), A_RUN) + JSON), Json.write(json));
    }

    /**
     * A run's folder: what its tests leave there — a failed step's screenshot, and once scrubbed its trace and browser
     * log. Made when asked for.
     */
    public Path runFolder(String siteId, String runId) {
        Path folder = site(siteId).resolve(RUNS).resolve(checked(RUN_ID, runId, A_RUN));
        try {
            Files.createDirectories(folder);
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        }
        return folder;
    }

    /** The screenshots a run's failed steps left, by name: {@code OrderTea-step-3.png}. */
    public List<String> runScreenshots(String siteId, String runId) {
        Path folder = site(siteId).resolve(RUNS).resolve(checked(RUN_ID, runId, A_RUN));
        if (!Files.isDirectory(folder)) return List.of();
        try (Stream<Path> files = Files.list(folder)) {
            return files.map(file -> file.getFileName().toString()).filter(name -> SCREENSHOT.matcher(name).matches()).sorted().toList();
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        }
    }

    /** A screenshot of a run, by its name: refused for a name that is not one. */
    public byte[] runScreenshot(String siteId, String runId, String name) {
        Path file = site(siteId).resolve(RUNS).resolve(checked(RUN_ID, runId, A_RUN)).resolve(checked(SCREENSHOT, name, A_SCREENSHOT));
        if (!Files.exists(file)) throw new JTestsException(Said.of("workspace.noScreenshot", name));
        try {
            return Files.readAllBytes(file);
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        }
    }

    /** What a run's failed tests left where they failed: their screenshots, traces, what the browser told (RunEvidence). */
    public Map<String, RunEvidence.Failure> runFailures(String siteId, RunRecord run) {
        return RunEvidence.failures(site(siteId).resolve(RUNS).resolve(checked(RUN_ID, run.id(), A_RUN)), run);
    }

    /** What runs that never ended left unscrubbed — the program quit during them —, deleted: at the program's start. */
    public void deleteUnendedRunFiles() {
        Path sites = root.resolve("sites");
        if (!Files.isDirectory(sites)) return;
        try (Stream<Path> folders = Files.list(sites)) {
            for (Path site : folders.toList()) RunEvidence.deleteUnended(site.resolve(RUNS));
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        }
    }

    /** The trace a run's failed test left, scrubbed: refused when it left none. */
    public Path runTrace(String siteId, String runId, String testClass) {
        Path file = site(siteId).resolve(RUNS).resolve(checked(RUN_ID, runId, A_RUN)).resolve(checked(CLASS_NAME, testClass, A_TEST) + RunEvidence.TRACE);
        if (!Files.isRegularFile(file)) throw new JTestsException(Said.of("workspace.noTrace", testClass));
        return file;
    }

    /**
     * Removes a run: its record and what its tests left, its screenshots, traces and browser logs. A run the workspace
     * never kept is refused.
     */
    public void deleteRun(String siteId, String runId) {
        Path record = site(siteId).resolve(RUNS).resolve(checked(RUN_ID, runId, A_RUN) + JSON);
        if (!Files.exists(record)) throw new JTestsException(Said.of("runs.noRun", runId));
        deleteTree(site(siteId).resolve(RUNS).resolve(runId));
        delete(record);
    }

    /** The site's last runs, the newest first. */
    public List<RunRecord> runs(String siteId, int limit) {
        Path folder = site(siteId).resolve(RUNS);
        if (!Files.isDirectory(folder)) return List.of();
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(file -> file.getFileName().toString().endsWith(JSON))
                    .sorted(Comparator.comparing((Path file) -> file.getFileName().toString()).reversed()).limit(limit)
                    .map(Workspace::object).flatMap(Optional::stream).map(json -> RunJson.read(siteId, json)).toList();
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        }
    }

    /** A run the workspace kept, by its id: its file read alone, however many runs came after it. */
    public Optional<RunRecord> run(String siteId, String runId) {
        return object(site(siteId).resolve(RUNS).resolve(checked(RUN_ID, runId, A_RUN) + JSON)).map(json -> RunJson.read(siteId, json));
    }

    public static boolean isRunId(String id) { return id != null && RUN_ID.matcher(id).matches(); }

    /** A new run's id: when it started, to the second, and four random characters. */
    public static String newRunId() {
        return LocalDateTime.now().format(RUN_TIME) + "-" + UUID.randomUUID().toString().substring(0, 4);
    }

    /** Removes a site's folder — its classes and their records, runs, builds and map — once it is out of the list. */
    public void deleteSiteFolder(String siteId) { deleteTree(site(siteId)); }

    /** Removes a folder and what it holds: a build, a site's folder. */
    public static void deleteTree(Path folder) {
        try {
            FileTrees.delete(folder);
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        }
    }

    private Path site(String siteId) { return root.resolve("sites").resolve(checked(SITE_ID, siteId, A_SITE)); }

    private Path javaFile(String siteId, String className) {
        return javaFolder(siteId).resolve(checked(CLASS_NAME, className, A_CLASS) + JAVA);
    }

    private Path recordFile(String siteId, String folder, String name) {
        return site(siteId).resolve(folder).resolve(checked(CLASS_NAME, name, A_CLASS) + JSON);
    }

    /** A file's JSON object, if the file is there and holds one. */
    private static Optional<Map<?, ?>> object(Path file) {
        return Files.exists(file) && Json.parse(read(file)) instanceof Map<?, ?> map ? Optional.of(map) : Optional.empty();
    }

    private static String text(Object value) { return value == null ? "" : String.valueOf(value); }

    private static String checked(Pattern pattern, String name, Said what) {
        if (name == null || !pattern.matcher(name).matches()) throw new JTestsException(Said.of("workspace.badName", name, what));
        return name;
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        }
    }

    private static void write(Path file, String text) {
        try {
            Files.createDirectories(file.getParent());
            Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(temporary, text);
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        }
    }

    private static void delete(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        }
    }
}
