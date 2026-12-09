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
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;

import org.jtools.jtests.browser.FixtureApplication;
import org.jtools.jtests.browser.PlaywrightBrowser;
import org.jtools.jtests.browser.PlaywrightInstallation;
import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.JTests;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.guide.GuideSession;
import org.jtools.jtests.core.guide.GuideState;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.ModelRequest;
import org.jtools.jtests.core.port.ModelSettings;
import org.jtools.jtests.core.port.ModelSettingsStore;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.script.TestEnvironment;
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

/**
 * From the chat to a run, as the page drives it: the site opened with its login, a guide whose checks are verified
 * live — a wrong one refused and not recorded —, the guide saved as a test, the test run with its assertion. And a
 * site without a login, whose tests that need none still run; a class without a test, whose run must not read "passed".
 */
class ChatToRunTest {

    /** A model that answers what the test scripted, in order. */
    static final class ScriptedModel implements LanguageModel {
        final Deque<String> answers = new ArrayDeque<>();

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
                jtests.useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "scripted", ""));
                Site site = workbench.sites().save("", "Fixture", application.url("/home").toString());
                workbench.sites().setLogin(site.id(), FixtureApplication.USERNAME, FixtureApplication.PASSWORD);
                assertEquals(GuideSession.Connection.LOGGED_IN, jtests.newTest(site.id(), "OrderTea", "Order tea").connection());

                GuideSession guide = jtests.guide();
                model.answers.add("{\"action\":\"click\",\"target\":{\"by\":\"text\",\"text\":\"Orders\"},\"caption\":\"Open the orders\"}");
                guide.proposeNext();
                jtests.keep();
                jtests.skipExpected();
                model.answers.add("{\"action\":\"fill\",\"target\":{\"by\":\"label\",\"text\":\"Product\"},\"value\":\"Tea\",\"caption\":\"Name it\"}");
                guide.proposeNext();
                jtests.keep();
                jtests.skipExpected();
                model.answers.add("{\"action\":\"click\",\"target\":{\"by\":\"role\",\"role\":\"button\",\"name\":\"Save\"},\"caption\":\"Save it\"}");
                guide.proposeNext();
                jtests.keep();

                // the save's expected result: one that does not hold goes back to the model, which proposes another
                model.answers.add("{\"action\":\"expect_text\",\"target\":{\"by\":\"css\",\"text\":\"[role=status]\"},\"value\":\"Order saved: Coffee\",\"caption\":\"Saved?\"}");
                assertTrue(guide.proposeNext().proposal().action().isCheck());
                GuideState wrong = jtests.keep();
                assertTrue(wrong.expecting() && wrong.message().contains("does not hold"), wrong.message());
                assertEquals(null, wrong.steps().getLast().expected(), "the wrong check is not recorded");

                model.answers.add("{\"action\":\"expect_text\",\"target\":{\"by\":\"css\",\"text\":\"[role=status]\"},\"value\":\"Order saved: Tea\",\"caption\":\"It is saved\"}");
                guide.proposeNext();
                GuideState checked = jtests.keep();
                assertEquals(1, checked.checks());
                assertEquals("It is saved", checked.steps().getLast().expected().caption(), "the save's expected result");

                // every step kept is saved at once: the test is there, its check with it
                SavedTest saved = workbench.library().tests(site.id()).getFirst();
                assertEquals(1, saved.checks());
                assertTrue(jtests.lastRun().isEmpty(), "not run yet");
                assertTrue(workbench.library().source(site.id(), "OrderTea").contains("containsText(\"Order saved: Tea\")"));
                RunRecord run = awaitEnd(workbench, site.id(), workbench.runs().start(site.id(), List.of("OrderTea"), null, false));
                assertEquals(RunStatus.PASSED, run.status(), String.valueOf(run));
                assertEquals(run.id(), jtests.lastRun().orElseThrow().id(), "the run of the test as it is");
            } finally {
                jtests.close();
            }
        }
    }

    @Test
    void runsASitesTestsWithoutALoginWhenTheyNeedNone(@TempDir Path folder) throws Exception {
        try (FixtureApplication application = new FixtureApplication()) {
            Workbench workbench = new Workbench(new Workspace(folder), new JUnitTestExecutor(), ChatToRunTest::environment);
            Site site = workbench.sites().save("", "Public", application.url("/home").toString());
            workbench.library().saveTest(site.id(), TestPlan.ofActions("SignInIsOffered", "The sign-in is offered",
                    application.url("/home"), List.of(), false, null,
                    List.of(new GuideStep(StepAction.EXPECT_VISIBLE, Target.role("heading", "Sign in"), null, "A sign-in"))));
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
