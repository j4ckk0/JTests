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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.jtools.framework.support.Json;
import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.port.TestExecutor.TestOutcome;
import org.jtools.jtests.core.port.TestExecutor.TestResult;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The workspace's files: those JTests 1.0.0 wrote read the same now; what is written reads back the same, a test's
 * plan checked again as it is read.
 */
class WorkspaceTest {

    @Test
    void readsTheRecordsOfJTests100(@TempDir Path folder) throws Exception {
        Path site = folder.resolve("sites/shop");
        Files.createDirectories(site.resolve("tests"));
        Files.createDirectories(site.resolve("suites"));
        Files.createDirectories(site.resolve("runs"));
        Files.writeString(site.resolve("tests/OrderTea.json"), """
                {"request": "Order tea", "created": "2026-12-06T10:00:00Z", "checks": 1}""");
        Files.writeString(site.resolve("suites/Orders.json"), """
                {"title": "Every order", "tests": ["OrderTea", "OrderCoffee"]}""");
        Files.writeString(site.resolve("runs/20261206-100000-ab12.json"), """
                {"id": "20261206-100000-ab12", "site": "shop", "title": "OrderTea", "classes": ["OrderTea"],
                 "status": "failed", "startedAt": "2026-12-06T10:00:00Z", "endedAt": "2026-12-06T10:00:09Z",
                 "running": "", "error": "", "passed": 1, "failed": 1, "skipped": 0,
                 "results": [
                   {"testClass": "OrderTea", "displayName": "Order tea", "status": "passed", "durationMs": 812,
                    "message": null, "trace": null},
                   {"testClass": "OrderCoffee", "displayName": "Order coffee", "status": "failed", "durationMs": 901,
                    "message": "expected Coffee", "trace": "at OrderCoffee"}],
                 "output": ["a line"]}""");
        Workspace workspace = new Workspace(folder);

        assertEquals(Optional.of(new TestRecord("Order tea", "2026-12-06T10:00:00Z", 1)), workspace.testRecord("shop", "OrderTea"));
        assertEquals(Optional.empty(), workspace.testRecord("shop", "ByHand"), "a test written by hand has no record");
        assertNull(workspace.testRecord("shop", "OrderTea").orElseThrow().plan(), "a record of JTests 1.0.0: no plan, not by hand");
        assertEquals(new TestSuite("Orders", "Every order", List.of("OrderTea", "OrderCoffee")), workspace.suite("shop", "Orders"));
        assertEquals(List.of("Orders"), workspace.suiteNames("shop"));

        RunRecord run = workspace.runs("shop", 10).getFirst();
        assertEquals(RunStatus.FAILED, run.status());
        assertEquals(List.of("OrderTea"), run.classes());
        assertEquals(1, run.passed());
        assertEquals(1, run.failed());
        assertEquals(new TestResult("OrderCoffee", "", "Order coffee", TestOutcome.FAILED, 901, "expected Coffee", "at OrderCoffee"),
                run.results().get(1), "a result of 1.0.0: no test method");
        assertEquals(Optional.of(TestOutcome.FAILED), run.outcomeOf("OrderCoffee"));
        // a test that logs in by hand, run without a window: its site opened, then nothing more run
        RunRecord byHand = new RunRecord("20261209-100000-cd34", "shop", "ByHand", "chrome", List.of("ByHand"), RunStatus.PASSED, "", "", "", Said.NOTHING,
                List.of(new TestResult("ByHand", "step01", "1. Open", TestOutcome.PASSED, 10, "", ""),
                        new TestResult("ByHand", "step02", "2. Log in by hand", TestOutcome.ABORTED, 1, "logs in by hand", ""),
                        new TestResult("ByHand", "step03", "3. Open the orders", TestOutcome.ABORTED, 1, "Not run: step 2 did not pass.", "")),
                List.of());
        assertEquals(Optional.of(TestOutcome.ABORTED), byHand.outcomeOf("ByHand"), "a test passes only when every step ran and passed");
        assertEquals(0, byHand.passed());
        assertEquals(1, byHand.skipped(), "counted as not run");
        assertEquals(RunStatus.SKIPPED, byHand.statusWithoutFailure());
        RunRecord withTea = new RunRecord("20261209-100000-ef56", "shop", "Tea and ByHand", "chrome", List.of("OrderTea", "ByHand"),
                RunStatus.RUNNING, "", "", "", Said.NOTHING, java.util.stream.Stream.concat(
                        java.util.stream.Stream.of(new TestResult("OrderTea", "step01", "1. Open", TestOutcome.PASSED, 10, "", "")),
                        byHand.results().stream()).toList(), List.of());
        assertEquals(RunStatus.SKIPPED, withTea.statusWithoutFailure(), "a test passed, another did not run: not passed");
        assertEquals(RunStatus.PASSED, new RunRecord("r", "shop", "Tea", "chrome", List.of("OrderTea"), RunStatus.RUNNING, "", "", "", Said.NOTHING,
                withTea.results().subList(0, 1), List.of()).statusWithoutFailure());
        assertEquals(RunStatus.ERROR, new RunRecord("r", "shop", "None", "chrome", List.of("None"), RunStatus.RUNNING, "", "", "", Said.NOTHING,
                List.of(), List.of()).statusWithoutFailure(), "none ran");
        assertEquals("", run.browser(), "a run of 1.0.0 did not say its browser");
        assertEquals(List.of("a line"), run.output());
    }

    @Test
    void keepsATestsPlanAndReadsItBackChecked(@TempDir Path folder) throws Exception {
        Workspace workspace = new Workspace(folder);
        BrowserStep fill = new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#user"), BrowserStep.USERNAME, "Type your username.");
        BrowserStep add = new BrowserStep(StepAction.CLICK, Target.role("button", "Add to cart"), null, "Add the backpack");
        BrowserStep badge = new BrowserStep(StepAction.EXPECT_TEXT, Target.of(Target.Kind.CSS, ".cart-badge"), "1", "The cart shows 1");
        BrowserStep start = new BrowserStep(StepAction.NAVIGATE, null, "https://www.shop.example/inventory", "Go where the guide started.");
        TestPlan plan = new TestPlan("AddTheBackpack", "Add the backpack", URI.create("https://shop.example/"),
                URI.create("https://www.shop.example"), List.of(fill), false, start, List.of(new PlanStep(add, badge)));
        workspace.writeTestRecord("shop", "AddTheBackpack", new TestRecord("Add the backpack", "2026-12-07T10:00:00Z", 1, plan, "abc"));
        TestRecord read = workspace.testRecord("shop", "AddTheBackpack").orElseThrow();
        assertEquals(plan, read.plan(), "the plan, its www. origin kept: the same site");
        assertEquals("abc", read.sourceHash());

        // a plan changed on disk to leave the site is not one a guide could have made: it is left out
        Path file = folder.resolve("sites/shop/tests/AddTheBackpack.json");
        Files.writeString(file, Files.readString(file).replace("https://www.shop.example/inventory", "https://elsewhere.example/"));
        TestRecord tampered = workspace.testRecord("shop", "AddTheBackpack").orElseThrow();
        assertNull(tampered.plan());
        assertEquals("Add the backpack", tampered.request(), "the record stays");
    }

    @Test
    void writesWhatItReads(@TempDir Path folder) {
        Workspace workspace = new Workspace(folder);
        RunRecord run = new RunRecord("20261206-100000-ab12", "shop", "Orders", "chrome", List.of("Orders"), RunStatus.PASSED,
                "2026-12-06T10:00:00Z", "2026-12-06T10:00:09Z", "", Said.NOTHING,
                List.of(new TestResult("OrderTea", "step02", "2. Order tea", TestOutcome.PASSED, 812, null, null)), List.of("a line"));
        workspace.writeRun(run);
        assertEquals(List.of(run), workspace.runs("shop", 10));
        assertEquals(Optional.of(run), workspace.run("shop", run.id()), "a run read by its id, from its own file");
        assertEquals(Optional.empty(), workspace.run("shop", "20991231-235959-zzzz"));

        workspace.writeTestRecord("shop", "OrderTea", new TestRecord("Order tea", "2026-12-06T10:00:00Z", 2));
        assertEquals(2, workspace.testRecord("shop", "OrderTea").orElseThrow().checks());
        workspace.writeSuite("shop", new TestSuite("Orders", "Every order", List.of("OrderTea")));
        assertTrue(workspace.suiteNames("shop").contains("Orders"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void keepsWhyARunEndedAsASentenceSaidInThePagesLanguageAndReadsAnOlderRecordsWordsAsTheyAre(@TempDir Path folder) throws Exception {
        Workspace workspace = new Workspace(folder);
        RunRecord skipped = new RunRecord("20261206-100000-ab12", "shop", "Orders", "chrome", List.of("Orders"), RunStatus.SKIPPED,
                "2026-12-06T10:00:00Z", "2026-12-06T10:00:09Z", "", Said.of("runs.someSkipped", 1, 3), List.of(), List.of());
        workspace.writeRun(skipped);
        Said kept = workspace.run("shop", skipped.id()).orElseThrow().error();
        assertEquals("1 des 3 tests n’ont pas tourné : une exécution ne réussit que si chacun de ses tests a réussi.", kept.in(Locale.FRENCH));

        // a record JTests 1.6.0 wrote: its English words, no sentence
        Path record = folder.resolve("sites/shop/runs/" + skipped.id() + ".json");
        Map<String, Object> older = new LinkedHashMap<>((Map<String, Object>) Json.parse(Files.readString(record)));
        older.remove("errorSaid");
        older.put("error", "Ein Test lief nicht.");
        Files.writeString(record, Json.write(older));
        assertEquals("Ein Test lief nicht.", workspace.run("shop", skipped.id()).orElseThrow().error().in(Locale.FRENCH),
                "the words of a record without its sentence, as they are");
    }
}
