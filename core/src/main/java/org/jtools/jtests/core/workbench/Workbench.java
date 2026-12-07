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

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.logging.Logger;

import org.jtools.framework.support.Json;
import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.port.TestExecutor;
import org.jtools.jtests.core.port.TestExecutor.TestExecutionException;
import org.jtools.jtests.core.script.JavaNames;
import org.jtools.jtests.core.script.PlaywrightTestWriter;
import org.jtools.jtests.core.script.SuiteWriter;
import org.jtools.jtests.core.step.GuideStep;

/**
 * The user's sites and tests: the sites and their logins — in memory only, one per site, gone when the program stops
 * —, the tests the chat saved, the suites made of them, and their runs, one at a time, each in a JVM of its own. What
 * is kept is the {@link Workspace}'s; how tests compile and run is the {@link TestExecutor}'s.
 */
public final class Workbench {

    /** How many past runs of a site are listed, and searched for a test's last result. */
    static final int RUNS_LISTED = 30;
    private static final Logger LOG = Logger.getLogger(Workbench.class.getName());
    private static final DateTimeFormatter RUN_TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final String TESTS = "tests", SUITES = "suites";

    private final Workspace workspace;
    private final TestExecutor executor;
    private final Supplier<Map<String, String>> browserEnvironment;
    private final Map<String, Credentials> logins = new ConcurrentHashMap<>();
    private final Object lock = new Object();
    private volatile TestRun current;

    /** {@code browserEnvironment}: what the tests' JVM needs to run Playwright — its Node.js, its browsers, or the installed browser's channel. */
    public Workbench(Workspace workspace, TestExecutor executor, Supplier<Map<String, String>> browserEnvironment) {
        this.workspace = workspace;
        this.executor = executor;
        this.browserEnvironment = browserEnvironment;
    }

    public Workspace workspace() { return workspace; }

    // the sites, and their logins

    public List<Site> sites() { return workspace.sites(); }

    public Site requireSite(String id) {
        return sites().stream().filter(site -> site.id().equals(id)).findFirst()
                .orElseThrow(() -> new JTestsException("No site \"" + id + "\": choose one, or add it."));
    }

    /** Adds a site, or renames and readdresses one: {@code id} empty for a new one, its id then made of its name. */
    public Site saveSite(String id, String name, String url) {
        synchronized (lock) {
            if (name == null || name.isBlank()) throw new JTestsException("Give the site a name.");
            String address = siteUrl(url);
            List<Site> sites = new ArrayList<>(sites());
            Site saved;
            if (id == null || id.isEmpty()) {
                saved = new Site(newSiteId(name, sites), name.strip(), address);
                sites.add(saved);
            } else {
                requireSite(id);
                saved = new Site(id, name.strip(), address);
                sites.replaceAll(site -> site.id().equals(id) ? saved : site);
            }
            workspace.saveSites(sites);
            return saved;
        }
    }

    /** Removes a site from the list, once it has no tests nor suites left: they are the user's work. */
    public void deleteSite(String id) {
        synchronized (lock) {
            requireSite(id);
            if (!workspace.javaClasses(id).isEmpty()) throw new JTestsException("This site has tests and suites: delete them first.");
            workspace.saveSites(sites().stream().filter(site -> !site.id().equals(id)).toList());
            // its runs go with it: a site added later under the same name must not inherit them
            workspace.deleteSiteFolder(id);
            logins.remove(id);
        }
    }

    /** Sets a site's login for this session: kept in memory, never written. */
    public void setLogin(String siteId, String username, String password) {
        requireSite(siteId);
        logins.put(siteId, new Credentials(username, password));
    }

    public void forgetLogin(String siteId) { logins.remove(siteId); }

    public boolean hasLogin(String siteId) { return !login(siteId).isEmpty(); }

    public Credentials login(String siteId) { return logins.getOrDefault(siteId, Credentials.none()); }

    // the tests

    public List<SavedTest> tests(String siteId) {
        requireSite(siteId);
        List<String> suites = workspace.infoNames(siteId, SUITES);
        List<Map<?, ?>> runs = workspace.runs(siteId, RUNS_LISTED);
        return workspace.javaClasses(siteId).stream().filter(name -> !suites.contains(name)).map(name -> {
            Map<?, ?> info = workspace.info(siteId, TESTS, name);
            Optional<String[]> last = lastResult(runs, name);
            return new SavedTest(name, text(info.get("request")), text(info.get("created")),
                    info.get("checks") instanceof Number n ? n.intValue() : -1, info.isEmpty(),
                    last.map(result -> result[0]).orElse(""), last.map(result -> result[1]).orElse(""));
        }).toList();
    }

    /** A test's or a suite's Java source, as the workspace holds it: what runs. */
    public String source(String siteId, String className) {
        requireSite(siteId);
        return workspace.source(siteId, className);
    }

    /**
     * Saves a test the chat wrote, under its class name: refused when the name is taken or not a Java class name, and
     * when the test does not compile — nothing is kept then.
     */
    public SavedTest saveTest(String siteId, PlaywrightTestWriter.GuidedTest test) {
        synchronized (lock) {
            requireSite(siteId);
            String name = test.className();
            String refusal = JavaNames.refusal(name);
            if (refusal != null) throw new JTestsException(refusal);
            if (workspace.hasClass(siteId, name)) throw new JTestsException("A test or suite of this site is named " + name + ": choose another name.");
            workspace.writeSource(siteId, name, PlaywrightTestWriter.write(test));
            compileOrRestore(siteId, name, null);
            int checks = (int) test.steps().stream().map(GuideStep::action).filter(action -> action.isCheck()).count();
            Map<String, Object> info = Json.obj();
            info.put("request", test.request());
            info.put("created", Instant.now().toString());
            info.put("checks", checks);
            workspace.writeInfo(siteId, TESTS, name, info);
            LOG.info(() -> "test saved: " + siteId + "/" + name);
            return tests(siteId).stream().filter(saved -> saved.name().equals(name)).findFirst().orElseThrow();
        }
    }

    /** Deletes a test, once no suite has it. */
    public void deleteTest(String siteId, String name) {
        synchronized (lock) {
            requireSite(siteId);
            if (tests(siteId).stream().noneMatch(test -> test.name().equals(name))) throw new JTestsException("This site has no test " + name + ".");
            for (TestSuite suite : suites(siteId)) {
                if (suite.tests().contains(name)) throw new JTestsException("The suite " + suite.name() + " has " + name + ": take it out first.");
            }
            workspace.deleteClass(siteId, name);
            workspace.deleteInfo(siteId, TESTS, name);
        }
    }

    // the suites

    public List<TestSuite> suites(String siteId) {
        requireSite(siteId);
        return workspace.infoNames(siteId, SUITES).stream().map(name -> suite(siteId, name)).toList();
    }

    /** Saves a suite of the site's tests, in that order, and writes its Java class; a suite of that name is replaced. */
    public TestSuite saveSuite(String siteId, String name, String title, List<String> tests) {
        synchronized (lock) {
            requireSite(siteId);
            String refusal = JavaNames.refusal(name);
            if (refusal != null) throw new JTestsException(refusal);
            boolean replacing = workspace.infoNames(siteId, SUITES).contains(name);
            if (!replacing && workspace.hasClass(siteId, name)) throw new JTestsException("A test of this site is named " + name + ": choose another name.");
            if (tests == null || tests.isEmpty()) throw new JTestsException("A suite needs at least one test.");
            List<String> known = tests(siteId).stream().map(SavedTest::name).toList();
            for (String test : tests) if (!known.contains(test)) throw new JTestsException("This site has no test " + test + ".");
            String shown = title == null || title.isBlank() ? name : title.strip();
            String previous = replacing ? workspace.source(siteId, name) : null;
            workspace.writeSource(siteId, name, SuiteWriter.write(name, shown, tests));
            compileOrRestore(siteId, name, previous);
            Map<String, Object> info = Json.obj();
            info.put("title", shown);
            info.put("tests", List.copyOf(tests));
            workspace.writeInfo(siteId, SUITES, name, info);
            return suite(siteId, name);
        }
    }

    public void deleteSuite(String siteId, String name) {
        synchronized (lock) {
            requireSite(siteId);
            if (!workspace.infoNames(siteId, SUITES).contains(name)) throw new JTestsException("This site has no suite " + name + ".");
            workspace.deleteClass(siteId, name);
            workspace.deleteInfo(siteId, SUITES, name);
        }
    }

    // the runs

    /**
     * Starts a run of tests, or of a suite — one run at a time —, in the background: the site's login is given to
     * the tests that log in, and refused to start without one. {@code watch}: the browser shown, slowed down.
     */
    public TestRun startRun(String siteId, List<String> tests, String suite, boolean watch) {
        synchronized (lock) {
            requireSite(siteId);
            if (current != null && current.status() == RunStatus.RUNNING) throw new JTestsException("A run is under way: wait for it, or stop it.");
            List<String> classes = suite != null && !suite.isEmpty() ? List.of(suite) : tests == null ? List.of() : List.copyOf(tests);
            if (classes.isEmpty()) throw new JTestsException("Choose the tests to run, or a suite.");
            List<String> testsRun = new ArrayList<>();
            for (String name : classes) {
                if (!workspace.hasClass(siteId, name)) throw new JTestsException("This site has no test or suite " + name + ".");
                testsRun.addAll(workspace.infoNames(siteId, SUITES).contains(name) ? suite(siteId, name).tests() : List.of(name));
            }
            Credentials login = login(siteId);
            boolean logsIn = testsRun.stream().anyMatch(name -> PlaywrightTestWriter.readsLogin(workspace.source(siteId, name)));
            if (logsIn && login.isEmpty()) throw new JTestsException("These tests log in: give the login of " + requireSite(siteId).name() + " for this session first.");
            Map<String, String> environment = new HashMap<>(browserEnvironment.get());
            if (logsIn) {
                environment.put(PlaywrightTestWriter.USERNAME_VARIABLE, login.username());
                environment.put(PlaywrightTestWriter.PASSWORD_VARIABLE, login.password());
            }
            environment.put(PlaywrightTestWriter.HEADLESS_VARIABLE, watch ? "false" : "true");
            if (watch) environment.put(PlaywrightTestWriter.SLOW_MO_VARIABLE, "500");
            String id = LocalDateTime.now().format(RUN_TIME) + "-" + UUID.randomUUID().toString().substring(0, 4);
            String title = suite != null && !suite.isEmpty() ? suite(siteId, suite).title() : String.join(", ", classes);
            TestRun run = new TestRun(id, siteId, title, classes, login);
            current = run;
            Thread.ofPlatform().name("jtests-run").daemon().start(() -> execute(run, classes, environment));
            return run;
        }
    }

    /** A run: the one under way, or one the workspace kept. */
    public Map<String, Object> findRun(String siteId, String id) {
        TestRun live = current;
        if (live != null && live.id().equals(id) && live.siteId().equals(siteId)) return live.toJson();
        if (!Workspace.isRunId(id)) throw new JTestsException("\"" + id + "\" is not a run.");
        return workspace.runs(requireSite(siteId).id(), RUNS_LISTED * 10).stream().filter(run -> id.equals(run.get("id")))
                .<Map<String, Object>>map(run -> { Map<String, Object> copy = Json.obj(); run.forEach((k, v) -> copy.put(String.valueOf(k), v)); return copy; })
                .findFirst().orElseThrow(() -> new JTestsException("No run " + id + " for this site."));
    }

    /** The site's runs, the newest first: the one under way, then the kept ones, without their results nor output. */
    public List<Map<String, Object>> runs(String siteId) {
        requireSite(siteId);
        List<Map<String, Object>> runs = new ArrayList<>();
        TestRun live = current;
        if (live != null && live.siteId().equals(siteId) && live.status() == RunStatus.RUNNING) runs.add(summary(live.toJson()));
        for (Map<?, ?> kept : workspace.runs(siteId, RUNS_LISTED)) {
            Map<String, Object> copy = Json.obj();
            kept.forEach((key, value) -> copy.put(String.valueOf(key), value));
            if (runs.stream().noneMatch(run -> run.get("id").equals(copy.get("id")))) runs.add(summary(copy));
        }
        return runs;
    }

    /** Stops the run under way, its browser with it. */
    public void cancelRun(String id) {
        TestRun live = current;
        if (live == null || !live.id().equals(id) || !live.cancel("Stopped by the user.")) throw new JTestsException("This run is not under way.");
    }

    /** The program's end: a run under way is stopped. */
    public void close() {
        TestRun live = current;
        if (live != null) live.cancel("JTests stopped.");
    }

    private void execute(TestRun run, List<String> classes, Map<String, String> environment) {
        java.nio.file.Path build = workspace.buildFolder(run.siteId(), run.id());
        try {
            executor.compile(workspace.javaFolder(run.siteId()), classes, build);
            if (run.status() != RunStatus.RUNNING) return;
            TestExecutor.Execution started = executor.start(build, classes, environment, run);
            run.attach(started);
            boolean passed = started.await();
            // each end below is kept only if the run is still under way: a stop, told first, stays
            if (!passed || run.failedCount() > 0) run.end(RunStatus.FAILED, null);
            else if (run.resultCount() == 0) run.end(RunStatus.ERROR, "No test ran: is it a JUnit test class, with a @Test method?");
            else if (run.passedCount() == 0) run.end(RunStatus.SKIPPED, "Every test was skipped.");
            else run.end(RunStatus.PASSED, null);
        } catch (TestExecutionException | RuntimeException failed) {
            run.end(RunStatus.ERROR, failed.getMessage());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            run.end(RunStatus.CANCELLED, "Interrupted.");
        } finally {
            // the record first: a build folder that will not go must not cost the run its record
            try {
                workspace.writeRun(run.siteId(), run.id(), run.toJson());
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

    private TestSuite suite(String siteId, String name) {
        Map<?, ?> info = workspace.info(siteId, SUITES, name);
        List<String> tests = info.get("tests") instanceof List<?> list ? list.stream().map(String::valueOf).toList() : List.of();
        return new TestSuite(name, text(info.get("title")), tests);
    }

    /**
     * Compiles a class just written; when it does not compile, javac's words refuse it and the class is as it was —
     * its previous source back, or none.
     */
    private void compileOrRestore(String siteId, String name, String previous) {
        java.nio.file.Path check = workspace.buildFolder(siteId, LocalDateTime.now().format(RUN_TIME) + "-chck");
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

    /** A test's last result in these runs, newest first: its status and when. */
    private static Optional<String[]> lastResult(List<Map<?, ?>> runs, String test) {
        for (Map<?, ?> run : runs) {
            if (run.get("results") instanceof List<?> results) {
                for (Object result : results) {
                    if (result instanceof Map<?, ?> one && test.equals(one.get("testClass"))) {
                        return Optional.of(new String[] {text(one.get("status")), text(run.get("startedAt"))});
                    }
                }
            }
        }
        return Optional.empty();
    }

    private static Map<String, Object> summary(Map<String, Object> run) {
        Map<String, Object> summary = Json.obj();
        summary.putAll(run);
        summary.remove("output");
        summary.remove("results");
        return summary;
    }

    private static String newSiteId(String name, List<Site> sites) {
        String base = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        if (base.isEmpty()) base = "site";
        if (base.length() > 32) base = base.substring(0, 32);
        String id = base;
        for (int i = 2; idTaken(sites, id); i++) id = base + "-" + i;
        return id;
    }

    private static boolean idTaken(List<Site> sites, String id) {
        return sites.stream().anyMatch(site -> site.id().equals(id));
    }

    private static String siteUrl(String url) {
        try {
            URI uri = new URI(url == null ? "" : url.strip());
            if (!"http".equals(uri.getScheme()) && !"https".equals(uri.getScheme()) || uri.getHost() == null) {
                throw new JTestsException("\"" + url + "\" is not the address of a web site (http:// or https://).");
            }
            return uri.toString();
        } catch (URISyntaxException malformed) {
            throw new JTestsException("\"" + url + "\" is not an address: " + malformed.getReason() + ".");
        }
    }

    private static String text(Object value) { return value == null ? "" : String.valueOf(value); }
}
