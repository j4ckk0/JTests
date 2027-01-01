package org.jtools.jtests.runner;

/*-
 * #%L
 * JTests runner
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

import org.jtools.jtests.core.script.TestEnvironment;
import org.jtools.jtests.core.step.BrowserStep;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The ready-to-run suite's main class, run as its launcher runs it — a JVM of its own, the compiled tests on its
 * classpath, the environment set —, on a suite of two classes that stand for tests JTests writes: one whose steps
 * pass, one whose step 2 fails and leaves a screenshot, its step 3 then not run. No browser: the steps are plain
 * JUnit methods.
 */
class ConsoleRunnerTest {

    private static final String PASSWORD = "pw-secret-41";

    /** A test written as JTests writes them: ordered steps, each named after its number; a failed step stops the rest. */
    private static String test(String className, String request, boolean fails) {
        return """
                import java.nio.file.Files;
                import java.nio.file.Path;
                import org.junit.jupiter.api.*;

                @DisplayName("%2$s")
                @TestInstance(TestInstance.Lifecycle.PER_CLASS)
                @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
                class %1$s {
                    int stoppedAt;

                    @Test @Order(1) @DisplayName("1. Open the shop")
                    void step01() {}

                    @Test @Order(2) @DisplayName("2. Save the order")
                    void step02() throws Exception {
                        if (%3$s) {
                            stoppedAt = 2;
                            Files.writeString(Path.of(System.getenv("JTESTS_REPORT_DIR"), "%1$s-step-2.png"), "a picture");
                            throw new AssertionError("Locator expected to have text: Order saved for " + System.getenv("JTESTS_PASSWORD") + "\\nCall log: ...");
                        }
                    }

                    @Test @Order(3) @DisplayName("3. See it in the list")
                    void step03() {
                        Assumptions.assumeTrue(stoppedAt == 0, "Not run: step " + stoppedAt + " did not pass.");
                    }
                }
                """.formatted(className, request, fails);
    }

    private static Path compile(Path folder, Map<String, String> sources) throws Exception {
        Path src = Files.createDirectories(folder.resolve("java")), classes = Files.createDirectories(folder.resolve("classes"));
        List<String> arguments = new ArrayList<>(List.of("-d", classes.toString(), "-classpath", System.getProperty("java.class.path"),
                "-encoding", "UTF-8", "-proc:none"));
        for (Map.Entry<String, String> source : sources.entrySet()) {
            Path file = src.resolve(source.getKey() + ".java");
            Files.writeString(file, source.getValue());
            arguments.add(file.toString());
        }
        JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
        ByteArrayOutputStream errors = new ByteArrayOutputStream();
        assertEquals(0, javac.run(null, errors, errors, arguments.toArray(String[]::new)), errors.toString(StandardCharsets.UTF_8));
        return classes;
    }

    /** What the launcher does: the main class on the runtime, the tests first on the classpath; its output and exit code. */
    private static Run run(Path classes, Path properties, Map<String, String> environment) throws Exception {
        ProcessBuilder builder = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-cp",
                classes + File.pathSeparator + System.getProperty("java.class.path"), ConsoleRunner.class.getName(), properties.toString())
                .redirectErrorStream(true);
        builder.environment().keySet().removeIf(name -> name.startsWith("JTESTS_"));
        builder.environment().putAll(environment);
        Process process = builder.start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertTrue(process.waitFor(2, TimeUnit.MINUTES), output);
        return new Run(process.exitValue(), output);
    }

    private record Run(int status, String output) {}

    @Test
    void exitsOneWhenATestDidNotRunThoughNoneFailed(@TempDir Path folder) throws Exception {
        Path classes = compile(folder, Map.of("OrderTea", test("OrderTea", "Order tea", false), "ByHand", """
                import org.junit.jupiter.api.*;

                @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
                class ByHand {
                    @Test @Order(1) @DisplayName("1. Open the shop")
                    void step01() {}

                    @Test @Order(2) @DisplayName("2. Log in by hand")
                    void step02() {
                        Assumptions.assumeTrue(false, "This test logs in by hand: run it with a window.");
                    }
                }
                """));
        Path properties = folder.resolve("run.properties"), reports = folder.resolve("reports");
        Files.writeString(properties, "title=Tea and a login\nsite.name=The Shop\nsite.url=https://shop.example/\nclasses=OrderTea,ByHand\ntests=OrderTea,ByHand\n");

        Run run = run(classes, properties, Map.of(TestEnvironment.REPORT_DIR, reports.toString()));
        String out = run.output();
        assertEquals(1, run.status(), "a run passes only when each of its tests did:\n" + out);
        assertTrue(out.contains("2 tests: 1 passed, 0 failed, 1 not run"), out);
        assertTrue(out.strip().endsWith("NOT PASSED"), out);
        assertTrue(Files.readString(reports.resolve("report.md")).contains("**Result: NOT PASSED (a test did not run)**"));
    }

    @Test
    void tellsEachStepAndExitsOneWhenATestFailed(@TempDir Path folder) throws Exception {
        Path classes = compile(folder, Map.of("OrderTea", test("OrderTea", "Order tea", false), "OrderCoffee", test("OrderCoffee", "Order coffee", true),
                "Smoke", """
                        import org.junit.platform.suite.api.*;

                        @Suite
                        @SuiteDisplayName("The smoke tests")
                        @SelectClasses({OrderTea.class, OrderCoffee.class})
                        class Smoke {}
                        """));
        Path properties = folder.resolve("run.properties"), reports = folder.resolve("reports");
        Files.writeString(properties, "title=The smoke tests\nsite.name=The Shop\nsite.url=https://shop.example/\nclasses=Smoke\ntests=OrderTea,OrderCoffee\n");
        Files.createDirectories(reports);
        Files.writeString(reports.resolve("OrderTea-step-4.png"), "the last run's");
        Files.writeString(reports.resolve("Other-step-1.png"), "another suite's");

        Run run = run(classes, properties, Map.of(TestEnvironment.REPORT_DIR, reports.toString(), TestEnvironment.PASSWORD, PASSWORD,
                TestEnvironment.SITE_URL, "https://test.shop.example/", TestEnvironment.CHANNEL, "chrome"));
        String out = run.output();
        assertEquals(1, run.status(), out);
        assertTrue(out.startsWith("The smoke tests — The Shop, https://test.shop.example/ — chrome\n"), "the site where it runs, the browser:\n" + out);
        assertTrue(out.contains("\nOrderTea — Order tea\n  ✓ 1. Open the shop\n  ✓ 2. Save the order\n  ✓ 3. See it in the list\n"), out);
        assertTrue(out.contains("\nOrderCoffee — Order coffee\n  ✓ 1. Open the shop\n  ✗ 2. Save the order — Locator expected to have text: Order saved for "
                + BrowserStep.PASSWORD + "\n  – 3. See it in the list — Not run: step 2 did not pass.\n"), "each step in order, the first line of why:\n" + out);
        assertTrue(out.contains("2 tests: 1 passed, 1 failed, 0 not run — 6 steps in "), out);
        assertTrue(out.contains("Report: " + reports.resolve("report.md")), out);
        assertTrue(out.strip().endsWith("NOT PASSED"), out);
        assertFalse(out.contains(PASSWORD), "the password scrubbed from what it prints");

        String report = Files.readString(reports.resolve("report.md"));
        assertTrue(report.contains("**Result: NOT PASSED**"), report);
        assertTrue(report.contains("| Site | The Shop (https://test.shop.example/) |"), report);
        assertTrue(report.contains("## OrderCoffee: failed at step 2: Save the order"), report);
        assertTrue(report.contains("![The page when step 2 failed](OrderCoffee-step-2.png)"), "beside its screenshot:\n" + report);
        assertTrue(report.contains("## OrderTea: passed"), report);
        assertFalse(report.contains(PASSWORD), "nor from the report");
        assertFalse(Files.exists(reports.resolve("OrderTea-step-4.png")), "the last run's screenshots of these tests are gone");
        assertTrue(Files.exists(reports.resolve("Other-step-1.png")), "another suite's stay");
    }

    @Test
    void exitsZeroWhenEveryTestPassedAndOneWhenNoneRan(@TempDir Path folder) throws Exception {
        Path classes = compile(folder, Map.of("OrderTea", test("OrderTea", "Order tea", false)));
        Path properties = folder.resolve("run.properties");
        Files.writeString(properties, "title=OrderTea\nsite.name=The Shop\nsite.url=https://shop.example/\nclasses=OrderTea\ntests=OrderTea\n");
        Run passed = run(classes, properties, Map.of(TestEnvironment.REPORT_DIR, folder.resolve("reports").toString()));
        assertEquals(0, passed.status(), passed.output());
        assertTrue(passed.output().contains("1 test: 1 passed, 0 failed, 0 not run — 3 steps in "), passed.output());
        assertTrue(passed.output().startsWith("OrderTea — The Shop, https://shop.example/ — chromium\n"), "the address it was made with: " + passed.output());
        assertTrue(passed.output().strip().endsWith("PASSED"), passed.output());
        assertTrue(Files.readString(folder.resolve("reports/report.md")).contains("**Result: PASSED**"));

        Files.writeString(properties, "title=Gone\nsite.name=The Shop\nsite.url=https://shop.example/\nclasses=NoSuchTest\ntests=NoSuchTest\n");
        Run none = run(classes, properties, Map.of(TestEnvironment.REPORT_DIR, folder.resolve("reports").toString()));
        assertEquals(1, none.status(), none.output());
        assertTrue(none.output().contains("The tests could not run"), none.output());
        assertTrue(Files.readString(folder.resolve("reports/report.md")).contains("NOT PASSED (it could not run)"));
    }

    @Test
    void saysWhyAStepFailedOnOneLine() {
        assertEquals("net::ERR_CONNECTION_REFUSED at http://127.0.0.1:18099/home", ConsoleRunner.why("""
                Error {
                  message='net::ERR_CONNECTION_REFUSED at http://127.0.0.1:18099/home
                  name='Error
                }
                Call log:"""), "Playwright's message, not its \"Error {\"");
        assertEquals("Locator expected to have text: Order saved", ConsoleRunner.why("Locator expected to have text: Order saved\nReceived: …"));
        assertEquals("Not run: step 5 did not pass.", ConsoleRunner.why("Assumption failed: Not run: step 5 did not pass."));
        assertEquals("x".repeat(200) + "…", ConsoleRunner.why("x".repeat(300)));
    }
}
