package org.jtools.jtests.browser;

/*-
 * #%L
 * JTests browser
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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.guide.GuideSession;
import org.jtools.jtests.core.port.GuidedBrowser;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.ModelRequest;
import org.jtools.jtests.core.prompt.PagePrompt;
import org.jtools.jtests.core.script.GuidedTest;
import org.jtools.jtests.core.script.JavaNames;
import org.jtools.jtests.core.step.GuideStep;
import org.jtools.jtests.core.step.PlanStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A whole guide in a real (headless) Chromium, on the fixture application, a scripted model answering: the login,
 * steps that cross pages, the refusals the model is told of, the test class written — which compiles —, a saved plan's
 * demo, and the page read as a screenshot or as its DOM.
 */
class GuideInBrowserTest {

    /** A model that answers what the test scripted, in order, and keeps what it was asked. */
    static final class ScriptedModel implements LanguageModel {
        final Deque<String> answers = new ArrayDeque<>();
        final List<ModelRequest> asked = new ArrayList<>();

        @Override
        public String answer(ModelRequest request) {
            asked.add(request);
            return answers.isEmpty() ? "{\"action\":\"done\",\"summary\":\"nothing more\"}" : answers.removeFirst();
        }

        @Override
        public String describe() { return "scripted"; }
    }

    private FixtureApplication application;
    private final ScriptedModel model = new ScriptedModel();
    private GuideSession jtests;

    @BeforeEach
    void open() throws Exception {
        application = new FixtureApplication();
        jtests = new GuideSession(PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true), () -> model);
    }

    @AfterEach
    void close() {
        jtests.close();
        application.close();
    }

    @Test
    void guidesAcrossPagesAndWritesAScriptThatCompiles(@TempDir Path folder) throws Exception {
        GuideSession.State connected = jtests.connect("fixture", application.url("/home").toString(), new Credentials(FixtureApplication.USERNAME, FixtureApplication.PASSWORD));
        assertEquals(GuideSession.Connection.LOGGED_IN, connected.connection(), connected.message());
        assertTrue(connected.testSource().isEmpty(), "no test before a guide starts");

        jtests.startGuide("Order some tea", Credentials.none());
        model.answers.add("{\"action\":\"click\",\"target\":{\"by\":\"role\",\"role\":\"link\",\"name\":\"Order\"},\"caption\":\"Open the orders\"}");
        model.answers.add("Here it is: ```json\n{\"action\":\"click\",\"target\":{\"by\":\"role\",\"role\":\"link\",\"name\":\"Orders\"},\"caption\":\"Open the orders\"}\n```");
        GuideSession.State first = jtests.proposeNext();
        assertEquals(StepAction.CLICK, first.proposal().action());
        assertTrue(model.asked.get(1).question().contains("finds 0 elements"), "the model is told why its first answer was refused");
        jtests.performProposal();
        jtests.skipExpected();   // straight on to the next action

        model.answers.add("{\"action\":\"navigate\",\"value\":\"https://elsewhere.example/\",\"caption\":\"Leave\"}");
        model.answers.add("{\"action\":\"fill\",\"target\":{\"by\":\"label\",\"text\":\"Product\"},\"value\":\"Tea\",\"caption\":\"Name the product\"}");
        jtests.proposeNext();
        assertTrue(model.asked.getLast().question().contains("is elsewhere"), "a URL of another site is refused");
        jtests.performProposal();
        jtests.skipExpected();   // straight on to the next action

        model.answers.add("{\"action\":\"click\",\"target\":{\"by\":\"role\",\"role\":\"button\",\"name\":\"Save\"},\"caption\":\"Save the order\"}");
        jtests.proposeNext();
        jtests.performProposal();
        jtests.skipExpected();   // straight on to the next action
        model.answers.add("{\"action\":\"done\",\"summary\":\"The order is saved.\"}");
        GuideSession.State done = jtests.proposeNext();
        assertEquals("The order is saved.", done.finished());
        assertNull(done.proposal());
        assertEquals(3, done.steps().size());
        assertTrue(model.asked.getLast().question().contains("Order saved: Tea"), "the model saw the page the steps led to");

        for (ModelRequest request : model.asked) {
            assertFalse(request.question().contains(FixtureApplication.PASSWORD), "no password in a prompt");
            assertFalse(request.question().contains(FixtureApplication.USERNAME), "no username in a prompt: the page's greeting is scrubbed");
        }
        assertFalse(done.testSource().contains(FixtureApplication.PASSWORD));
        assertFalse(done.testSource().contains(FixtureApplication.USERNAME));
        assertTrue(done.testSource().contains("page.locator(\"#username\").first().fill(System.getenv(\"JTESTS_USERNAME\"));"), done.testSource());
        assertCompiles(done.testSource(), JavaNames.fromWords("Order some tea"), folder);
    }

    @Test
    void replaysTheGuide() throws Exception {
        jtests.connect("fixture", application.url("/home").toString(), new Credentials(FixtureApplication.USERNAME, FixtureApplication.PASSWORD));
        jtests.startGuide("Open the orders", Credentials.none());
        model.answers.add("{\"action\":\"click\",\"target\":{\"by\":\"text\",\"text\":\"Orders\"},\"caption\":\"Open the orders\"}");
        jtests.proposeNext();
        jtests.performProposal();
        jtests.skipExpected();   // straight on to the next action
        GuideSession.State replayed = jtests.replay(java.time.Duration.ofMillis(10));
        assertEquals("Replayed 1 step.", replayed.message());
    }

    @Test
    void replaysASecondGuideFromWhereItStarted() throws Exception {
        jtests.connect("fixture", application.url("/home").toString(), new Credentials(FixtureApplication.USERNAME, FixtureApplication.PASSWORD));
        jtests.startGuide("Open the orders", Credentials.none());
        model.answers.add("{\"action\":\"click\",\"target\":{\"by\":\"text\",\"text\":\"Orders\"},\"caption\":\"Open the orders\"}");
        jtests.proposeNext();
        jtests.performProposal();
        jtests.skipExpected();   // straight on to the next action

        jtests.startGuide("Order tea", Credentials.none());
        model.answers.add("{\"action\":\"fill\",\"target\":{\"by\":\"label\",\"text\":\"Product\"},\"value\":\"Tea\",\"caption\":\"Name it\"}");
        jtests.proposeNext();
        jtests.performProposal();
        jtests.skipExpected();   // straight on to the next action
        model.answers.add("{\"action\":\"click\",\"target\":{\"by\":\"role\",\"role\":\"button\",\"name\":\"Save\"},\"caption\":\"Save\"}");
        jtests.proposeNext();
        GuideSession.State second = jtests.performProposal();
        assertTrue(second.testSource().contains("page.navigate(\"" + application.url("/orders") + "\");"), second.testSource());

        // logged in still: the replay finds no login form, must not take the search box for one, and goes back to /orders
        GuideSession.State replayed = jtests.replay(java.time.Duration.ZERO);
        assertEquals("Replayed 2 steps.", replayed.message());
        assertTrue(jtests.readDom().asText().contains("Order saved: Tea"));
    }

    @Test
    void findsAnElementNamedAfterTheUser() {
        jtests.connect("fixture", application.url("/home").toString(), new Credentials(FixtureApplication.USERNAME, FixtureApplication.PASSWORD));
        jtests.startGuide("See my profile", Credentials.none());
        model.answers.add("{\"action\":\"click\",\"target\":{\"by\":\"role\",\"role\":\"link\",\"name\":\"Profile of {{username}}\"},\"caption\":\"Open your profile\"}");
        GuideSession.State proposed = jtests.proposeNext();
        assertNotNull(proposed.proposal(), "the link is found by the name the page shows, the user's");
        GuideSession.State done = jtests.performProposal();
        assertTrue(done.testSource().contains("setName(\"Profile of \" + System.getenv(\"JTESTS_USERNAME\"))"), done.testSource());
        assertFalse(done.testSource().contains(FixtureApplication.USERNAME));
    }

    @Test
    void logsInAtTheGuidesStartWhenTheSiteWasOpenedWithoutItsLogin() {
        GuideSession.State opened = jtests.connect("fixture", application.url("/home").toString(), Credentials.none());
        assertEquals(GuideSession.Connection.LOGGED_IN, opened.connection(), "opened as it is: " + opened.message());
        assertThrows(JTestsException.class, () -> jtests.startGuide("Open the orders", Credentials.none()), "the page asks for a login");

        GuideSession.State started = jtests.startGuide("Open the orders", new Credentials(FixtureApplication.USERNAME, FixtureApplication.PASSWORD));
        assertEquals("Logged in: the login is step 1 of the test.", started.message());
        assertTrue(started.login().addedForThisGuide());
        assertEquals(2, started.firstStepNumber());
        model.answers.add("{\"action\":\"click\",\"target\":{\"by\":\"text\",\"text\":\"Orders\"},\"caption\":\"Open the orders\"}");
        jtests.proposeNext();
        String test = jtests.performProposal().testSource();
        assertTrue(test.contains("System.getenv(\"JTESTS_USERNAME\")") && test.contains("System.getenv(\"JTESTS_PASSWORD\")"), test);
        assertFalse(test.contains(FixtureApplication.PASSWORD));
    }

    @Test
    void showsASavedPlanStepByStep() {
        GuideStep fillUser = new GuideStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#username"), GuideStep.USERNAME, "Type your username.");
        GuidedTest plan = new GuidedTest("OrderTea", "Order tea", application.url("/home"), null, List.of(fillUser), false, null, List.of(
                new PlanStep(new GuideStep(StepAction.CLICK, Target.of(Target.Kind.TEXT, "Orders"), null, "Open the orders"),
                        new GuideStep(StepAction.EXPECT_VISIBLE, Target.of(Target.Kind.LABEL, "Product"), null, "The order form is shown")),
                PlanStep.of(new GuideStep(StepAction.FILL, Target.of(Target.Kind.LABEL, "Product"), "Tea", "Name the product")),
                new PlanStep(new GuideStep(StepAction.CLICK, Target.role("button", "Save"), null, "Save it"),
                        new GuideStep(StepAction.EXPECT_TEXT, Target.of(Target.Kind.CSS, "[role=status]"), "Order saved: Tea", "It is saved"))));
        assertThrows(JTestsException.class, () -> jtests.startDemo("fixture", plan, Credentials.none()), "it logs in: its login first");

        GuideSession.State started = jtests.startDemo("fixture", plan, new Credentials(FixtureApplication.USERNAME, FixtureApplication.PASSWORD));
        assertEquals(GuideSession.Connection.LOGGED_IN, started.connection(), started.message());
        assertEquals(2, started.demo().currentNumber(), "logged in, step 1: step 2 is shown");
        assertEquals(3, jtests.demoNext().demo().currentNumber());
        assertEquals(4, jtests.demoNext().demo().currentNumber());
        GuideSession.State over = jtests.demoNext();
        assertTrue(over.demo().over());
        assertNull(over.demo().failure(), "every step done, every expected result held");
        assertEquals("The demo is over: every step was done.", over.message());
    }

    @Test
    void leavesAWrongLoginToTheUser() {
        GuideSession.State state = jtests.connect("fixture", application.url("/home").toString(), new Credentials(FixtureApplication.USERNAME, "wrong"));
        assertEquals(GuideSession.Connection.LOGIN_BY_HAND, state.connection());
        assertTrue(state.message().contains("check the credentials"), state.message());
        assertThrows(JTestsException.class, () -> jtests.startGuide("anything", Credentials.none()));
    }

    @Test
    void hasTheModelAnalyseAScreenshot() {
        jtests.connect("fixture", application.url("/home").toString(), new Credentials(FixtureApplication.USERNAME, FixtureApplication.PASSWORD));
        model.answers.add("A home page greeting " + FixtureApplication.USERNAME + ", with links to Orders and Help.");
        String analysis = jtests.analysePage("", PagePrompt.View.SCREENSHOT);
        ModelRequest asked = model.asked.getLast();
        assertNotNull(asked.screenshotPng());
        assertEquals((byte) 0x89, asked.screenshotPng()[0], "a PNG");
        assertEquals('P', asked.screenshotPng()[1]);
        assertFalse(analysis.contains(FixtureApplication.USERNAME), "the answer is scrubbed too");
    }

    @Test
    void readsTheDomWithTheValuesTypedButNoPassword() {
        jtests.connect("fixture", application.url("/home").toString(), new Credentials(FixtureApplication.USERNAME, FixtureApplication.PASSWORD));
        jtests.startGuide("Name a product", Credentials.none());
        model.answers.add("{\"action\":\"click\",\"target\":{\"by\":\"text\",\"text\":\"Orders\"},\"caption\":\"Open the orders\"}");
        jtests.proposeNext();
        jtests.performProposal();
        jtests.skipExpected();   // straight on to the next action
        model.answers.add("{\"action\":\"fill\",\"target\":{\"by\":\"label\",\"text\":\"Product\"},\"value\":\"Green tea\",\"caption\":\"Name it\"}");
        jtests.proposeNext();
        jtests.performProposal();
        jtests.skipExpected();   // straight on to the next action
        GuidedBrowser.PageDom dom = jtests.readDom();
        assertEquals(1, dom.frames().size());
        String html = dom.frames().getFirst().html();
        assertTrue(html.contains("value=\"Green tea\""), "the value typed is in the DOM read: " + html);
        assertFalse(html.contains(StepHighlighter.OVERLAY_ID), "the guide's overlay is not");
        assertFalse(html.contains("<script"));

        model.answers.add("An orders form.");
        jtests.analysePage("What is on this form?", PagePrompt.View.DOM);
        ModelRequest asked = model.asked.getLast();
        assertNull(asked.screenshotPng());
        assertTrue(asked.question().contains("Green tea") && asked.question().contains("What is on this form?"));
    }

    @Test
    void neverReadsAPasswordFromTheDom() {
        jtests.connect("fixture", application.url("/home").toString(), new Credentials(FixtureApplication.USERNAME, "wrong"));
        String html = jtests.readDom().asText();
        assertTrue(html.contains("type=\"password\""), html);
        assertFalse(html.contains("wrong"), "the password typed is not read");
    }

    /** The test class as a person would compile it: against Playwright and JUnit, the classpath of these tests. */
    private static void assertCompiles(String script, String className, Path folder) throws Exception {
        Path source = folder.resolve(className + ".java");
        Files.writeString(source, script);
        JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
        ByteArrayOutputStream errors = new ByteArrayOutputStream();
        int status = javac.run(null, null, errors, "-cp", System.getProperty("java.class.path"),
                "-d", folder.toString(), "-proc:none", source.toString());
        assertEquals(0, status, errors + "\n" + script);
        assertTrue(new File(folder.toFile(), className + ".class").exists());
    }
}
