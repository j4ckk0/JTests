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
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedDeque;

import org.jtools.jtests.browser.FixtureApplication;
import org.jtools.jtests.browser.PlaywrightBrowser;
import org.jtools.jtests.browser.PlaywrightInstallation;
import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.JTests;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.build.BuildState;
import org.jtools.jtests.core.build.ChatEntry;
import org.jtools.jtests.core.build.Connection;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.ModelRequest;
import org.jtools.jtests.core.port.ModelSettings;
import org.jtools.jtests.core.port.ModelSettingsStore;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.script.TestEnvironment;
import org.jtools.jtests.core.step.BrowserStep;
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

/**
 * From the chat to a run, as the page drives it: the site opened with its login, a guide whose checks are verified
 * live — a wrong one refused and not recorded —, the guide saved as a test, the test run with its assertion. And a
 * site without a login, whose tests that need none still run; a class without a test, whose run must not read "passed".
 */
class ChatToRunTest {

    /** A model that answers what the test scripted, in order: asked on the builder's thread, scripted on the test's. */
    static final class ScriptedModel implements LanguageModel {
        final Deque<String> answers = new ConcurrentLinkedDeque<>();

        @Override
        public String answer(ModelRequest request) {
            return answers.isEmpty() ? "{\"action\":\"done\",\"summary\":\"nothing more\"}" : answers.removeFirst();
        }

        @Override
        public String describe() { return "scripted"; }
    }

    private static Map<String, String> environment() {
        try {
            return PlaywrightInstallation.find().environment();
        } catch (Exception missing) {
            throw new IllegalStateException(missing);
        }
    }

    /** The chat's state once the builder has done what the last message asked, in a real browser: up to a minute. */
    private static BuildState awaitBuilt(JTests jtests) throws InterruptedException {
        for (int i = 0; i < 600 && jtests.state().working(); i++) Thread.sleep(100);
        BuildState state = jtests.state();
        assertFalse(state.working(), "the builder still works: " + said(state));
        return state;
    }

    /** What the chat said, to explain a failure. */
    private static String said(BuildState state) {
        return state.chat().stream().map(ChatEntry::text).toList().toString();
    }

    private static RunRecord awaitEnd(Workbench workbench, String siteId, TestRun run) throws InterruptedException {
        for (int i = 0; i < 600 && run.status() == RunStatus.RUNNING; i++) Thread.sleep(100);
        Thread.sleep(300);   // the run's file is written once it has ended
        return workbench.runs().find(siteId, run.id());
    }

    @Test
    void savesTheChatsGuideWithItsChecksAndRunsIt(@TempDir Path folder) throws Exception {
        ScriptedModel model = new ScriptedModel();
        try (FixtureApplication application = new FixtureApplication()) {
            Workbench workbench = new Workbench(new Workspace(folder), new JUnitTestExecutor(), ChatToRunTest::environment);
            JTests jtests = new JTests(PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true), settings -> model,
                    ModelSettingsStore.inMemory(), workbench);
            try {
                jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "scripted", ""));
                Site site = workbench.sites().save("", "Fixture", application.url("/home").toString());
                workbench.sites().setLogin(site.id(), FixtureApplication.USERNAME, FixtureApplication.PASSWORD);
                jtests.createTest(site.id(), "OrderTea");

                // a message per step; the model's "done" when asked for an expected result is refused, so the first
                // step is kept without one, and the second with the check of its field JTests writes itself
                model.answers.add("{\"action\":\"click\",\"target\":{\"by\":\"text\",\"text\":\"Orders\"},\"caption\":\"Open the orders\"}");
                jtests.chat("Open the orders");
                BuildState opened = awaitBuilt(jtests);
                assertEquals(Connection.LOGGED_IN, opened.connection(), opened.message());
                assertEquals(1, opened.steps().size(), said(opened));
                model.answers.add("{\"action\":\"fill\",\"target\":{\"by\":\"label\",\"text\":\"Product\"},\"value\":\"Tea\",\"caption\":\"Name it\"}");
                jtests.chat("Name the product Tea");
                BuildState named = awaitBuilt(jtests);
                assertEquals(2, named.steps().size());
                assertTrue(said(named).contains("The model found no check for step 4, so JTests wrote one: Check the field holds “Tea”."), said(named));

                // the save's expected result: one that does not hold goes back to the model, which proposes another
                model.answers.add("{\"action\":\"click\",\"target\":{\"by\":\"role\",\"role\":\"button\",\"name\":\"Save\"},\"caption\":\"Save it\"}");
                model.answers.add("{\"action\":\"expect_text\",\"target\":{\"by\":\"css\",\"text\":\"[role=status]\"},\"value\":\"Order saved: Coffee\",\"caption\":\"Saved?\"}");
                model.answers.add("{\"action\":\"expect_text\",\"target\":{\"by\":\"css\",\"text\":\"[role=status]\"},\"value\":\"Order saved: Tea\",\"caption\":\"It is saved\"}");
                jtests.chat("Save it");
                BuildState checked = awaitBuilt(jtests);
                assertTrue(said(checked).contains("That expected result does not hold on the page: another is asked for."), said(checked));
                assertEquals(3, checked.steps().size(), said(checked));
                assertEquals(2, checked.checks());
                assertEquals("It is saved", checked.steps().getLast().expected().caption(), "the save's expected result, not the wrong one");

                // every step kept is saved at once: the test is there, its check with it
                SavedTest saved = workbench.library().tests(site.id()).getFirst();
                assertEquals(2, saved.checks());
                assertTrue(jtests.lastRun().isEmpty(), "not run yet");
                assertTrue(workbench.library().source(site.id(), "OrderTea").contains("containsText(\"Order saved: Tea\")"));
                assertTrue(workbench.library().source(site.id(), "OrderTea").contains("hasValue(\"Tea\")"));
                assertFalse(workbench.library().source(site.id(), "OrderTea").contains("Order saved: Coffee"), "the wrong check is not recorded");
                RunRecord run = awaitEnd(workbench, site.id(), workbench.runs().start(site.id(), List.of("OrderTea"), null, false));
                assertEquals(RunStatus.PASSED, run.status(), String.valueOf(run));
                assertEquals(run.id(), jtests.lastRun().orElseThrow().id(), "the run of the test as it is");
            } finally {
                jtests.close();
            }
        }
    }

    @Test
    void runsTheChecksOfAFieldAsBuildTriedThem(@TempDir Path folder) throws Exception {
        // a list whose options' values are not what it shows
        byte[] page = """
                <!DOCTYPE html><title>Fields</title><label for="name">Name</label><input id="name">
                <label for="kind">Kind</label><select id="kind"><option value="1">cat</option><option value="2">hamster</option></select>
                <label for="box">Box</label><input id="box" type="checkbox"><label for="on">On</label><input id="on" type="checkbox" checked>
                """.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        com.sun.net.httpserver.HttpServer server = com.sun.net.httpserver.HttpServer.create(
                new java.net.InetSocketAddress(java.net.InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(200, page.length);
            exchange.getResponseBody().write(page);
            exchange.close();
        });
        server.start();
        try {
            java.net.URI address = java.net.URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/");
            Workbench workbench = new Workbench(new Workspace(folder), new JUnitTestExecutor(), ChatToRunTest::environment);
            Site site = workbench.sites().save("", "Fields", address.toString());
            List<PlanStep> steps = List.of(checked(StepAction.FILL, "Name", "Davis", StepAction.EXPECT_VALUE, "Davis"),
                    checked(StepAction.SELECT, "Kind", "hamster", StepAction.EXPECT_SELECTED, "hamster"),
                    checked(StepAction.TICK, "Box", null, StepAction.EXPECT_TICKED, null), checked(StepAction.UNTICK, "On", null, StepAction.EXPECT_UNTICKED, null));
            workbench.library().save(site.id(), new TestPlan("FieldsHold", "Fill the fields", address, null, List.of(), false, null, steps));
            workbench.library().save(site.id(), new TestPlan("AnotherIsChosen", "Choose", address, null, List.of(), false, null,
                    List.of(checked(StepAction.SELECT, "Kind", "hamster", StepAction.EXPECT_SELECTED, "cat"))));
            RunRecord holds = awaitEnd(workbench, site.id(), workbench.runs().start(site.id(), List.of("FieldsHold"), null, false));
            assertEquals(RunStatus.PASSED, holds.status(), String.valueOf(holds));
            RunRecord another = awaitEnd(workbench, site.id(), workbench.runs().start(site.id(), List.of("AnotherIsChosen"), null, false));
            assertEquals(RunStatus.FAILED, another.status(), "the list shows both, one is chosen: " + another);
        } finally {
            server.stop(0);
        }
    }

    private static PlanStep checked(StepAction action, String label, String value, StepAction check, String expected) {
        Target field = Target.of(Target.Kind.LABEL, label);
        return new PlanStep(new BrowserStep(action, field, value, "Do it"), new BrowserStep(check, field, expected, "It is done"));
    }

    @Test
    void runsASitesTestsWithoutALoginWhenTheyNeedNone(@TempDir Path folder) throws Exception {
        try (FixtureApplication application = new FixtureApplication()) {
            Workbench workbench = new Workbench(new Workspace(folder), new JUnitTestExecutor(), ChatToRunTest::environment);
            Site site = workbench.sites().save("", "Public", application.url("/home").toString());
            workbench.library().save(site.id(), TestPlan.ofActions("SignInIsOffered", "The sign-in is offered",
                    application.url("/home"), List.of(), false, null,
                    List.of(new BrowserStep(StepAction.EXPECT_VISIBLE, Target.role("heading", "Sign in"), null, "A sign-in"))));
            assertTrue(!TestEnvironment.readsLogin(workbench.library().source(site.id(), "SignInIsOffered")));
            RunRecord run = awaitEnd(workbench, site.id(), workbench.runs().start(site.id(), List.of("SignInIsOffered"), null, false));
            assertEquals(RunStatus.PASSED, run.status(), String.valueOf(run));

            Files.writeString(folder.resolve("sites/public/java/NotATest.java"), "class NotATest { }\n");
            RunRecord nothing = awaitEnd(workbench, site.id(), workbench.runs().start(site.id(), List.of("NotATest"), null, false));
            assertEquals(RunStatus.ERROR, nothing.status(), "a run where no test ran is not a pass");
            assertFalse(nothing.error().isEmpty());
        }
    }
}
