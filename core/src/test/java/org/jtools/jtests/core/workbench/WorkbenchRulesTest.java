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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.port.TestExecutor;
import org.jtools.jtests.core.plan.PlanEdit;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.script.TestEnvironment;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The workbench's rules on a workspace of the test's own, with an executor that pretends to compile and never runs. */
class WorkbenchRulesTest {

    /** An executor whose compiler refuses whatever {@code refused} names, and whose runs never start: it keeps their environment. */
    static final class FakeExecutor implements TestExecutor {
        volatile String refused = "";
        volatile Map<String, String> environment = Map.of();

        @Override
        public void compile(Path sources, List<String> classNames, Path classes) throws TestExecutionException {
            if (classNames.contains(refused)) throw new TestExecutionException(refused + ".java:1: error");
        }

        @Override
        public Execution start(Path classes, List<String> classNames, Map<String, String> environment, Listener listener) {
            this.environment = Map.copyOf(environment);
            throw new UnsupportedOperationException("no runs here");
        }
    }

    /** A run once it has ended: here, at its start, which never comes. */
    private static void awaitEnd(TestRun run) throws InterruptedException {
        for (int i = 0; i < 200 && run.status() == RunStatus.RUNNING; i++) Thread.sleep(20);
        assertTrue(run.status() != RunStatus.RUNNING, "the run ended");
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
    void keepsNoLoginInASitesAddress(@TempDir Path folder) throws Exception {
        Workspace workspace = new Workspace(folder.resolve("workspace"));
        Workbench workbench = new Workbench(workspace, new FakeExecutor(), Map::of);
        JTestsException refused = assertThrows(JTestsException.class, () -> workbench.sites().save("", "Shop", "https://bob:secret@shop.example/"));
        assertTrue(refused.getMessage().contains("login") && !refused.getMessage().contains("secret"), refused.getMessage());
        assertEquals(List.of(), workbench.sites().all(), "nothing saved");

        // a site file written before JTests refused them: the login goes, from the file too
        workspace.saveSites(List.of(new Site("shop", "Shop", "https://bob:s%40cret@shop.example:8443/app/?lang=en#top"),
                new Site("plain", "Plain", "https://plain.example/")));
        assertEquals(List.of("https://shop.example:8443/app/?lang=en#top", "https://plain.example/"),
                workbench.sites().all().stream().map(Site::url).toList());
        String file = Files.readString(folder.resolve("workspace/sites.json"));
        assertFalse(file.contains("bob") || file.contains("cret"), file);
        assertEquals("https://shop.example:8443/app/?lang=en#top", workbench.sites().require("shop").url());
        assertEquals("new-2", workbench.sites().save("", "New", "https://new.example/").id(), "new: the page's address for a site being added");
    }

    @Test
    void keepsASitesLetForItsVariantsUntilItIsReaddressed(@TempDir Path folder) {
        Workbench workbench = new Workbench(new Workspace(folder), new FakeExecutor(), Map::of);
        String id = workbench.sites().save("", "Bank", "https://bank.example/").id();
        assertFalse(workbench.sites().require(id).variantsMaySend(), "never allowed before the user says so");
        workbench.sites().letVariantsSend(id, true);
        assertTrue(new Workbench(new Workspace(folder), new FakeExecutor(), Map::of).sites().require(id).variantsMaySend(), "kept with the site");
        workbench.sites().save(id, "My bank", "https://bank.example/");
        assertTrue(workbench.sites().require(id).variantsMaySend(), "renamed: the same site");
        workbench.sites().save(id, "My bank", "https://bank.other.example/");
        assertFalse(workbench.sites().require(id).variantsMaySend(), "readdressed: asked again");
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
    void deletesARunOnlyOnceItHasEnded(@TempDir Path folder) throws Exception {
        CountDownLatch end = new CountDownLatch(1);
        TestExecutor waiting = new TestExecutor() {
            @Override
            public void compile(Path sources, List<String> classNames, Path classes) {}

            @Override
            public Execution start(Path classes, List<String> classNames, Map<String, String> environment, Listener listener) {
                return new Execution() {
                    @Override
                    public boolean await() throws InterruptedException {
                        end.await();
                        return true;
                    }

                    @Override
                    public void cancel() { end.countDown(); }
                };
            }
        };
        Workbench workbench = new Workbench(new Workspace(folder), waiting, Map::of);
        Site site = workbench.sites().save("", "Shop", "https://app.example/");
        workbench.library().save(site.id(), test("OrderTea"));
        TestRun run = workbench.runs().start(site.id(), List.of("OrderTea"), null, false);
        JTestsException underWay = assertThrows(JTestsException.class, () -> workbench.runs().delete(site.id(), run.id()));
        assertTrue(underWay.getMessage().contains("under way"), underWay.getMessage());

        workbench.runs().cancel(run.id());
        Path record = folder.resolve("sites/" + site.id() + "/runs/" + run.id() + ".json");
        for (int i = 0; i < 200; i++) {
            try {
                workbench.runs().delete(site.id(), run.id());
                break;
            } catch (JTestsException ending) {
                Thread.sleep(20);
            }
        }
        assertFalse(Files.exists(record), "deleted once its record was written");
        assertThrows(JTestsException.class, () -> workbench.runs().find(site.id(), run.id()), "nor found as the run just made");
        assertEquals(List.of(), workbench.runs().list(site.id()));
    }

    @Test
    void runsTheTestsWhereTheSiteIsNow(@TempDir Path folder) throws Exception {
        FakeExecutor executor = new FakeExecutor();
        Workbench workbench = new Workbench(new Workspace(folder), executor, Map::of);
        Site site = workbench.sites().save("", "Shop", "https://app.example/");
        workbench.library().save(site.id(), test("OrderTea"));
        workbench.sites().save(site.id(), "Shop", "https://test.example/shop/");
        awaitEnd(workbench.runs().start(site.id(), List.of("OrderTea"), null, false));
        assertEquals("https://test.example/shop/", executor.environment.get(TestEnvironment.SITE_URL));
    }

    @Test
    void writesAgainBeforeARunOnlyTheTestsItWroteThatNobodyEdited(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), new FakeExecutor(), Map::of);
        Site site = workbench.sites().save("", "Shop", "https://app.example/");
        BrowserStep toOrders = new BrowserStep(StepAction.NAVIGATE, null, "https://app.example/orders?status=open", "Open the orders");
        for (String name : List.of("OpenOrders", "WrittenBefore", "EditedByHand")) {
            workbench.library().save(site.id(), TestPlan.ofActions(name, "Open the orders", URI.create("https://app.example/"), List.of(), false, null,
                    List.of(toOrders)));
        }
        workbench.library().saveSuite(site.id(), "Smoke", "", List.of("OpenOrders", "WrittenBefore", "EditedByHand"));
        Path java = folder.resolve("sites/shop/java");
        // written as an older JTests wrote it, the site's address in it: its record's fingerprint is that file's
        String old = Files.readString(java.resolve("WrittenBefore.java")).replace("page.navigate(SITE_URL);", "page.navigate(\"https://app.example/\");");
        Files.writeString(java.resolve("WrittenBefore.java"), old);
        TestRecord record = workbench.workspace().testRecord(site.id(), "WrittenBefore").orElseThrow();
        workbench.workspace().writeTestRecord(site.id(), "WrittenBefore", new TestRecord(record.request(), record.created(), record.checks(),
                record.plan(), TestLibrary.hash(old)));
        String byHand = Files.readString(java.resolve("EditedByHand.java")).replace("// A test written by JTests", "// A test written by JTests, then by hand");
        Files.writeString(java.resolve("EditedByHand.java"), byHand);
        String suite = Files.readString(java.resolve("Smoke.java"));
        String openOrders = Files.readString(java.resolve("OpenOrders.java"));

        // the file an older JTests wrote is written as JTests writes it now; the others are left as they are
        awaitEnd(workbench.runs().start(site.id(), null, "Smoke", false));
        assertTrue(Files.readString(java.resolve("WrittenBefore.java")).contains("page.navigate(SITE_URL);"));
        assertEquals(openOrders, Files.readString(java.resolve("OpenOrders.java")));
        assertEquals(byHand, Files.readString(java.resolve("EditedByHand.java")), "a test edited by hand is left as it is");
        assertEquals(suite, Files.readString(java.resolve("Smoke.java")), "and a suite");

        // the site moved: Build and Demo go there at once, its files follow at the next run
        workbench.sites().save(site.id(), "Shop", "https://test.example/");
        TestPlan there = workbench.library().plan(site.id(), "OpenOrders");
        assertEquals(URI.create("https://test.example/"), there.url());
        assertEquals("https://test.example/orders?status=open", there.steps().getFirst().action().value());
        assertEquals(openOrders, Files.readString(java.resolve("OpenOrders.java")), "not written on reading");

        awaitEnd(workbench.runs().start(site.id(), null, "Smoke", false));
        for (String name : List.of("OpenOrders", "WrittenBefore")) {
            String source = workbench.library().source(site.id(), name);
            assertTrue(source.contains("static final String SITE_URL = siteUrl(\"https://test.example/\");"), source);
            assertTrue(source.contains("page.navigate(onTheSite(\"/orders?status=open\"));"), source);
            assertEquals(there.steps(), workbench.library().plan(site.id(), name).steps(), "its plan kept, on the site where it is now");
            assertEquals(URI.create("https://test.example"), workbench.workspace().testRecord(site.id(), name).orElseThrow().plan().origin(),
                    "its plan's file follows");
        }
        assertTrue(workbench.library().tests(site.id()).stream().filter(test -> !test.name().equals("EditedByHand")).noneMatch(SavedTest::editedByHand),
                "written again by JTests, its fingerprint with it");
        assertEquals(byHand, Files.readString(java.resolve("EditedByHand.java")));
        assertEquals(suite, Files.readString(java.resolve("Smoke.java")));

        // once: a run after it writes nothing again
        String upToDate = Files.readString(java.resolve("OpenOrders.java"));
        String fingerprint = workbench.workspace().testRecord(site.id(), "OpenOrders").orElseThrow().sourceHash();
        awaitEnd(workbench.runs().start(site.id(), List.of("OpenOrders"), null, false));
        assertEquals(upToDate, Files.readString(java.resolve("OpenOrders.java")));
        assertEquals(fingerprint, workbench.workspace().testRecord(site.id(), "OpenOrders").orElseThrow().sourceHash());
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
    void createsASuiteOnlyUnderANameTheSiteHasNot(@TempDir Path folder) {
        Workbench workbench = new Workbench(new Workspace(folder.resolve("workspace")), new FakeExecutor(), Map::of);
        Site site = workbench.sites().save("", "Shop", "https://app.example/");
        workbench.library().save(site.id(), test("OrderTea"));
        workbench.library().save(site.id(), test("OrderCoffee"));
        workbench.library().createSuite(site.id(), "Smoke", "The smoke tests", List.of("OrderTea"));
        JTestsException suite = assertThrows(JTestsException.class,
                () -> workbench.library().createSuite(site.id(), "Smoke", "", List.of("OrderCoffee")));
        assertTrue(suite.getMessage().contains("already has a test or suite named Smoke"), suite.getMessage());
        assertThrows(JTestsException.class, () -> workbench.library().createSuite(site.id(), "OrderTea", "", List.of("OrderCoffee")), "a test's name");
        assertEquals(List.of("OrderTea"), workbench.library().suites(site.id()).getFirst().tests(), "the suite kept as it was");
        workbench.library().saveSuite(site.id(), "Smoke", "", List.of("OrderCoffee"));
        assertEquals(List.of("OrderCoffee"), workbench.library().suites(site.id()).getFirst().tests(), "saved, it is replaced");
        Map<String, List<String>> suitesOf = workbench.library().tests(site.id()).stream()
                .collect(java.util.stream.Collectors.toMap(SavedTest::name, SavedTest::suites));
        assertEquals(Map.of("OrderCoffee", List.of("Smoke"), "OrderTea", List.of()), suitesOf, "each test knows the suites that run it");
        writeQuietly(folder.resolve("workspace/sites").resolve(site.id()).resolve("suites/Smoke.json"), "{ broken by hand");
        assertEquals(2, workbench.library().tests(site.id()).size(), "a suite's broken file leaves the tests listed");
    }

    private static void writeQuietly(Path file, String text) {
        try {
            java.nio.file.Files.writeString(file, text);
        } catch (java.io.IOException failed) {
            throw new java.io.UncheckedIOException(failed);
        }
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
    void stopsTheJvmOfARunUnderWay() {
        TestRun run = new TestRun("20261206-120000-abcd", "shop", "OrderTea", "chromium", List.of("OrderTea"), Credentials.none());
        AtomicBoolean killed = new AtomicBoolean();
        run.attach(new TestExecutor.Execution() {
            @Override
            public boolean await() { return true; }

            @Override
            public void cancel() { killed.set(true); }
        });
        assertTrue(run.cancel(Said.of("runs.stopped")));
        assertTrue(killed.get(), "its JVM, and the browser it started, stopped");
        assertEquals(RunStatus.CANCELLED, run.status());
    }

    @Test
    void stopsARunWhoseJvmStartsAfterTheStop() {
        TestRun run = new TestRun("20261206-120000-abcd", "shop", "OrderTea", "chromium", List.of("OrderTea"), Credentials.none());
        assertTrue(run.cancel(Said.of("runs.stopped")));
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
