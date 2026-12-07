package org.jtools.jtests.core.guide;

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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.port.GuidedBrowser;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.ModelRequest;
import org.jtools.jtests.core.prompt.PagePrompt;
import org.jtools.jtests.core.script.GuidedTest;
import org.jtools.jtests.core.step.GuideStep;
import org.jtools.jtests.core.step.PlanStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.Test;

/** The chat's rules with a browser and a model of the test's own: no Chromium, no model server. */
class GuideSessionTest {

    /** A browser that answers at once, one link on its page, and counts what it is asked. */
    static class FakeBrowser implements GuidedBrowser {
        final AtomicInteger clears = new AtomicInteger(), highlights = new AtomicInteger();
        final List<GuideStep> performed = new java.util.concurrent.CopyOnWriteArrayList<>();
        volatile boolean closed;
        /** Whether the page shows a login form, until a login is done. */
        volatile boolean loginForm;

        @Override
        public Login open(URI url, Credentials credentials) { return new Login(true, List.of(), "Logged in."); }

        @Override
        public PageSnapshot snapshot() { return new PageSnapshot("https://app.example/home", "Home", "- link \"Orders\""); }

        @Override
        public boolean asksForLogin() { return loginForm; }

        @Override
        public Login logIn(Credentials credentials) {
            loginForm = false;
            return new Login(true, List.of(new GuideStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#user"), GuideStep.USERNAME, "Type your username."),
                    new GuideStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#password"), GuideStep.PASSWORD, "Type your password.")), "Logged in.");
        }

        @Override
        public PageDom dom() { return new PageDom("https://app.example/home", List.of()); }

        @Override
        public byte[] screenshot() { return new byte[] {1}; }

        @Override
        public int count(Target target) { return 1; }

        @Override
        public void highlight(GuideStep step, int number) { highlights.incrementAndGet(); }

        @Override
        public void clearHighlight() { clears.incrementAndGet(); }

        /** A check of a text "absent" does not hold, as on a page that does not show it. */
        @Override
        public void perform(GuideStep step) throws BrowserException {
            if ("absent".equals(step.value())) throw new BrowserException("The check does not hold: no such text.");
            performed.add(step);
        }

        @Override
        public void close() { closed = true; }
    }

    private static final String CLICK_ORDERS = "{\"action\":\"click\",\"target\":{\"by\":\"text\",\"text\":\"Orders\"},\"caption\":\"Open\"}";

    private static final String EXPECT_ORDERS = "{\"action\":\"expect_visible\",\"target\":{\"by\":\"text\",\"text\":\"Orders\"},\"caption\":\"The orders are shown\"}";
    private static final String EXPECT_ABSENT = "{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"Orders\"},\"value\":\"absent\",\"caption\":\"Absent\"}";

    /** A model that answers these, in order, then "done". */
    private static LanguageModel scripted(String... answers) {
        Deque<String> left = new ArrayDeque<>(List.of(answers));
        return new LanguageModel() {
            @Override
            public String answer(ModelRequest request) { return left.isEmpty() ? "{\"action\":\"done\",\"summary\":\"done\"}" : left.removeFirst(); }

            @Override
            public String describe() { return "scripted"; }
        };
    }

    private static LanguageModel answering(String answer) {
        return new LanguageModel() {
            @Override
            public String answer(ModelRequest request) { return answer; }

            @Override
            public String describe() { return "fake"; }
        };
    }

    @Test
    void forgetsTheSiteWhenItCannotBeOpened() {
        GuideSession guide = new GuideSession(() -> { throw new GuidedBrowser.BrowserException("no browser"); }, () -> answering(CLICK_ORDERS));
        assertThrows(JTestsException.class, () -> guide.connect("shop", "https://app.example/", Credentials.none()));
        assertEquals(GuideSession.Connection.DISCONNECTED, guide.state().connection());
        assertEquals("", guide.state().siteId());
    }

    @Test
    void logsInFirstWhenThePageAsksForItAndOpensTheTestWithTheLogin() {
        FakeBrowser browser = new FakeBrowser();
        GuideSession guide = new GuideSession(() -> browser, () -> answering(CLICK_ORDERS));
        guide.connect("shop", "https://app.example/home", Credentials.none());   // opened before its login was given
        browser.loginForm = true;

        JTestsException noLogin = assertThrows(JTestsException.class, () -> guide.startGuide("Open the orders", Credentials.none()));
        assertTrue(noLogin.getMessage().startsWith("Missing step: the login."), noLogin.getMessage());

        GuideSession.State started = guide.startGuide("Open the orders", new Credentials("alice", "pw-1"));
        assertTrue(started.login().addedForThisGuide(), "the chat says the login was missing, and added");
        assertEquals(2, started.login().steps().size());
        assertEquals(2, started.firstStepNumber(), "the login is step 1, the request's steps follow");
        assertEquals("Logged in: the login is step 1 of the test.", started.message());
        guide.proposeNext();
        GuideSession.State done = guide.performProposal();
        String test = done.testSource();
        assertTrue(test.indexOf("@DisplayName(\"1. Log in\")") < test.indexOf("@DisplayName(\"2. Open\")"), "the login comes first: " + test);
        assertFalse(guide.startGuide("Open the help", Credentials.none()).login().addedForThisGuide(), "a next guide finds it there");
        assertFalse(test.contains("pw-1") || test.contains("alice"), "never the login itself");
    }

    @Test
    void attachesToAnActionTheExpectedResultThatHolds() {
        FakeBrowser browser = new FakeBrowser();
        LanguageModel model = scripted(CLICK_ORDERS, CLICK_ORDERS, EXPECT_ABSENT, EXPECT_ORDERS, CLICK_ORDERS);
        GuideSession guide = new GuideSession(() -> browser, () -> model);
        guide.connect("shop", "https://app.example/home", Credentials.none());
        guide.startGuide("Open the orders", Credentials.none());
        guide.proposeNext();
        assertTrue(guide.performProposal().expecting(), "an action waits for its expected result");

        // a click is not a check: refused, the model asked again; its check does not hold: told, and asked again
        GuideSession.State offered = guide.proposeNext();
        assertEquals(StepAction.EXPECT_TEXT, offered.proposal().action());
        GuideSession.State failed = guide.performProposal();
        assertTrue(failed.expecting() && failed.proposal() == null, failed.message());
        assertTrue(failed.message().contains("does not hold"), failed.message());
        guide.proposeNext();
        GuideSession.State held = guide.performProposal();
        assertFalse(held.expecting());
        assertEquals(StepAction.EXPECT_VISIBLE, held.steps().getFirst().expected().action(), "the check joins its step");
        assertEquals(1, held.checks());
        assertTrue(held.testSource().contains("// expected: The orders are shown"), held.testSource());
        assertEquals(StepAction.CLICK, guide.proposeNext().proposal().action(), "then the next step");
    }

    @Test
    void neverHangsOnAnExpectedResult() {
        FakeBrowser browser = new FakeBrowser();
        GuideSession guide = new GuideSession(() -> browser, () -> answering(CLICK_ORDERS));
        guide.connect("shop", "https://app.example/home", Credentials.none());
        guide.startGuide("Open the orders", Credentials.none());
        guide.proposeNext();
        guide.performProposal();
        // a model that never answers a check: the step goes on without an expected result
        GuideSession.State without = guide.proposeNext();
        assertFalse(without.expecting());
        assertEquals("No expected result found for step 1: it is kept without one.", without.message());
        assertEquals(StepAction.CLICK, guide.proposeNext().proposal().action());
        guide.performProposal();
        assertFalse(guide.skipExpected().expecting(), "the user may skip it too");
    }

    @Test
    void showsASavedPlanStepByStepAndStopsWhereItsExpectedResultDoesNotHold() {
        FakeBrowser browser = new FakeBrowser();
        GuideSession guide = new GuideSession(() -> browser, () -> answering(CLICK_ORDERS));
        GuideStep open = new GuideStep(StepAction.CLICK, Target.of(Target.Kind.TEXT, "Orders"), null, "Open the orders");
        GuideStep shown = new GuideStep(StepAction.EXPECT_VISIBLE, Target.of(Target.Kind.TEXT, "Orders"), null, "The orders are shown");
        GuideStep absent = new GuideStep(StepAction.EXPECT_TEXT, Target.of(Target.Kind.TEXT, "Orders"), "absent", "Absent");
        GuidedTest plan = new GuidedTest("OpenOrders", "Open the orders", URI.create("https://app.example/home"), null, List.of(), false, null,
                List.of(new PlanStep(open, shown), new PlanStep(open, absent)));

        GuideSession.State started = guide.startDemo("shop", plan, Credentials.none());
        assertEquals(1, started.demo().currentNumber(), "the first step is shown");
        assertTrue(browser.highlights.get() > 0);
        GuideSession.State second = guide.demoNext();
        assertEquals(List.of(open, shown), browser.performed, "the step, then its expected result");
        assertEquals(2, second.demo().currentNumber());
        GuideSession.State stopped = guide.demoNext();
        assertTrue(stopped.demo().over());
        assertTrue(stopped.demo().failure().startsWith("Step 2 was done, but its expected result does not hold"), stopped.demo().failure());
        assertThrows(JTestsException.class, guide::demoNext, "nothing more to do");
        assertEquals(null, guide.stopDemo().demo());
    }

    @Test
    void drawsTheDemosStepAgainAfterAScreenshot() {
        FakeBrowser browser = new FakeBrowser();
        GuideSession guide = new GuideSession(() -> browser, () -> answering("A list of orders."));
        GuideStep open = new GuideStep(StepAction.CLICK, Target.of(Target.Kind.TEXT, "Orders"), null, "Open the orders");
        guide.startDemo("shop", new GuidedTest("OpenOrders", "Open the orders", URI.create("https://app.example/home"), null, List.of(),
                false, null, List.of(PlanStep.of(open))), Credentials.none());
        int highlights = browser.highlights.get();
        guide.analysePage("", PagePrompt.View.SCREENSHOT);
        assertEquals(highlights + 1, browser.highlights.get(), "the step Next does is highlighted again");
    }

    @Test
    void waitsForALoginByHandBeforeTheDemoGoesOn() {
        FakeBrowser browser = new FakeBrowser();
        GuideSession guide = new GuideSession(() -> browser, () -> answering(CLICK_ORDERS));
        GuideStep open = new GuideStep(StepAction.CLICK, Target.of(Target.Kind.TEXT, "Orders"), null, "Open the orders");
        GuidedTest plan = new GuidedTest("OpenOrders", "Open the orders", URI.create("https://app.example/home"), null, List.of(), true, null,
                List.of(PlanStep.of(open)));
        GuideSession.State started = guide.startDemo("shop", plan, Credentials.none());
        assertEquals(GuideSession.Connection.LOGIN_BY_HAND, started.connection(), "its login is the user's, in the window");
        assertThrows(JTestsException.class, guide::demoNext, "not before the login");
        guide.confirmLoggedIn();
        assertEquals(2, guide.demoNext().demo().currentNumber(), "logged in: step 2 shown");
        assertTrue(browser.performed.isEmpty(), "nothing done yet");
        assertTrue(guide.demoNext().demo().over());
        assertEquals(List.of(open), browser.performed);
    }

    @Test
    void clearsTheChatForANewTestAndKeepsTheBrowser() {
        FakeBrowser browser = new FakeBrowser();
        GuideSession guide = new GuideSession(() -> browser, () -> answering(CLICK_ORDERS));
        guide.connect("shop", "https://app.example/home", Credentials.none());
        guide.startGuide("Open the orders", Credentials.none());
        guide.proposeNext();
        guide.performProposal();
        guide.proposeNext();
        int clears = browser.clears.get();

        GuideSession.State reset = guide.resetGuide();
        assertEquals("", reset.request());
        assertEquals(List.of(), reset.steps());
        assertEquals(null, reset.proposal());
        assertEquals("", reset.testSource());
        assertTrue(browser.clears.get() > clears, "the step on offer is no longer highlighted");
        assertEquals(GuideSession.Connection.LOGGED_IN, reset.connection(), "the browser stays, logged in");
        assertFalse(browser.closed);
        guide.startGuide("Open the help", Credentials.none());
        assertEquals("Open the help", guide.state().request());
    }

    @Test
    void keepsTheStepOnOfferHighlightedWhenTheDomIsRead() {
        FakeBrowser browser = new FakeBrowser();
        GuideSession guide = new GuideSession(() -> browser, () -> answering(CLICK_ORDERS));
        guide.connect("shop", "https://app.example/home", Credentials.none());
        guide.startGuide("Open the orders", Credentials.none());
        guide.proposeNext();
        int clears = browser.clears.get();
        guide.readDom();
        assertEquals(clears, browser.clears.get(), "the highlight is not cleared");
    }

    @Test
    void closesTheBrowserWithoutWaitingForTheModel() throws Exception {
        FakeBrowser browser = new FakeBrowser();
        CountDownLatch asked = new CountDownLatch(1), release = new CountDownLatch(1);
        LanguageModel slow = new LanguageModel() {
            @Override
            public String answer(ModelRequest request) {
                asked.countDown();
                try {
                    release.await();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
                return CLICK_ORDERS;
            }

            @Override
            public String describe() { return "slow"; }
        };
        GuideSession guide = new GuideSession(() -> browser, () -> slow);
        guide.connect("shop", "https://app.example/home", Credentials.none());
        guide.startGuide("Open the orders", Credentials.none());
        Thread thinking = Thread.ofVirtual().start(() -> {
            try {
                guide.proposeNext();
            } catch (RuntimeException ignored) {
                // the browser closed under it
            }
        });
        asked.await();
        assertTimeoutPreemptively(Duration.ofSeconds(2), guide::close, "the stop does not wait for the model's answer");
        assertTrue(browser.closed);
        release.countDown();
        thinking.join();
    }

    @Test
    void refusesAReplayPauseBeyondTheLongest() {
        GuideSession guide = new GuideSession(FakeBrowser::new, () -> answering(CLICK_ORDERS));
        assertThrows(JTestsException.class, () -> guide.replay(GuideSession.MAX_REPLAY_PAUSE.plusSeconds(1)));
    }
}
