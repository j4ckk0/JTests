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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.port.TestExecutor;
import org.jtools.jtests.core.script.PlaywrightTestWriter;
import org.jtools.jtests.core.step.GuideStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The workbench's rules on a workspace of the test's own, with an executor that pretends to compile and never runs. */
class WorkbenchRulesTest {

    /** An executor whose compiler refuses whatever {@code refused} names, and whose runs never start. */
    static final class FakeExecutor implements TestExecutor {
        volatile String refused = "";

        @Override
        public void compile(Path sources, List<String> classNames, Path classes) throws TestExecutionException {
            if (classNames.contains(refused)) throw new TestExecutionException(refused + ".java:1: error");
        }

        @Override
        public Execution start(Path classes, List<String> classNames, Map<String, String> environment, Listener listener) {
            throw new UnsupportedOperationException("no runs here");
        }
    }

    private static PlaywrightTestWriter.GuidedTest test(String name) {
        return new PlaywrightTestWriter.GuidedTest(name, "Open the orders", URI.create("https://app.example/"), List.of(), false, null,
                List.of(new GuideStep(StepAction.EXPECT_VISIBLE, Target.of(Target.Kind.TEXT, "Orders"), null, "")));
    }

    @Test
    void keepsASuiteAsItWasWhenItsNewVersionDoesNotCompile(@TempDir Path folder) {
        FakeExecutor executor = new FakeExecutor();
        Workbench workbench = new Workbench(new Workspace(folder), executor, Map::of);
        Site site = workbench.saveSite("", "Shop", "https://app.example/");
        workbench.saveTest(site.id(), test("OrderTea"));
        workbench.saveTest(site.id(), test("OrderCoffee"));
        workbench.saveSuite(site.id(), "Smoke", "", List.of("OrderTea"));
        String before = workbench.source(site.id(), "Smoke");
        executor.refused = "Smoke";
        assertThrows(JTestsException.class, () -> workbench.saveSuite(site.id(), "Smoke", "", List.of("OrderTea", "OrderCoffee")));
        assertEquals(before, workbench.source(site.id(), "Smoke"), "the suite's class as it was");
        assertEquals(List.of("OrderTea"), workbench.suites(site.id()).getFirst().tests());
    }

    @Test
    void deletesOnlyTheTestsItHas(@TempDir Path folder) {
        Workbench workbench = new Workbench(new Workspace(folder), new FakeExecutor(), Map::of);
        Site site = workbench.saveSite("", "Shop", "https://app.example/");
        workbench.saveTest(site.id(), test("OrderTea"));
        workbench.saveSuite(site.id(), "Smoke", "", List.of("OrderTea"));
        assertThrows(JTestsException.class, () -> workbench.deleteTest(site.id(), "Nothing"));
        assertThrows(JTestsException.class, () -> workbench.deleteTest(site.id(), "Smoke"), "a suite is not a test");
    }

    @Test
    void removesASitesRunsWithIt(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), new FakeExecutor(), Map::of);
        Site site = workbench.saveSite("", "Shop", "https://app.example/");
        Files.createDirectories(folder.resolve("sites/shop/runs"));
        workbench.deleteSite(site.id());
        assertTrue(!Files.exists(folder.resolve("sites/shop")));
    }

    @Test
    void stopsARunWhoseJvmStartsAfterTheStop() {
        TestRun run = new TestRun("20261206-120000-abcd", "shop", "OrderTea", List.of("OrderTea"), Credentials.none());
        assertTrue(run.cancel("Stopped by the user."));
        AtomicBoolean killed = new AtomicBoolean();
        run.attach(new TestExecutor.Execution() {
            @Override
            public boolean await() { return true; }

            @Override
            public void cancel() { killed.set(true); }
        });
        assertTrue(killed.get(), "a JVM attached to a stopped run is stopped at once");
        run.end(TestRun.Status.PASSED, null);
        assertEquals(TestRun.Status.CANCELLED, run.status(), "the first end is the one kept");
    }
}
