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
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.step.GuideStep;
import org.jtools.jtests.core.plan.PlanStep;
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
        /** The credentials a page opened for a login by hand was given. */
        volatile Credentials keptForHand;

        @Override
        public Login open(URI url, Credentials credentials) { return new Login(true, List.of(), "Logged in."); }

        @Override
        public void openForLoginByHand(URI url, Credentials credentials) { keptForHand = credentials; }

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
        GuideSession guide = new GuideSession(visible -> { throw new GuidedBrowser.BrowserException("no browser"); }, () -> answering(CLICK_ORDERS));
        assertThrows(JTestsException.class, () -> guide.connect("shop", "https://app.example/", Credentials.none()));
        assertEquals(GuideSession.Connection.DISCONNECTED, guide.state().connection());
        assertEquals("", guide.state().siteId());
    }

    @Test
    void logsInFirstWhenThePageAsksForItAndOpensTheTestWithTheLogin() {
        FakeBrowser browser = new FakeBrowser();
        GuideSession guide = new GuideSession(visible -> browser, () -> answering(CLICK_ORDERS));
        browser.loginForm = true;   // the site's login not given yet

        JTestsException noLogin = assertThrows(JTestsException.class,
                () -> guide.newTest("shop", HOME, "OpenTheOrders", "Open the orders", Credentials.none()));
        assertTrue(noLogin.getMessage().startsWith("Missing step: the login."), noLogin.getMessage());

        GuideState started = guide.newTest("shop", HOME, "OpenTheOrders", "Open the orders", new Credentials("alice", "pw-1"));
        assertTrue(started.login().addedForThisTest(), "the chat says the login was missing, and added");
        assertEquals(2, started.login().steps().size());
        assertEquals(3, started.firstStepNumber(), "opening the site is step 1, the login step 2, the request's steps follow");
        assertEquals("Logged in: the login is step 2 of the test, after opening the site.", started.message());
        guide.proposeNext();
        GuideState done = guide.performProposal();
        String test = done.testSource();
        assertTrue(test.indexOf("@DisplayName(\"2. Log in\")") < test.indexOf("@DisplayName(\"3. Open\")"), "the login comes first: " + test);
        assertFalse(test.contains("pw-1") || test.contains("alice"), "never the login itself");
    }

    private static final String HOME = "https://app.example/home";

    /** The plan worked on, then its demo started. */
    private static GuideState demo(GuideSession guide, TestPlan plan, Credentials login) {
        guide.loadTest("shop", plan);
        return guide.startDemo(login);
    }

    @Test
    void attachesToAnActionTheExpectedResultThatHolds() {
        FakeBrowser browser = new FakeBrowser();
        LanguageModel model = scripted(CLICK_ORDERS, CLICK_ORDERS, EXPECT_ABSENT, EXPECT_ORDERS, CLICK_ORDERS);
        GuideSession guide = new GuideSession(visible -> browser, () -> model);
        guide.newTest("shop", HOME, "OpenTheOrders", "Open the orders", Credentials.none());
        guide.proposeNext();
        assertTrue(guide.performProposal().expecting(), "an action waits for its expected result");

        // a click is not a check: refused, the model asked again; its check does not hold: told, and asked again
        GuideState offered = guide.proposeNext();
        assertEquals(StepAction.EXPECT_TEXT, offered.proposal().action());
        GuideState failed = guide.performProposal();
        assertTrue(failed.expecting() && failed.proposal() == null, failed.message());
        assertTrue(failed.message().contains("does not hold"), failed.message());
        guide.proposeNext();
        GuideState held = guide.performProposal();
        assertFalse(held.expecting());
        assertEquals(StepAction.EXPECT_VISIBLE, held.steps().getFirst().expected().action(), "the check joins its step");
        assertEquals(1, held.checks());
        assertTrue(held.testSource().contains("// expected: The orders are shown"), held.testSource());
        assertEquals(StepAction.CLICK, guide.proposeNext().proposal().action(), "then the next step");
    }

    @Test
    void neverHangsOnAnExpectedResult() {
        FakeBrowser browser = new FakeBrowser();
        GuideSession guide = new GuideSession(visible -> browser, () -> answering(CLICK_ORDERS));
        guide.newTest("shop", HOME, "OpenTheOrders", "Open the orders", Credentials.none());
        guide.proposeNext();
        guide.performProposal();
        // a model that never answers a check: the step goes on without an expected result
        GuideState without = guide.proposeNext();
        assertFalse(without.expecting());
        assertEquals("No expected result found for step 2: it is kept without one.", without.message());
        assertEquals(StepAction.CLICK, guide.proposeNext().proposal().action());
        guide.performProposal();
        assertFalse(guide.skipExpected().expecting(), "the user may skip it too");
    }

    @Test
    void showsASavedPlanStepByStepAndStopsWhereItsExpectedResultDoesNotHold() {
        FakeBrowser browser = new FakeBrowser();
        GuideSession guide = new GuideSession(visible -> browser, () -> answering(CLICK_ORDERS));
        GuideStep open = new GuideStep(StepAction.CLICK, Target.of(Target.Kind.TEXT, "Orders"), null, "Open the orders");
        GuideStep shown = new GuideStep(StepAction.EXPECT_VISIBLE, Target.of(Target.Kind.TEXT, "Orders"), null, "The orders are shown");
        GuideStep absent = new GuideStep(StepAction.EXPECT_TEXT, Target.of(Target.Kind.TEXT, "Orders"), "absent", "Absent");
        TestPlan plan = new TestPlan("OpenOrders", "Open the orders", URI.create("https://app.example/home"), null, List.of(), false, null,
                List.of(new PlanStep(open, shown), new PlanStep(open, absent)));

        GuideState started = demo(guide, plan, Credentials.none());
        assertEquals(1, started.demo().currentNumber(), "the demo starts at opening the site");
        assertTrue(browser.highlights.get() > 0);
        assertEquals(2, guide.demoNext().demo().currentNumber(), "the site opened, the test's first step is shown");
        browser.performed.clear();
        GuideState second = guide.demoNext();
        assertEquals(List.of(open, shown), browser.performed, "the step, then its expected result");
        assertEquals(3, second.demo().currentNumber());
        GuideState stopped = guide.demoNext();
        assertTrue(stopped.demo().over());
        assertTrue(stopped.demo().failure().startsWith("Step 3 was done, but its expected result does not hold"), stopped.demo().failure());
        assertThrows(JTestsException.class, guide::demoNext, "nothing more to do");
        assertEquals(null, guide.stopDemo().demo());
    }

    @Test
    void drawsTheDemosStepAgainAfterAScreenshot() {
        FakeBrowser browser = new FakeBrowser();
        GuideSession guide = new GuideSession(visible -> browser, () -> answering("A list of orders."));
        GuideStep open = new GuideStep(StepAction.CLICK, Target.of(Target.Kind.TEXT, "Orders"), null, "Open the orders");
        demo(guide, new TestPlan("OpenOrders", "Open the orders", URI.create("https://app.example/home"), null, List.of(),
                false, null, List.of(PlanStep.of(open))), Credentials.none());
        int highlights = browser.highlights.get();
        guide.analysePage("", PagePrompt.View.SCREENSHOT);
        assertEquals(highlights + 1, browser.highlights.get(), "the step Next does is highlighted again");
    }

    @Test
    void waitsForALoginByHandBeforeTheDemoGoesOn() {
        FakeBrowser browser = new FakeBrowser();
        GuideSession guide = new GuideSession(visible -> browser, () -> answering(CLICK_ORDERS));
        GuideStep open = new GuideStep(StepAction.CLICK, Target.of(Target.Kind.TEXT, "Orders"), null, "Open the orders");
        TestPlan plan = new TestPlan("OpenOrders", "Open the orders", URI.create("https://app.example/home"), null, List.of(), true, null,
                List.of(PlanStep.of(open)));
        GuideState started = demo(guide, plan, Credentials.none());
        assertTrue(started.windowShown() && started.demo().currentNumber() == 1, "the demo starts at opening the site, in a window");
        assertEquals(2, guide.demoNext().demo().currentNumber(), "the site opened: the login by hand is next");
        GuideState asked = guide.demoNext();
        assertEquals(GuideSession.Connection.LOGIN_BY_HAND, asked.connection(), "its login is the user's, in the window");
        assertThrows(JTestsException.class, guide::demoNext, "not before the login");
        guide.confirmLoggedIn();
        browser.performed.clear();
        assertEquals(3, guide.demoNext().demo().currentNumber(), "logged in: step 3 shown");
        assertTrue(browser.performed.isEmpty(), "nothing done yet");
        assertTrue(guide.demoNext().demo().over());
        assertEquals(List.of(open), browser.performed);
    }

    @Test
    void putsTheTestAsideAndKeepsTheBrowser() {
        FakeBrowser browser = new FakeBrowser();
        GuideSession guide = new GuideSession(visible -> browser, () -> answering(CLICK_ORDERS));
        guide.newTest("shop", HOME, "OpenTheOrders", "Open the orders", Credentials.none());
        guide.proposeNext();
        guide.performProposal();
        guide.proposeNext();
        int clears = browser.clears.get();

        GuideState cleared = guide.clearTest();
        assertEquals("", cleared.testName());
        assertEquals(List.of(), cleared.steps());
        assertEquals(null, cleared.proposal());
        assertEquals("", cleared.testSource());
        assertTrue(browser.clears.get() > clears, "the step on offer is no longer highlighted");
        assertEquals(GuideSession.Connection.LOGGED_IN, cleared.connection(), "the browser stays, logged in");
        assertFalse(browser.closed);
    }

    @Test
    void keepsTheStepOnOfferHighlightedWhenTheDomIsRead() {
        FakeBrowser browser = new FakeBrowser();
        GuideSession guide = new GuideSession(visible -> browser, () -> answering(CLICK_ORDERS));
        guide.newTest("shop", HOME, "OpenTheOrders", "Open the orders", Credentials.none());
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
        GuideSession guide = new GuideSession(visible -> browser, () -> slow);
        guide.newTest("shop", HOME, "OpenTheOrders", "Open the orders", Credentials.none());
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
    void buildsOutOfSightAndShowsTheDemoInAWindow() {
        FakeBrowser browser = new FakeBrowser();
        List<Boolean> windows = new java.util.ArrayList<>();
        GuideSession guide = new GuideSession(visible -> {
            windows.add(visible);
            return browser;
        }, () -> answering(CLICK_ORDERS));
        GuideState opened = guide.newTest("shop", HOME, "OpenTheOrders", "Open the orders", Credentials.none());
        assertFalse(opened.windowShown(), "the test is built out of sight");
        assertEquals("OpenTheOrders", opened.testName());
        guide.proposeNext();
        guide.performProposal();
        assertTrue(guide.startDemo(Credentials.none()).windowShown(), "the demo is shown in a window");
        assertEquals(List.of(false, true), windows);
    }

    @Test
    void showsAWindowOnlyForALoginByHand() {
        FakeBrowser refusing = new FakeBrowser() {
            @Override
            public Login open(URI url, Credentials credentials) {
                return credentials.isEmpty() ? super.open(url, credentials) : new Login(false, List.of(), "The login form was not left.");
            }
        };
        List<Boolean> windows = new java.util.ArrayList<>();
        GuideSession guide = new GuideSession(visible -> {
            windows.add(visible);
            return refusing;
        }, () -> answering(CLICK_ORDERS));
        GuideState opened = guide.newTest("shop", HOME, "OpenTheOrders", "Open the orders", new Credentials("ann", "secret"));
        assertEquals(GuideSession.Connection.LOGIN_BY_HAND, opened.connection());
        assertTrue(opened.windowShown() && opened.message().contains("window"), opened.message());
        assertEquals(List.of(false, true), windows, "out of sight first, then a window for the user to log in");
        assertEquals("ann", refusing.keptForHand.username(), "kept for the steps that name the user, never tried again");
        assertThrows(JTestsException.class, guide::proposeNext, "not before the login");
        GuideState started = guide.confirmLoggedIn();
        assertTrue(started.ready() && started.login().byHand(), "the test starts there, its login by hand");
    }

    @Test
    void showsASavedTestAtOnceAndPlaysItsStepsOnlyWhenAskedForMore() {
        FakeBrowser browser = new FakeBrowser();
        AtomicInteger launches = new AtomicInteger();
        GuideSession guide = new GuideSession(visible -> {
            launches.incrementAndGet();
            return browser;
        }, () -> answering(CLICK_ORDERS));
        GuideStep open = new GuideStep(StepAction.CLICK, Target.of(Target.Kind.TEXT, "Orders"), null, "Open the orders");
        GuideStep shown = new GuideStep(StepAction.EXPECT_VISIBLE, Target.of(Target.Kind.TEXT, "Orders"), null, "The orders are shown");
        TestPlan plan = new TestPlan("OpenOrders", "Open the orders", URI.create(HOME), null, List.of(), false, null,
                List.of(new PlanStep(open, shown), PlanStep.of(open)));

        GuideState loaded = guide.loadTest("shop", plan);
        assertEquals(2, loaded.steps().size());
        assertFalse(loaded.ready());
        assertEquals(0, launches.get(), "choosing a test does not act on the site");
        assertThrows(JTestsException.class, guide::proposeNext, "the steps are played first");

        GuideState more = guide.askMore("Open the help", Credentials.none());
        assertEquals(1, launches.get());
        assertEquals(List.of(open, shown, open), browser.performed, "the steps played again, out of sight");
        assertTrue(more.ready() && more.request().endsWith("Then: Open the help"), more.request());
        assertEquals(StepAction.CLICK, guide.proposeNext().proposal().action());
    }

    @Test
    void playsADemoToItsEndAndPausesOrStopsIt() throws Exception {
        FakeBrowser browser = new FakeBrowser();
        GuideSession guide = new GuideSession(visible -> browser, () -> answering(CLICK_ORDERS));
        GuideStep open = new GuideStep(StepAction.CLICK, Target.of(Target.Kind.TEXT, "Orders"), null, "Open the orders");
        TestPlan plan = new TestPlan("OpenOrders", "Open the orders", URI.create("https://app.example/home"), null, List.of(), false, null,
                List.of(PlanStep.of(open), PlanStep.of(open), PlanStep.of(open)));

        demo(guide, plan, Credentials.none());
        assertTrue(guide.playDemo(Duration.ZERO).demo().playing());
        for (int i = 0; i < 200 && guide.state().demo().playing(); i++) Thread.sleep(10);
        GuideState played = guide.state();
        assertTrue(played.demo().over() && !played.demo().playing() && played.demo().failure() == null, String.valueOf(played.demo()));
        assertEquals(4, browser.performed.size(), "the site opened, then every step done");

        browser.performed.clear();
        demo(guide, plan, Credentials.none());
        guide.playDemo(Duration.ofMillis(200));
        assertFalse(guide.pauseDemo().demo().playing());
        Thread.sleep(400);
        assertTrue(browser.performed.isEmpty(), "paused before its first step");
        assertEquals(2, guide.demoNext().demo().currentNumber(), "Next goes on from there");

        // a play stopped, then a new demo: the old play must not move the new one on
        guide.playDemo(Duration.ofMillis(200));
        guide.stopDemo();
        demo(guide, plan, Credentials.none());
        Thread.sleep(400);
        assertEquals(1, guide.state().demo().currentNumber());
        assertThrows(JTestsException.class, () -> guide.playDemo(GuideSession.MAX_PLAY_PAUSE.plusSeconds(1)));
    }
}
