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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.stream.Stream;

import org.jtools.jtests.browser.FixtureApplication;
import org.jtools.jtests.browser.PlaywrightInstallation;
import org.jtools.jtests.browser.TraceViewerServer;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.port.TestExecutor.TestOutcome;
import org.jtools.jtests.core.port.TestExecutor.TestResult;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.jtools.jtests.core.workbench.SavedTest;
import org.jtools.jtests.core.workbench.Site;
import org.jtools.jtests.core.workbench.RunEvidence;
import org.jtools.jtests.core.workbench.RunRecord;
import org.jtools.jtests.core.workbench.RunStatus;
import org.jtools.jtests.core.workbench.TestRun;
import org.jtools.jtests.core.workbench.Workbench;
import org.jtools.jtests.core.workbench.Workspace;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The workbench on a workspace of the test's own: a site, its login, a test saved, a suite, their runs. */
class WorkbenchTest {

    private static TestPlan orderTea(String className, FixtureApplication application, String expected) {
        return orderTea(className, application.url("/home"), expected);
    }

    /** A test made with the site at {@code siteUrl}. */
    private static TestPlan orderTea(String className, URI siteUrl, String expected) {
        // step 1 opens the site, 2 is the login, then 3 to 5; the save's expected result is the test's check
        return new TestPlan(className, "Order tea", siteUrl, null, List.of(
                new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#username"), BrowserStep.USERNAME, "Type your username."),
                new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#password"), BrowserStep.PASSWORD, "Type your password."),
                new BrowserStep(StepAction.CLICK, Target.of(Target.Kind.CSS, "form button"), null, "Send the login form.")), false, null, List.of(
                PlanStep.of(new BrowserStep(StepAction.CLICK, Target.of(Target.Kind.TEXT, "Orders"), null, "Open the orders")),
                PlanStep.of(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.LABEL, "Product"), "Tea", "Name the product")),
                new PlanStep(new BrowserStep(StepAction.CLICK, Target.role("button", "Save"), null, "Save it"),
                        new BrowserStep(StepAction.EXPECT_TEXT, Target.of(Target.Kind.CSS, "[role=status]"), expected, "It is saved"))));
    }

    private static RunRecord awaitEnd(Workbench workbench, String siteId, TestRun run) throws InterruptedException {
        for (int i = 0; i < 600 && run.status() == RunStatus.RUNNING; i++) Thread.sleep(100);
        Thread.sleep(300);   // the run's file is written once it has ended
        return workbench.runs().find(siteId, run.id());
    }

    @Test
    void savesTestsAndSuitesAndRunsThemWithTheSitesLogin(@TempDir Path folder) throws Exception {
        try (FixtureApplication application = new FixtureApplication()) {
            Workbench workbench = new Workbench(new Workspace(folder), new JUnitTestExecutor(), () -> {
                try {
                    return PlaywrightInstallation.find().environment();
                } catch (Exception missing) {
                    throw new IllegalStateException(missing);
                }
            });
            Site site = workbench.sites().save("", "The Fixture Shop", application.url("/home").toString());
            assertEquals("the-fixture-shop", site.id());

            SavedTest saved = workbench.library().save(site.id(), orderTea("OrderTea", application, "Order saved: Tea"));
            assertEquals(1, saved.checks());
            workbench.library().save(site.id(), orderTea("OrderCoffee", application, "Order saved: Coffee"));
            assertNotNull(workbench.library().nameRefusal(site.id(), "OrderTea"), "a name taken");
            assertThrows(JTestsException.class, () -> workbench.library().save(site.id(), orderTea("../Evil", application, "x")), "not a class name");

            // a wrong password: step 2, the login, fails, even on a page that draws its form after it loads
            workbench.sites().setLogin(site.id(), FixtureApplication.USERNAME, "wrong");
            RunRecord refused = awaitEnd(workbench, site.id(), workbench.runs().start(site.id(), List.of("OrderTea"), null, false));
            assertEquals(RunStatus.FAILED, refused.status());
            assertEquals(TestOutcome.FAILED, refused.results().get(1).outcome(), "the login fails, not a step after it: " + refused.results());
            assertEquals("step02", refused.results().get(1).testMethod());
            workbench.sites().forgetLogin(site.id());

            JTestsException noLogin = assertThrows(JTestsException.class, () -> workbench.runs().start(site.id(), List.of("OrderTea"), null, false));
            assertTrue(noLogin.getMessage().contains("log in"), noLogin.getMessage());

            workbench.sites().setLogin(site.id(), FixtureApplication.USERNAME, FixtureApplication.PASSWORD);
            RunRecord one = awaitEnd(workbench, site.id(), workbench.runs().start(site.id(), List.of("OrderTea"), null, false));
            assertEquals(RunStatus.PASSED, one.status(), String.valueOf(one));

            workbench.library().saveSuite(site.id(), "Orders", "Every order", List.of("OrderTea", "OrderCoffee"));
            assertThrows(JTestsException.class, () -> workbench.library().deleteTest(site.id(), "OrderTea"), "a test of a suite stays");
            RunRecord suite = awaitEnd(workbench, site.id(), workbench.runs().start(site.id(), null, "Orders", false));
            assertEquals(RunStatus.FAILED, suite.status());
            assertEquals(1, suite.passed(), "a test is counted once, whatever its steps");
            assertEquals(1, suite.failed());
            // each step is a result of its own: the coffee's 1 to 4 passed, 5 failed on its expected result
            List<TestResult> coffee = suite.results().stream().filter(result -> result.testClass().equals("OrderCoffee")).toList();
            assertEquals(List.of("step01", "step02", "step03", "step04", "step05"), coffee.stream().map(TestResult::testMethod).toList());
            assertEquals(TestOutcome.FAILED, coffee.get(4).outcome());
            assertEquals("5. Save it", coffee.get(4).displayName());
            assertEquals(List.of("OrderCoffee-step-5.png"), workbench.runs().screenshots(site.id(), suite.id()), "the page when it failed");
            String report = workbench.runs().report(site.id(), suite.id());
            assertTrue(report.contains("**Result: NOT PASSED**"), report);
            assertTrue(report.contains("## OrderCoffee: failed at step 5: Save it"), report);
            assertTrue(report.contains("**Expected:** It is saved"), report);
            assertTrue(report.contains("1. Open "), report);
            assertTrue(report.contains("5. Save it (`click button \"Save\"`): expected It is saved **← fails here**"), report);
            assertTrue(report.contains("![The page when step 5 failed](OrderCoffee-step-5.png)"), report);
            assertTrue(report.contains("**The page then:** `" + application.url("/orders")), report);
            assertTrue(report.contains("**Trace:** `OrderCoffee-trace.zip`"), report);

            // what the failed test left: its trace from step 3, the page then, scrubbed; nothing raw is left
            RunEvidence.Failure failure = workbench.runs().failures(site.id(), suite.id()).get("OrderCoffee");
            assertEquals(5, failure.step());
            assertEquals("OrderCoffee-step-5.png", failure.screenshot());
            assertEquals("OrderCoffee-trace.zip", failure.trace());
            assertTrue(failure.pageUrl().startsWith(application.url("/orders").toString()), failure.pageUrl());
            assertEquals("Orders", failure.pageTitle());
            assertFalse(Files.exists(workbench.workspace().runFolder(site.id(), suite.id()).resolve(RunEvidence.RAW)), "the raw files are gone");
            assertFalse(workbench.runs().failures(site.id(), suite.id()).containsKey("OrderTea"), "a test passed leaves nothing");
            List<String> entries = new ArrayList<>();
            boolean holdsTheUsername = false;
            try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(workbench.runs().trace(site.id(), suite.id(), "OrderCoffee")))) {
                for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                    entries.add(entry.getName());
                    String text = new String(zip.readAllBytes(), StandardCharsets.ISO_8859_1);
                    for (String secret : List.of(FixtureApplication.USERNAME, FixtureApplication.PASSWORD)) {
                        for (String form : List.of(secret, URLEncoder.encode(secret, StandardCharsets.UTF_8),
                                Base64.getEncoder().encodeToString(secret.getBytes(StandardCharsets.UTF_8)))) {
                            assertFalse(text.contains(form), entry.getName() + " holds " + form);
                        }
                    }
                    holdsTheUsername |= text.contains(BrowserStep.USERNAME);
                }
            }
            assertTrue(entries.contains("trace.trace"), entries.toString());
            assertTrue(holdsTheUsername, "the home page shows the username: the trace's snapshot of it is scrubbed, not empty");
            // the scrubbed trace still opens in Playwright's Trace Viewer, its actions listed
            try (TraceViewerServer viewer = new TraceViewerServer();
                 Playwright playwright = Playwright.create(new Playwright.CreateOptions().setEnv(PlaywrightInstallation.find().environment()))) {
                URI shown = viewer.show(workbench.workspace().runTrace(site.id(), suite.id(), "OrderCoffee"));
                Page viewed = playwright.chromium().launch().newPage();
                viewed.navigate(shown.toString());
                PlaywrightAssertions.assertThat(viewed.getByText("Save").first()).isVisible();
                assertFalse(viewed.content().contains(FixtureApplication.USERNAME), "nor in what the viewer shows");
            }
            assertTrue(report.contains("## OrderTea: passed"), report);
            assertFalse(report.contains(FixtureApplication.PASSWORD), "never the password");

            List<SavedTest> tests = workbench.library().tests(site.id());
            assertEquals(List.of("OrderCoffee", "OrderTea"), tests.stream().map(SavedTest::name).toList(), "the suite is not a test");
            assertEquals("failed", tests.getFirst().lastStatus());
            assertEquals(3, workbench.runs().list(site.id()).size(), "the refused login's, the tea's, the suite's");

            try (Stream<Path> files = Files.walk(folder)) {
                // the text files: a failed step's screenshot is a picture, its trace a zip (read above)
                for (Path file : files.filter(Files::isRegularFile).filter(file -> !file.toString().endsWith(".png") && !file.toString().endsWith(".zip")).toList()) {
                    assertFalse(Files.readString(file).contains(FixtureApplication.PASSWORD), "no password in " + file);
                }
            }
            assertFalse(Files.exists(folder.resolve("sites/the-fixture-shop/build")) && Files.list(folder.resolve("sites/the-fixture-shop/build")).findAny().isPresent(),
                    "the runs' builds are removed");
        }
    }

    @Test
    void runsATestWhereTheSiteIsNowWhereverItWasMade(@TempDir Path folder) throws Exception {
        try (FixtureApplication application = new FixtureApplication()) {
            Workbench workbench = new Workbench(new Workspace(folder), new JUnitTestExecutor(), () -> {
                try {
                    return PlaywrightInstallation.find().environment();
                } catch (Exception missing) {
                    throw new IllegalStateException(missing);
                }
            });
            // made while the site was where nothing answers now, then the site's address changed in Sites
            URI before = URI.create("http://127.0.0.1:9/home");
            Site site = workbench.sites().save("", "Shop", before.toString());
            workbench.library().save(site.id(), orderTea("OrderTea", before, "Order saved: Tea"));
            workbench.sites().save(site.id(), "Shop", application.url("/home").toString());
            workbench.sites().setLogin(site.id(), FixtureApplication.USERNAME, FixtureApplication.PASSWORD);
            RunRecord run = awaitEnd(workbench, site.id(), workbench.runs().start(site.id(), List.of("OrderTea"), null, false));
            assertEquals(RunStatus.PASSED, run.status(), String.valueOf(run));
            assertTrue(workbench.library().source(site.id(), "OrderTea").contains("siteUrl(\"" + application.url("/home") + "\")"),
                    "its file written again where the site is");
        }
    }

    @Test
    void stopsARunAndWhatItStarted(@TempDir Path folder) throws Exception {
        try (FixtureApplication application = new FixtureApplication()) {
            Workbench workbench = new Workbench(new Workspace(folder), new JUnitTestExecutor(), () -> {
                try {
                    return PlaywrightInstallation.find().environment();
                } catch (Exception missing) {
                    throw new IllegalStateException(missing);
                }
            });
            Site site = workbench.sites().save("", "Shop", application.url("/home").toString());
            workbench.library().save(site.id(), orderTea("OrderTea", application, "Order saved: Tea"));
            workbench.sites().setLogin(site.id(), FixtureApplication.USERNAME, FixtureApplication.PASSWORD);
            TestRun run = workbench.runs().start(site.id(), List.of("OrderTea"), null, false);
            // stopped while its test runs, once its browser is being driven: a fixed wait would race a fast run
            for (int i = 0; i < 1200 && run.record().running().isEmpty(); i++) Thread.sleep(50);
            workbench.runs().cancel(run.id());
            assertEquals(RunStatus.CANCELLED, awaitEnd(workbench, site.id(), run).status());
        }
    }
}
