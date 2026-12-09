package org.jtools.jtests.runner;

/*-
 * #%L
 * JTests runner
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

import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.io.Reader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.port.TestExecutor.TestOutcome;
import org.jtools.jtests.core.port.TestExecutor.TestResult;
import org.jtools.jtests.core.script.TestEnvironment;
import org.jtools.jtests.core.workbench.RunRecord;
import org.jtools.jtests.core.workbench.RunReport;
import org.jtools.jtests.core.workbench.RunStatus;
import org.jtools.jtests.core.workbench.Site;
import org.jtools.jtests.core.workbench.Workspace;
import org.junit.platform.engine.TestExecutionResult;
import org.junit.platform.engine.discovery.DiscoverySelectors;
import org.junit.platform.engine.support.descriptor.ClassSource;
import org.junit.platform.engine.support.descriptor.MethodSource;
import org.junit.platform.launcher.Launcher;
import org.junit.platform.launcher.TestExecutionListener;
import org.junit.platform.launcher.TestIdentifier;
import org.junit.platform.launcher.TestPlan;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;
import org.junit.platform.launcher.core.LauncherFactory;

/**
 * The main class of a ready-to-run suite (its {@code run-tests.sh} or {@code .bat} starts it): the classes its
 * {@code run.properties} names run on the JUnit Platform, in this JVM — a test class by Jupiter, a suite by the
 * suite engine —, each step told on the console as it ends, {@code ✓ 3. Open the orders} or
 * {@code ✗ 5. Save it — why}, then the totals. The run's report, {@link RunReport}'s, goes to
 * {@value TestEnvironment#REPORT_DIR} ({@code reports/report.md}) beside the screenshots of the failed steps, which
 * the tests leave there. Exits 0 when every test passed — each of its steps —, 1 otherwise: a test failed or not
 * run, none found, or the run broken. Every text it prints or writes is scrubbed of the login it is given.
 */
public final class ConsoleRunner {

    /** The report's file, in the reports' folder: its screenshots' links are their names, beside it. */
    static final String REPORT = "report.md";
    private static final int FIRST_LINE = 200;
    /** The line of a Playwright error that says what happened: {@code message='net::ERR_CONNECTION_REFUSED at …}. */
    private static final Pattern PLAYWRIGHT_MESSAGE = Pattern.compile("^Error \\{\\R\\s*message='([^\\r\\n]*)");
    /** As much of a failure's trace as the report keeps, as JTests' own runs keep it. */
    private static final int MAX_TRACE = 6_000;

    private ConsoleRunner() {}

    public static void main(String[] args) {
        PrintStream out = new PrintStream(new FileOutputStream(FileDescriptor.out), true, StandardCharsets.UTF_8);
        int status;
        try {
            if (args.length != 1) throw new IllegalArgumentException("usage: ConsoleRunner <run.properties>");
            status = run(Path.of(args[0]), System.getenv(), out);
        } catch (IOException | RuntimeException broken) {
            out.println("The tests could not run: " + broken.getMessage());
            status = 1;
        }
        out.flush();
        System.exit(status);
    }

    /**
     * Runs what {@code properties} names, in this environment, telling it on {@code out}: the exit status, 0 when every
     * test passed.
     */
    static int run(Path properties, Map<String, String> environment, PrintStream out) throws IOException {
        Properties suite = new Properties();
        try (Reader in = Files.newBufferedReader(properties, StandardCharsets.UTF_8)) {
            suite.load(in);
        }
        Credentials login = new Credentials(environment.get(TestEnvironment.USERNAME), environment.get(TestEnvironment.PASSWORD));
        String given = environment.getOrDefault(TestEnvironment.SITE_URL, "").strip();
        Site site = new Site("", suite.getProperty("site.name", ""), given.isEmpty() ? suite.getProperty("site.url", "") : given);
        List<String> classes = names(suite.getProperty("classes", ""));
        String title = suite.getProperty("title", String.join(", ", classes));
        String channel = environment.getOrDefault(TestEnvironment.CHANNEL, "");
        Path reports = Path.of(environment.getOrDefault(TestEnvironment.REPORT_DIR, "reports")).toAbsolutePath();
        Files.createDirectories(reports);
        clearLastRun(reports, names(suite.getProperty("tests", "")));

        out.println(login.scrub(title + " — " + site.name() + ", " + site.url() + " — " + (channel.isEmpty() ? "chromium" : channel)));
        String startedAt = Instant.now().toString();
        Console console = new Console(out, login);
        String error = "";
        try {
            Launcher launcher = LauncherFactory.create();
            launcher.execute(LauncherDiscoveryRequestBuilder.request()
                    .selectors(classes.stream().map(DiscoverySelectors::selectClass).toList()).build(), console);
        } catch (RuntimeException broken) {
            error = login.scrub(String.valueOf(broken.getMessage()));
            out.println("The tests could not run: " + error);
        }
        List<TestResult> results = console.results();
        RunRecord run = new RunRecord(Workspace.newRunId(), "", title, channel.isEmpty() ? "chromium" : channel, classes,
                RunStatus.PASSED, startedAt, Instant.now().toString(), "", error, results, List.of());
        RunStatus status = status(run);
        if (status == RunStatus.ERROR && error.isEmpty()) error = "No test ran: are the classes in tests/classes?";
        run = new RunRecord(run.id(), "", title, run.browser(), classes, status, startedAt, run.endedAt(), "", error, results, List.of());

        Path report = reports.resolve(REPORT);
        Files.writeString(report, login.scrub(RunReport.markdown(run, site, Map.of(), screenshots(reports))), StandardCharsets.UTF_8);
        long steps = results.size();
        out.println();
        out.println(run.testClasses().size() + (run.testClasses().size() == 1 ? " test: " : " tests: ") + run.passed() + " passed, "
                + run.failed() + " failed, " + run.skipped() + " not run — " + steps + (steps == 1 ? " step" : " steps") + " in "
                + seconds(Duration.between(Instant.parse(startedAt), Instant.parse(run.endedAt()))));
        out.println("Report: " + report);
        boolean passed = status == RunStatus.PASSED && run.skipped() == 0;
        out.println(passed ? "PASSED" : "NOT PASSED");
        return passed ? 0 : 1;
    }

    /** How a run ended, as JTests' own runs say it: a test failed; none ran; none passed; else passed. */
    private static RunStatus status(RunRecord run) {
        if (!run.error().isEmpty() || run.failed() > 0) return run.results().isEmpty() ? RunStatus.ERROR : RunStatus.FAILED;
        if (run.results().isEmpty()) return RunStatus.ERROR;
        if (run.passed() == 0) return RunStatus.SKIPPED;
        return RunStatus.PASSED;
    }

    /** The last run's report and the screenshots its tests left, gone: a run's report speaks of its own. */
    private static void clearLastRun(Path reports, List<String> testClasses) throws IOException {
        Files.deleteIfExists(reports.resolve(REPORT));
        try (Stream<Path> files = Files.list(reports)) {
            for (Path file : files.toList()) {
                String name = file.getFileName().toString();
                if (testClasses.stream().anyMatch(test -> name.matches(Pattern.quote(test) + "-step-[0-9]+\\.png"))) Files.delete(file);
            }
        }
    }

    private static List<String> screenshots(Path reports) throws IOException {
        try (Stream<Path> files = Files.list(reports)) {
            return files.map(file -> file.getFileName().toString()).filter(name -> name.endsWith(".png")).sorted().toList();
        }
    }

    /**
     * Why a step did not pass, on one line: a failure's first line — Playwright's own message when it wraps it in
     * {@code Error { message='…'}, whose first line says nothing —, without the words JUnit puts before an assumption's.
     */
    static String why(String message) {
        Matcher playwright = PLAYWRIGHT_MESSAGE.matcher(message);
        String line = playwright.find() ? playwright.group(1) : message.strip().lines().findFirst().orElse("");
        line = line.strip().replaceFirst("^Assumption failed: ", "");
        return line.length() > FIRST_LINE ? line.substring(0, FIRST_LINE) + "…" : line;
    }

    private static List<String> names(String list) {
        return Arrays.stream(list.split(",")).map(String::strip).filter(name -> !name.isEmpty()).toList();
    }

    private static String seconds(Duration duration) {
        return String.format(Locale.ROOT, "%.1f s", duration.toMillis() / 1000.0);
    }

    /**
     * Tells each step as it ends, under its test's name, and keeps its result for the report; a class whose set-up
     * failed, or was aborted, is told as a result of its own — its browser did not open, say.
     */
    private static final class Console implements TestExecutionListener {
        private final PrintStream out;
        private final Credentials login;
        private final Map<String, Long> startedAt = new ConcurrentHashMap<>();
        private final List<TestResult> results = new ArrayList<>();
        private TestPlan plan;
        private String lastClass = "";

        Console(PrintStream out, Credentials login) {
            this.out = out;
            this.login = login;
        }

        synchronized List<TestResult> results() { return List.copyOf(results); }

        @Override
        public void testPlanExecutionStarted(TestPlan testPlan) { plan = testPlan; }

        @Override
        public void executionStarted(TestIdentifier id) {
            startedAt.put(id.getUniqueId(), System.currentTimeMillis());
        }

        @Override
        public synchronized void executionSkipped(TestIdentifier id, String reason) {
            if (id.isTest()) tell(id, TestOutcome.SKIPPED, 0, reason, null);
        }

        @Override
        public synchronized void executionFinished(TestIdentifier id, TestExecutionResult result) {
            boolean broken = result.getStatus() != TestExecutionResult.Status.SUCCESSFUL;
            if (!id.isTest() && !broken) return;
            long duration = System.currentTimeMillis() - startedAt.getOrDefault(id.getUniqueId(), System.currentTimeMillis());
            TestOutcome outcome = switch (result.getStatus()) {
                case SUCCESSFUL -> TestOutcome.PASSED;
                case FAILED -> TestOutcome.FAILED;
                case ABORTED -> TestOutcome.ABORTED;
            };
            Throwable error = result.getThrowable().orElse(null);
            tell(id, outcome, duration, error == null ? null : String.valueOf(error.getMessage()), error);
        }

        private void tell(TestIdentifier id, TestOutcome outcome, long duration, String message, Throwable error) {
            String testClass = classOf(id);
            if (!testClass.equals(lastClass)) {
                lastClass = testClass;
                out.println();
                out.println(login.scrub(testClass + heading(id)));
            }
            String why = message == null ? "" : why(login.scrub(message));
            String name = login.scrub(id.isTest() ? id.getDisplayName() : "could not start");
            out.println("  " + switch (outcome) {
                case PASSED -> "✓ " + name;
                case FAILED -> "✗ " + name + (why.isEmpty() ? "" : " — " + why);
                // the steps after a failed one say so themselves: "Not run: step 5 did not pass."
                case ABORTED, SKIPPED -> "– " + name + " — " + (why.isEmpty() ? "not run" : why);
            });
            String trace = null;
            if (error != null) {
                StringWriter text = new StringWriter();
                error.printStackTrace(new PrintWriter(text));
                String whole = login.scrub(text.toString());
                trace = whole.length() > MAX_TRACE ? whole.substring(0, MAX_TRACE) + "\n…" : whole;
            }
            String method = id.getSource().orElse(null) instanceof MethodSource source ? source.getMethodName() : "";
            results.add(new TestResult(testClass, method, name, outcome, duration, message == null ? null : login.scrub(message), trace));
        }

        /** What a test is, after its class's name: its display name, the request it was made from, when it has one. */
        private String heading(TestIdentifier id) {
            Optional<TestIdentifier> container = id.isTest() && plan != null ? plan.getParent(id) : Optional.of(id);
            String shown = container.map(TestIdentifier::getDisplayName).orElse("");
            return shown.isEmpty() || shown.equals(classOf(id)) ? "" : " — " + shown;
        }

        private static String classOf(TestIdentifier id) {
            Object source = id.getSource().orElse(null);
            if (source instanceof MethodSource method) return method.getClassName();
            if (source instanceof ClassSource type) return type.getClassName();
            return id.getDisplayName();
        }

    }
}
