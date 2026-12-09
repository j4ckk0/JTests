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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import org.jtools.jtests.browser.FixtureApplication;
import org.jtools.jtests.browser.PlaywrightInstallation;
import org.jtools.jtests.core.port.TestExecutor;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.script.PlaywrightTestWriter;
import org.jtools.jtests.core.script.TestEnvironment;
import org.jtools.jtests.core.script.SuiteWriter;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests as JTests writes them, compiled and run as JTests runs them — in a JVM of their own, headless — against the
 * fixture application: one that passes, one whose check fails, the two as a suite.
 */
class JUnitTestExecutorTest {

    private static final List<BrowserStep> LOGIN = List.of(
            new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#username"), BrowserStep.USERNAME, "Type your username."),
            new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#password"), BrowserStep.PASSWORD, "Type your password."),
            new BrowserStep(StepAction.CLICK, Target.of(Target.Kind.CSS, "form button"), null, "Send the login form."));

    /** What a run told, in order. */
    static final class Told implements TestExecutor.Listener {
        final List<TestExecutor.TestResult> results = new CopyOnWriteArrayList<>();
        final List<String> output = new CopyOnWriteArrayList<>();

        @Override
        public void testStarted(String testClass, String displayName) {}

        @Override
        public void testFinished(TestExecutor.TestResult result) { results.add(result); }

        @Override
        public void output(String line) { output.add(line); }
    }

    /** A test that orders, made with the site at {@code madeAt}: it goes to the orders' page there after the login. */
    private static String orderTest(String className, String expected, URI madeAt) {
        return PlaywrightTestWriter.write(TestPlan.ofActions(className, "Order " + expected, madeAt.resolve("/home"),
                LOGIN, false, new BrowserStep(StepAction.NAVIGATE, null, madeAt.resolve("/orders").toString(), "Go to the orders"), List.of(
                new BrowserStep(StepAction.FILL, Target.of(Target.Kind.LABEL, "Product"), "Tea", "Name the product"),
                new BrowserStep(StepAction.CLICK, Target.role("button", "Save"), null, "Save"),
                new BrowserStep(StepAction.EXPECT_TEXT, Target.of(Target.Kind.CSS, "[role=status]"), "Order saved: " + expected, "Saved"))));
    }

    @Test
    void runsTheTestsAndTheirSuiteInAJvmOfTheirOwn(@TempDir Path folder) throws Exception {
        try (FixtureApplication application = new FixtureApplication()) {
            Path sources = Files.createDirectories(folder.resolve("java"));
            Files.writeString(sources.resolve("OrderTea.java"), orderTest("OrderTea", "Tea", application.url("/")));
            // made where nothing answers now: the environment says where the site is, and the test goes there
            Files.writeString(sources.resolve("OrderCoffee.java"), orderTest("OrderCoffee", "Coffee", URI.create("http://127.0.0.1:9/")));
            Files.writeString(sources.resolve("Orders.java"), SuiteWriter.write("Orders", "The orders", List.of("OrderTea", "OrderCoffee")));

            JUnitTestExecutor executor = new JUnitTestExecutor();
            Path classes = folder.resolve("classes");
            executor.compile(sources, List.of("Orders"), classes);
            assertTrue(Files.exists(classes.resolve("OrderTea.class")), "a suite's tests are compiled with it");

            Map<String, String> environment = new HashMap<>(PlaywrightInstallation.find().environment());
            environment.put(TestEnvironment.USERNAME, FixtureApplication.USERNAME);
            environment.put(TestEnvironment.PASSWORD, FixtureApplication.PASSWORD);
            environment.put(TestEnvironment.SITE_URL, application.url("/home").toString());
            Told told = new Told();
            boolean allPassed = executor.start(classes, List.of("Orders"), environment, told).await();

            assertFalse(allPassed);
            // one result per step: opening the site, the login, then the plan's three, each test in its turn
            assertEquals(10, told.results.size(), told.results + "\n" + String.join("\n", told.output));
            List<TestExecutor.TestResult> tea = told.results.subList(0, 5);
            assertTrue(tea.stream().allMatch(result -> result.testClass().equals("OrderTea") && result.outcome() == TestExecutor.TestOutcome.PASSED), String.valueOf(tea));
            assertEquals("2. Log in", tea.get(1).displayName());
            assertEquals(List.of("3. Name the product", "4. Save", "5. Saved"), tea.subList(2, 5).stream().map(TestExecutor.TestResult::displayName).toList());
            assertTrue(told.results.subList(5, 9).stream().allMatch(result -> result.outcome() == TestExecutor.TestOutcome.PASSED),
                    "the coffee's test went where the environment says the site is: " + told.results.subList(5, 9));
            TestExecutor.TestResult coffee = told.results.get(9);
            assertEquals("step05", coffee.testMethod());
            assertEquals(TestExecutor.TestOutcome.FAILED, coffee.outcome());
            assertTrue(coffee.message().contains("Order saved: Coffee"), coffee.message());
        }
    }

    @Test
    void refusesWhatDoesNotCompileWithJavacsWords(@TempDir Path folder) throws Exception {
        Files.writeString(folder.resolve("Broken.java"), "class Broken { void x() { y(); } }");
        TestExecutor.TestExecutionException refused = assertThrows(TestExecutor.TestExecutionException.class,
                () -> new JUnitTestExecutor().compile(folder, List.of("Broken"), folder.resolve("classes")));
        assertTrue(refused.getMessage().startsWith("Broken.java:1: cannot find symbol"), refused.getMessage());
    }
}
