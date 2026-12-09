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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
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
import org.jtools.jtests.core.plan.PlanEdit;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.plan.PlanStep;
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

    private static TestPlan test(String name) {
        return TestPlan.ofActions(name, "Open the orders", URI.create("https://app.example/"), List.of(), false, null,
                List.of(new BrowserStep(StepAction.EXPECT_VISIBLE, Target.of(Target.Kind.TEXT, "Orders"), null, "")));
    }

    @Test
    void neverTakesJTestsItselfForASite(@TempDir Path folder) {
        Workbench workbench = new Workbench(new Workspace(folder), new FakeExecutor(), Map::of);
        assertEquals("me", workbench.sites().save("", "Me", "http://127.0.0.1:8096/").id(), "no page served yet: any address is a site");
        workbench.ownAddress().servedOn(() -> 8096);
        for (String itself : List.of("http://localhost:8096/", "http://127.0.0.1:8096/#/tests", "http://[::1]:8096/")) {
            JTestsException refused = assertThrows(JTestsException.class, () -> workbench.sites().save("", "Me", itself));
            assertTrue(refused.getMessage().contains("is this JTests itself"), refused.getMessage());
        }
        workbench.sites().save("", "Other", "http://localhost:8097/");
        workbench.sites().save("", "Remote", "http://shop.example:8096/");
        JTestsException run = assertThrows(JTestsException.class, () -> workbench.runs().start("me", List.of("Any"), "", false),
                "a site kept from before that is JTests itself now");
        assertTrue(run.getMessage().contains("is this JTests itself"), run.getMessage());
    }

    @Test
    void showsAPlanOnlyWhileItStillSaysWhatTheTestDoes(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), new FakeExecutor(), Map::of);
        Site site = workbench.sites().save("", "Shop", "https://app.example/");
        TestPlan plan = TestPlan.ofActions("OpenOrders", "Open the orders", URI.create("https://app.example/"), List.of(), false, null,
                List.of(new BrowserStep(StepAction.EXPECT_VISIBLE, Target.of(Target.Kind.TEXT, "Orders"), null, "The orders are shown")));
        SavedTest saved = workbench.library().save(site.id(), plan);
        assertTrue(saved.hasPlan() && !saved.editedByHand());
        assertEquals(plan, workbench.library().plan(site.id(), "OpenOrders"));

        Path file = folder.resolve("sites/shop/java/OpenOrders.java");
        Files.writeString(file, Files.readString(file).replace("// A test written by JTests", "// A test written by JTests, changed by hand"));
        assertTrue(workbench.library().tests(site.id()).getFirst().editedByHand());
        JTestsException edited = assertThrows(JTestsException.class, () -> workbench.library().plan(site.id(), "OpenOrders"));
        assertTrue(edited.getMessage().contains("edited by hand"), edited.getMessage());

        Files.writeString(folder.resolve("sites/shop/java/ByHand.java"), "class ByHand {}");
        JTestsException byHand = assertThrows(JTestsException.class, () -> workbench.library().plan(site.id(), "ByHand"));
        assertTrue(byHand.getMessage().contains("written by hand"), byHand.getMessage());

        // what the page reads to offer Build and Demo: exactly the tests whose plan is given
        workbench.library().save(site.id(), TestPlan.ofActions("ListOrders", "List the orders", URI.create("https://app.example/"), List.of(), false,
                null, List.of(new BrowserStep(StepAction.EXPECT_VISIBLE, Target.of(Target.Kind.TEXT, "Orders"), null, "The orders are shown"))));
        Files.writeString(folder.resolve("sites/shop/java/SavedBeforePlans.java"), "class SavedBeforePlans {}");
        workbench.workspace().writeTestRecord(site.id(), "SavedBeforePlans", new TestRecord("Saved before plans", "2026-12-06T10:00:00Z", 1));
        Map<String, Boolean> demoable = new java.util.TreeMap<>();
        for (SavedTest test : workbench.library().tests(site.id())) {
            demoable.put(test.name(), test.demoable());
            boolean planGiven;
            try {
                workbench.library().plan(site.id(), test.name());
                planGiven = true;
            } catch (JTestsException refused) {
                planGiven = false;
            }
            assertEquals(planGiven, test.demoable(), test.name());
        }
        assertEquals(Map.of("ByHand", false, "ListOrders", true, "OpenOrders", false, "SavedBeforePlans", false), demoable);
    }

    @Test
    void editsAPlanAndWritesItsTestAgain(@TempDir Path folder) {
        Workbench workbench = new Workbench(new Workspace(folder), new FakeExecutor(), Map::of);
        Site site = workbench.sites().save("", "Shop", "https://app.example/");
        BrowserStep open = new BrowserStep(StepAction.CLICK, Target.of(Target.Kind.TEXT, "Orders"), null, "Open the orders");
        BrowserStep shown = new BrowserStep(StepAction.EXPECT_VISIBLE, Target.of(Target.Kind.LABEL, "Product"), null, "The form is shown");
        BrowserStep help = new BrowserStep(StepAction.CLICK, Target.of(Target.Kind.TEXT, "Help"), null, "Open the help");
        BrowserStep save = new BrowserStep(StepAction.CLICK, Target.role("button", "Save"), null, "Save");
        workbench.library().save(site.id(), new TestPlan("Orders", "Open the orders", URI.create("https://app.example/"), null,
                List.of(), false, null, List.of(new PlanStep(open, shown), PlanStep.of(help), PlanStep.of(save))));

        // the help dropped, the save first and explained otherwise, the orders' expected result dropped
        SavedTest edited = workbench.library().editPlan(site.id(), "Orders",
                List.of(new PlanEdit(2, "Save the order", false), new PlanEdit(0, "Open the orders", false)));
        assertEquals(0, edited.checks());
        assertFalse(edited.editedByHand(), "written by JTests from the plan");
        TestPlan plan = workbench.library().plan(site.id(), "Orders");
        assertEquals(List.of("Save the order", "Open the orders"), plan.steps().stream().map(step -> step.action().caption()).toList());
        assertNull(plan.steps().get(1).expected());
        String source = workbench.library().source(site.id(), "Orders");
        assertTrue(source.indexOf("\"2. Save the order\"") < source.indexOf("\"3. Open the orders\"") && !source.contains("Help"), source);

        assertThrows(JTestsException.class, () -> workbench.library().editPlan(site.id(), "Orders", List.of(new PlanEdit(5, "x", false))));
        assertThrows(JTestsException.class, () -> workbench.library().editPlan(site.id(), "Orders", List.of(new PlanEdit(0, " ", false))));
        assertEquals(0, workbench.library().editPlan(site.id(), "Orders", List.of()).checks(), "every step may go: it still opens the site");
        assertEquals(List.of(), workbench.library().plan(site.id(), "Orders").steps());
    }

    @Test
    void keepsASuiteAsItWasWhenItsNewVersionDoesNotCompile(@TempDir Path folder) {
        FakeExecutor executor = new FakeExecutor();
        Workbench workbench = new Workbench(new Workspace(folder), executor, Map::of);
        Site site = workbench.sites().save("", "Shop", "https://app.example/");
        workbench.library().save(site.id(), test("OrderTea"));
        workbench.library().save(site.id(), test("OrderCoffee"));
        workbench.library().saveSuite(site.id(), "Smoke", "", List.of("OrderTea"));
        String before = workbench.library().source(site.id(), "Smoke");
        executor.refused = "Smoke";
        assertThrows(JTestsException.class, () -> workbench.library().saveSuite(site.id(), "Smoke", "", List.of("OrderTea", "OrderCoffee")));
        assertEquals(before, workbench.library().source(site.id(), "Smoke"), "the suite's class as it was");
        assertEquals(List.of("OrderTea"), workbench.library().suites(site.id()).getFirst().tests());
    }

    @Test
    void deletesOnlyTheTestsItHas(@TempDir Path folder) {
        Workbench workbench = new Workbench(new Workspace(folder), new FakeExecutor(), Map::of);
        Site site = workbench.sites().save("", "Shop", "https://app.example/");
        workbench.library().save(site.id(), test("OrderTea"));
        workbench.library().saveSuite(site.id(), "Smoke", "", List.of("OrderTea"));
        assertThrows(JTestsException.class, () -> workbench.library().deleteTest(site.id(), "Nothing"));
        assertThrows(JTestsException.class, () -> workbench.library().deleteTest(site.id(), "Smoke"), "a suite is not a test");
    }

    @Test
    void removesASitesRunsWithIt(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), new FakeExecutor(), Map::of);
        Site site = workbench.sites().save("", "Shop", "https://app.example/");
        Files.createDirectories(folder.resolve("sites/shop/runs"));
        workbench.sites().delete(site.id());
        assertTrue(!Files.exists(folder.resolve("sites/shop")));
    }

    @Test
    void stopsARunWhoseJvmStartsAfterTheStop() {
        TestRun run = new TestRun("20261206-120000-abcd", "shop", "OrderTea", "chromium", List.of("OrderTea"), Credentials.none());
        assertTrue(run.cancel("Stopped by the user."));
        AtomicBoolean killed = new AtomicBoolean();
        run.attach(new TestExecutor.Execution() {
            @Override
            public boolean await() { return true; }

            @Override
            public void cancel() { killed.set(true); }
        });
        assertTrue(killed.get(), "a JVM attached to a stopped run is stopped at once");
        run.end(RunStatus.PASSED, null);
        assertEquals(RunStatus.CANCELLED, run.status(), "the first end is the one kept");
    }
}
