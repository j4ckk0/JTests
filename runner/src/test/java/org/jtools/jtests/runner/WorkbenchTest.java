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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.jtools.jtests.browser.FixtureApplication;
import org.jtools.jtests.browser.PlaywrightInstallation;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.script.GuidedTest;
import org.jtools.jtests.core.step.GuideStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.jtools.jtests.core.workbench.SavedTest;
import org.jtools.jtests.core.workbench.Site;
import org.jtools.jtests.core.workbench.RunRecord;
import org.jtools.jtests.core.workbench.RunStatus;
import org.jtools.jtests.core.workbench.TestRun;
import org.jtools.jtests.core.workbench.Workbench;
import org.jtools.jtests.core.workbench.Workspace;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The workbench on a workspace of the test's own: a site, its login, a test saved, a suite, their runs. */
class WorkbenchTest {

    private static GuidedTest orderTea(String className, FixtureApplication application, String expected) {
        return GuidedTest.ofActions(className, "Order tea", application.url("/home"), List.of(
                new GuideStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#username"), GuideStep.USERNAME, ""),
                new GuideStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#password"), GuideStep.PASSWORD, ""),
                new GuideStep(StepAction.CLICK, Target.of(Target.Kind.CSS, "form button"), null, "")), false, null, List.of(
                new GuideStep(StepAction.CLICK, Target.of(Target.Kind.TEXT, "Orders"), null, "Open the orders"),
                new GuideStep(StepAction.FILL, Target.of(Target.Kind.LABEL, "Product"), "Tea", "Name the product"),
                new GuideStep(StepAction.CLICK, Target.role("button", "Save"), null, "Save it"),
                new GuideStep(StepAction.EXPECT_TEXT, Target.of(Target.Kind.CSS, "[role=status]"), expected, "It is saved")));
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

            SavedTest saved = workbench.library().saveTest(site.id(), orderTea("OrderTea", application, "Order saved: Tea"));
            assertEquals(1, saved.checks());
            workbench.library().saveTest(site.id(), orderTea("OrderCoffee", application, "Order saved: Coffee"));
            assertThrows(JTestsException.class, () -> workbench.library().saveTest(site.id(), orderTea("OrderTea", application, "x")), "a name taken");
            assertThrows(JTestsException.class, () -> workbench.library().saveTest(site.id(), orderTea("../Evil", application, "x")), "not a class name");

            JTestsException noLogin = assertThrows(JTestsException.class, () -> workbench.runs().start(site.id(), List.of("OrderTea"), null, false));
            assertTrue(noLogin.getMessage().contains("log in"), noLogin.getMessage());

            workbench.sites().setLogin(site.id(), FixtureApplication.USERNAME, FixtureApplication.PASSWORD);
            RunRecord one = awaitEnd(workbench, site.id(), workbench.runs().start(site.id(), List.of("OrderTea"), null, false));
            assertEquals(RunStatus.PASSED, one.status(), String.valueOf(one));

            workbench.library().saveSuite(site.id(), "Orders", "Every order", List.of("OrderTea", "OrderCoffee"));
            assertThrows(JTestsException.class, () -> workbench.library().deleteTest(site.id(), "OrderTea"), "a test of a suite stays");
            RunRecord suite = awaitEnd(workbench, site.id(), workbench.runs().start(site.id(), null, "Orders", false));
            assertEquals(RunStatus.FAILED, suite.status());
            assertEquals(1, suite.passed());
            assertEquals(1, suite.failed());

            List<SavedTest> tests = workbench.library().tests(site.id());
            assertEquals(List.of("OrderCoffee", "OrderTea"), tests.stream().map(SavedTest::name).toList(), "the suite is not a test");
            assertEquals("failed", tests.getFirst().lastStatus());
            assertEquals(2, workbench.runs().list(site.id()).size());

            try (Stream<Path> files = Files.walk(folder)) {
                for (Path file : files.filter(Files::isRegularFile).toList()) {
                    assertFalse(Files.readString(file).contains(FixtureApplication.PASSWORD), "no password in " + file);
                }
            }
            assertFalse(Files.exists(folder.resolve("sites/the-fixture-shop/build")) && Files.list(folder.resolve("sites/the-fixture-shop/build")).findAny().isPresent(),
                    "the runs' builds are removed");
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
            workbench.library().saveTest(site.id(), orderTea("OrderTea", application, "Order saved: Tea"));
            workbench.sites().setLogin(site.id(), FixtureApplication.USERNAME, FixtureApplication.PASSWORD);
            TestRun run = workbench.runs().start(site.id(), List.of("OrderTea"), null, false);
            // stopped while its test runs, once its browser is being driven: a fixed wait would race a fast run
            for (int i = 0; i < 1200 && run.record().running().isEmpty(); i++) Thread.sleep(50);
            workbench.runs().cancel(run.id());
            assertEquals(RunStatus.CANCELLED, awaitEnd(workbench, site.id(), run).status());
        }
    }
}
