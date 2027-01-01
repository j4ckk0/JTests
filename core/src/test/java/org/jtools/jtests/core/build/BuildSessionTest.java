package org.jtools.jtests.core.build;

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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.movie.MovieFormat;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.ModelRequest;
import org.jtools.jtests.core.prompt.PagePrompt;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Build's rules with a browser and a model of the test's own: no Chromium, no model server. */
class BuildSessionTest {

    /** A browser that answers at once, one link on its page, and counts what it is asked. */
    static class FakeBrowser implements Browser {
        final AtomicInteger clears = new AtomicInteger(), highlights = new AtomicInteger();
        /** Whether every click fails, as on a page that changed. */
        volatile boolean failClicks;
        /** How many times the site was opened anew: each play of the test from its start. */
        final AtomicInteger opens = new AtomicInteger();
        final List<BrowserStep> performed = new java.util.concurrent.CopyOnWriteArrayList<>();
        volatile boolean closed;
        /** Whether the page shows a login form, until a login is done. */
        volatile boolean loginForm;
        /** The credentials a page opened for a login by hand was given. */
        volatile Credentials keptForHand;
        /** The text of an element the page does not have: none finds it, a check of it does not hold. */
        volatile String missing = "";
        /** A text the page shows twice: a check of it matches two elements. */
        volatile String twice = "";

        @Override
        public Login open(URI url, Credentials credentials) {
            opens.incrementAndGet();
            return new Login(true, List.of(), "Logged in.");
        }

        @Override
        public void openForLoginByHand(URI url, Credentials credentials) { keptForHand = credentials; }

        @Override
        public PageSnapshot snapshot() { return new PageSnapshot("https://app.example/home", "Home", "- link \"Orders\""); }

        @Override
        public boolean asksForLogin() { return loginForm; }

        @Override
        public Login logIn(Credentials credentials) {
            loginForm = false;
            return new Login(true, List.of(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#user"), BrowserStep.USERNAME, "Type your username."),
                    new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#password"), BrowserStep.PASSWORD, "Type your password.")), "Logged in.");
        }

        @Override
        public PageDom dom() { return new PageDom("https://app.example/home", List.of()); }

        @Override
        public byte[] screenshot() { return new byte[] {1}; }

        @Override
        public int count(Target target) throws BrowserException { return twice.equals(target.text()) ? 2 : missing.equals(target.text()) ? 0 : 1; }

        @Override
        public void highlight(BrowserStep step, int number) { highlights.incrementAndGet(); }

        @Override
        public void clearHighlight() { clears.incrementAndGet(); }

        /** A check of a text "absent" does not hold, as on a page that does not show it. */
        @Override
        public void perform(BrowserStep step) throws BrowserException {
            if ("absent".equals(step.value())) throw new BrowserException("The check does not hold: no such text.");
            if (step.target() != null && missing.equals(step.target().text())) throw new BrowserException("No element " + missing + ".");
            if (failClicks && step.action() == StepAction.CLICK) throw new BrowserException("No such link.");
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

    private static LanguageModel answering(String answer) { return answering(() -> answer); }

    private static LanguageModel answering(java.util.function.Supplier<String> answers) {
        return new LanguageModel() {
            @Override
            public String answer(ModelRequest request) { return answers.get(); }

            @Override
            public String describe() { return "fake"; }
        };
    }

    /** What the model is told for each step of that request, answered these in order: whether it is said to be a check. */
    private static List<Boolean> toldToCheck(String request, String... answers) {
        List<Boolean> told = new java.util.ArrayList<>();
        LanguageModel script = scripted(answers);
        LanguageModel listening = new LanguageModel() {
            @Override
            public String answer(ModelRequest asked) throws ModelException {
                String question = asked.toString();
                if (!question.contains("Do not propose the next step.")) told.add(question.contains("asks to VERIFY something"));
                return script.answer(asked);
            }

            @Override
            public String describe() { return "listening"; }
        };
        FakeBrowser browser = new FakeBrowser();
        BuildSession session = new BuildSession(visible -> browser, () -> listening);
        session.newTest("shop", HOME, "OpenTheOrders", request, Credentials.none());
        for (int i = 0; i < answers.length; i++) {
            session.proposeNext();
            session.performProposal();
        }
        session.proposeNext();
        return told;
    }

    @Test
    void tellsTheModelARequestIsACheckUntilThatCheckIsMade() {
        assertEquals(List.of(true, false), toldToCheck("Check that the orders are shown", EXPECT_ORDERS));
        assertEquals(List.of(true, true, false), toldToCheck("Check that the orders are shown", CLICK_ORDERS, EXPECT_ORDERS, EXPECT_ORDERS),
                "a step that leads to the page is accepted, its expected result is not the check asked for");
        assertEquals(List.of(false, false), toldToCheck("Open the orders and check they are shown", EXPECT_ORDERS));
    }

    @Test
    void forgetsTheSiteWhenItCannotBeOpened() {
        BuildSession session = new BuildSession(visible -> { throw new Browser.BrowserException("no browser"); }, () -> answering(CLICK_ORDERS));
        assertThrows(JTestsException.class, () -> session.connect("shop", "https://app.example/", Credentials.none()));
        assertEquals(Connection.DISCONNECTED, session.state().connection());
        assertEquals("", session.state().siteId());
    }

    @Test
    void waitsWhenTheLoginAPageAsksForLaterIsLimited() {
        AtomicInteger logins = new AtomicInteger();
        List<String> opened = new java.util.concurrent.CopyOnWriteArrayList<>();
        FakeBrowser browser = new FakeBrowser() {
            private boolean refused;

            @Override
            public Login open(URI url, Credentials credentials) {
                opened.add(url.getPath());
                return super.open(url, credentials);
            }

            @Override
            public Login logIn(Credentials credentials) {
                refused = logins.incrementAndGet() == 1;
                return refused ? new Login(false, List.of(), "The form is still shown.") : super.logIn(credentials);
            }

            @Override
            public TooManyRequests tooManyRequests(boolean onceSettled) {
                TooManyRequests told = new TooManyRequests(false, refused ? 1 : 0);
                refused = false;
                return told;
            }
        };
        browser.loginForm = true;
        BuildSession session = new BuildSession(visible -> browser, () -> answering(CLICK_ORDERS));
        BuildState started = session.newTest("shop", HOME, "OpenTheOrders", "Open the orders", new Credentials("alice", "pw-1"));
        assertEquals(2, logins.get());
        assertEquals(List.of(URI.create(HOME).getPath(), "/home"), opened, "the page that asked for the login, opened again");
        assertEquals(2, started.login().steps().size());
        assertTrue(started.chat().stream().anyMatch(line -> line.said().english().contains("waiting 1 s")), started.chat().toString());
    }

    @Test
    void logsInFirstWhenThePageAsksForItAndOpensTheTestWithTheLogin() {
        FakeBrowser browser = new FakeBrowser();
        BuildSession session = new BuildSession(visible -> browser, () -> answering(CLICK_ORDERS));
        browser.loginForm = true;   // the site's login not given yet

        JTestsException noLogin = assertThrows(LoginMissingException.class,
                () -> session.newTest("shop", HOME, "OpenTheOrders", "Open the orders", Credentials.none()));
        assertTrue(noLogin.getMessage().startsWith("Missing step: the login."), noLogin.getMessage());

        BuildState started = session.newTest("shop", HOME, "OpenTheOrders", "Open the orders", new Credentials("alice", "pw-1"));
        assertTrue(started.login().addedForThisTest(), "the chat says the login was missing, and added");
        assertEquals(2, started.login().steps().size());
        assertEquals(3, started.firstStepNumber(), "opening the site is step 1, the login step 2, the request's steps follow");
        assertEquals("Logged in: the login is step 2 of the test, after opening the site.", started.message());
        session.proposeNext();
        session.performProposal();
        String test = session.state().testSource();
        assertTrue(test.indexOf("@DisplayName(\"2. Log in\")") < test.indexOf("@DisplayName(\"3. Open\")"), "the login comes first: " + test);
        assertFalse(test.contains("pw-1") || test.contains("alice"), "never the login itself");
        // its demo logs in too: refused without the login, a refusal the page offers to settle by giving it
        assertThrows(LoginMissingException.class, () -> session.startDemo(Credentials.none()));
    }

    private static final String HOME = "https://app.example/home";

    @Test
    void addsWhatAStepShowsOfTheSiteToItsMap() {
        List<org.jtools.jtests.core.sitemap.SiteMaps.Stepped> learnt = new java.util.concurrent.CopyOnWriteArrayList<>();
        FakeBrowser browser = new FakeBrowser() {
            volatile String at = HOME;

            @Override
            public String address() { return at; }

            @Override
            public void perform(BrowserStep step) throws BrowserException {
                super.perform(step);
                if (step.action() == StepAction.CLICK) at = "https://app.example/orders";
            }

            @Override
            public PageOutline outline() { return new PageOutline(at, 0, "Orders", List.of("Your orders"), List.of(), List.of()); }
        };
        BuildSession session = new BuildSession(visible -> browser, () -> scripted(CLICK_ORDERS, EXPECT_ORDERS));
        session.useSiteMaps(new BuildMaps() {
            @Override
            public org.jtools.jtests.core.sitemap.SiteMap forPrompt(String siteId) { return org.jtools.jtests.core.sitemap.SiteMap.NONE; }

            @Override
            public boolean knows(String siteId, String address) { return address.equals(HOME); }

            @Override
            public void learn(String siteId, Credentials login, org.jtools.jtests.core.sitemap.SiteMaps.Stepped step) { learnt.add(step); }
        });
        session.newTest("shop", HOME, "OpenTheOrders", "Open the orders", Credentials.none());
        session.proposeNext();
        session.performProposal();
        session.proposeNext();
        session.performProposal();

        assertEquals(1, learnt.size(), "the check stays on its page: nothing to learn");
        org.jtools.jtests.core.sitemap.SiteMaps.Stepped step = learnt.getFirst();
        assertEquals(HOME, step.from());
        assertEquals("https://app.example/orders", step.to());
        assertEquals("text \"Orders\"", step.by(), "the element the step used: how the map says the way");
        assertEquals(List.of("Your orders"), step.outline().headings(), "a page the map does not know, read there");
    }

    @Test
    void neverAddsABlankPageToTheSitesMap() {
        List<org.jtools.jtests.core.sitemap.SiteMaps.Stepped> learnt = new java.util.concurrent.CopyOnWriteArrayList<>();
        FakeBrowser browser = new FakeBrowser() {
            volatile String at = HOME;

            @Override
            public String address() { return at; }

            @Override
            public void perform(BrowserStep step) throws BrowserException {
                super.perform(step);
                if (step.action() == StepAction.CLICK) at = "https://app.example/inventory";
            }

            // an address the site does not have, shown as nothing under the site's title
            @Override
            public PageOutline outline() { return new PageOutline(at, 200, "Shop", List.of(), List.of(), List.of()); }
        };
        BuildSession session = new BuildSession(visible -> browser, () -> scripted(CLICK_ORDERS, EXPECT_ORDERS));
        session.useSiteMaps(new BuildMaps() {
            @Override
            public org.jtools.jtests.core.sitemap.SiteMap forPrompt(String siteId) { return org.jtools.jtests.core.sitemap.SiteMap.NONE; }

            @Override
            public boolean knows(String siteId, String address) { return address.equals(HOME); }

            @Override
            public void learn(String siteId, Credentials login, org.jtools.jtests.core.sitemap.SiteMaps.Stepped step) { learnt.add(step); }
        });
        session.newTest("shop", HOME, "OpenTheOrders", "Open the orders", Credentials.none());
        session.proposeNext();
        session.performProposal();

        assertEquals(List.of(), learnt, "no page of the site");
    }

    /** The plan worked on, then its demo started. */
    private static BuildState demo(BuildSession session, TestPlan plan, Credentials login) {
        session.loadTest("shop", plan);
        return session.startDemo(login);
    }

    @Test
    void attachesToAnActionTheExpectedResultThatHolds() {
        FakeBrowser browser = new FakeBrowser();
        LanguageModel model = scripted(CLICK_ORDERS, CLICK_ORDERS, EXPECT_ABSENT, EXPECT_ORDERS, CLICK_ORDERS);
        BuildSession session = new BuildSession(visible -> browser, () -> model);
        session.newTest("shop", HOME, "OpenTheOrders", "Open the orders", Credentials.none());
        session.proposeNext();
        assertEquals(2, assertInstanceOf(StepOutcome.Added.class, session.performProposal()).number());

        // a click is not a check: refused, the model asked again; its check does not hold: told, and asked again
        StepOutcome.Check offered = assertInstanceOf(StepOutcome.Check.class, session.proposeNext(), "an action waits for its expected result");
        assertEquals(StepAction.EXPECT_TEXT, offered.step().action());
        StepOutcome.NotHeld failed = assertInstanceOf(StepOutcome.NotHeld.class, session.performProposal());
        assertTrue(failed.message().contains("does not hold"), failed.message());
        assertInstanceOf(StepOutcome.Check.class, session.proposeNext(), "the step still waits for its expected result");
        StepOutcome.Checked checked = assertInstanceOf(StepOutcome.Checked.class, session.performProposal());
        assertEquals(2, checked.number());
        assertEquals("The orders are shown", checked.check().caption());
        BuildState held = session.state();
        assertEquals(StepAction.EXPECT_VISIBLE, held.steps().getFirst().expected().action(), "the check joins its step");
        assertEquals(1, held.checks());
        assertTrue(held.testSource().contains("// expected: The orders are shown"), held.testSource());
        assertEquals(StepAction.CLICK, assertInstanceOf(StepOutcome.Action.class, session.proposeNext(), "then the next step").step().action());
    }

    @Test
    void refusesATickOfAButtonAndTakesTheCheckAskedAgain() {
        // "check that the cart counts 1" read as a tick of the cart's button
        String tickTheCart = "{\"action\":\"tick\",\"target\":{\"by\":\"role\",\"role\":\"button\",\"name\":\"Orders\"},\"caption\":\"Check\"}";
        BuildSession session = new BuildSession(visible -> new FakeBrowser(), () -> scripted(tickTheCart, EXPECT_ORDERS));
        session.newTest("shop", HOME, "CheckTheOrders", "check that the orders are shown", Credentials.none());
        StepOutcome.Action asked = assertInstanceOf(StepOutcome.Action.class, session.proposeNext());
        assertEquals(StepAction.EXPECT_VISIBLE, asked.step().action(), "the tick refused, the check answered next taken");
    }

    @Test
    void keepsACheckStepTheSiteDoesNotPassAndBuildsTheStepsAfterIt() {
        FakeBrowser browser = new FakeBrowser();
        LanguageModel model = scripted(EXPECT_ABSENT, CLICK_ORDERS);
        BuildSession session = new BuildSession(visible -> browser, () -> model);
        session.newTest("shop", HOME, "CheckTheOrders", "Verify that the orders say absent", Credentials.none());
        assertEquals(StepAction.EXPECT_TEXT, assertInstanceOf(StepOutcome.Action.class, session.proposeNext()).step().action());
        // the site's defect, or what it should do: the check is kept as asked, and says why it fails now
        StepOutcome.Added kept = assertInstanceOf(StepOutcome.Added.class, session.performProposal());
        assertEquals(2, kept.number());
        assertEquals("text \"Orders\" does not show “absent”.", kept.failsNow().english(), "why, said by JTests in the page's language");
        assertEquals(Map.of(2, "text \"Orders\" does not show “absent”."), english(session.state().failingChecks()));
        assertEquals(StepAction.CLICK, assertInstanceOf(StepOutcome.Action.class, session.proposeNext(), "the steps after it are built").step().action());
        assertEquals(Said.NOTHING, assertInstanceOf(StepOutcome.Added.class, session.performProposal()).failsNow(), "a step that is no check never fails so");
    }

    @Test
    void keepsACheckAskedForOfAnElementThePageLacks() {
        FakeBrowser browser = new FakeBrowser();
        browser.missing = "Receipt";
        String receipt = "{\"action\":\"expect_visible\",\"target\":{\"by\":\"text\",\"text\":\"Receipt\"},\"caption\":\"The receipt is shown\"}";
        BuildSession session = new BuildSession(visible -> browser, () -> answering(receipt));
        session.newTest("shop", HOME, "Receipt", "check that the receipt is shown", Credentials.none());
        assertInstanceOf(StepOutcome.Action.class, session.proposeNext(), "absent now: it may be the defect the test finds");
        assertEquals("there is no text \"Receipt\" on the page.", assertInstanceOf(StepOutcome.Added.class, session.performProposal()).failsNow().english());
    }

    @Test
    void saysACheckMatchesSeveralElementsRatherThanThatItIsHidden() {
        FakeBrowser browser = new FakeBrowser();
        browser.missing = "Receipt";
        String receipt = "{\"action\":\"expect_visible\",\"target\":{\"by\":\"text\",\"text\":\"Receipt\"},\"caption\":\"The receipt is shown\"}";
        BuildSession session = new BuildSession(visible -> browser, () -> answering(receipt));
        session.newTest("shop", HOME, "Receipt", "check that the receipt is shown", Credentials.none());
        session.proposeNext();
        // the page shows it twice once the step is done: the check fails as Playwright's strict mode makes it
        browser.twice = "Receipt";
        assertEquals("the page has 2 of text \"Receipt\": a check needs one element, named so that only it matches.",
                assertInstanceOf(StepOutcome.Added.class, session.performProposal()).failsNow().english());
    }

    @Test
    void refusesAFailingCheckTheLineDoesNotAskFor() {
        FakeBrowser browser = new FakeBrowser();
        BuildSession session = new BuildSession(visible -> browser, () -> scripted(EXPECT_ABSENT));
        session.newTest("shop", HOME, "OpenTheOrders", "Open the orders", Credentials.none());
        assertInstanceOf(StepOutcome.Action.class, session.proposeNext());
        // the model's own check, wrong: refused as before, never a defect of the site
        assertThrows(JTestsException.class, session::performProposal);
        assertEquals(Map.of(), session.state().failingChecks());
        assertEquals(List.of(), session.state().steps());

        // nor is a check of an element the page lacks, nor an action on one, even when the line asks to verify
        browser.missing = "Receipt";
        String receipt = "{\"action\":\"expect_visible\",\"target\":{\"by\":\"text\",\"text\":\"Receipt\"},\"caption\":\"Receipt\"}";
        BuildSession other = new BuildSession(visible -> browser, () -> answering(receipt));
        other.newTest("shop", HOME, "Receipt", "open the receipt", Credentials.none());
        assertThrows(JTestsException.class, other::proposeNext, "the line asks no check");
        String click = "{\"action\":\"click\",\"target\":{\"by\":\"text\",\"text\":\"Receipt\"},\"caption\":\"Open it\"}";
        BuildSession acting = new BuildSession(visible -> browser, () -> answering(click));
        acting.newTest("shop", HOME, "Receipt", "check that the receipt is shown", Credentials.none());
        assertThrows(JTestsException.class, acting::proposeNext, "an action needs its element");
    }

    @Test
    void playsTheStepsAgainPastACheckTheSiteDoesNotPass() {
        FakeBrowser browser = new FakeBrowser();
        BuildSession session = new BuildSession(visible -> browser, () -> answering(CLICK_ORDERS));
        BrowserStep open = new BrowserStep(StepAction.CLICK, Target.of(Target.Kind.TEXT, "Orders"), null, "Open the orders");
        BrowserStep absent = new BrowserStep(StepAction.EXPECT_TEXT, Target.of(Target.Kind.TEXT, "Orders"), "absent", "Absent");
        TestPlan plan = new TestPlan("CheckFirst", "Check, then open the orders", URI.create(HOME), null, List.of(), false, null,
                List.of(PlanStep.of(absent), PlanStep.of(open)));
        session.loadTest("shop", plan);

        BuildState more = session.askMore("Open the help", Credentials.none());
        assertEquals(List.of(open), browser.performed, "the check that fails stepped over: it never changes the page");
        assertEquals(Map.of(2, "text \"Orders\" does not show “absent”."), english(more.failingChecks()));
        assertTrue(more.ready(), "the steps after it are built");

        // an expected result too: its step's action done, the check that fails stepped over
        browser.performed.clear();
        BuildSession again = new BuildSession(visible -> browser, () -> answering(CLICK_ORDERS));
        again.loadTest("shop", new TestPlan("CheckAfter", "Open the orders twice", URI.create(HOME), null, List.of(), false, null,
                List.of(new PlanStep(open, absent), PlanStep.of(open))));
        BuildState played = again.askMore("Open the help", Credentials.none());
        assertEquals(List.of(open, open), browser.performed);
        assertEquals(Map.of(2, "text \"Orders\" does not show “absent”."), english(played.failingChecks()));
        assertTrue(played.ready());
    }

    @Test
    void neverHangsOnAnExpectedResult() {
        FakeBrowser browser = new FakeBrowser();
        BuildSession session = new BuildSession(visible -> browser, () -> answering(CLICK_ORDERS));
        session.newTest("shop", HOME, "OpenTheOrders", "Open the orders", Credentials.none());
        session.proposeNext();
        session.performProposal();
        // a model that never answers a check: the step goes on without an expected result
        StepOutcome.NoExpected without = assertInstanceOf(StepOutcome.NoExpected.class, session.proposeNext());
        assertEquals("No expected result found for step 2: it is kept without one.", without.message());
        assertEquals(without.message(), session.state().message());
        assertEquals(StepAction.CLICK, assertInstanceOf(StepOutcome.Action.class, session.proposeNext(), "the next action").step().action());
        session.performProposal();
        session.skipExpected();
        assertInstanceOf(StepOutcome.Action.class, session.proposeNext(), "the user may skip it too: the next action is asked for");
    }

    @Test
    void asksNoQuestionTwiceAndTellsThePageAsItWasWhenOnlyItsFiguresMoved() {
        List<String> asked = new java.util.ArrayList<>();
        LanguageModel stubborn = new LanguageModel() {
            @Override
            public String answer(ModelRequest request) {
                asked.add(request.question());
                return "{\"action\":\"click\",\"target\":{\"by\":\"text\",\"text\":\"Gone\"},\"caption\":\"Open\"}";
            }

            @Override
            public String describe() { return "stubborn"; }
        };
        AtomicInteger clock = new AtomicInteger();
        FakeBrowser ticking = new FakeBrowser() {
            @Override
            public PageSnapshot snapshot() { return new PageSnapshot("https://app.example/home", "Home", "- link \"Orders\"\n- text: " + clock.incrementAndGet() + " checks"); }
        };
        ticking.missing = "Gone";
        BuildSession session = new BuildSession(visible -> ticking, () -> stubborn);
        session.newTest("shop", HOME, "Open", "Open the orders", Credentials.none());
        String refused = assertThrows(JTestsException.class, session::proposeNext).getMessage();
        assertEquals(2, asked.size(), "the third would be the second again");
        assertTrue(refused.contains("after 2 tries"), refused);
        assertTrue(asked.get(1).startsWith(asked.get(0)), "the page is told as it was, the refusal after it");
    }

    @Test
    void checksAFieldItselfWithoutAskingWhenNothingElseChanged() {
        String fill = "{\"action\":\"fill\",\"target\":{\"by\":\"text\",\"text\":\"Orders\"},\"value\":\"Tea\",\"caption\":\"Name it\"}";
        AtomicInteger asked = new AtomicInteger();
        FakeBrowser browser = new FakeBrowser() {
            @Override
            public PageSnapshot snapshot() {
                boolean filled = performed.stream().anyMatch(step -> step.action() == StepAction.FILL);
                return new PageSnapshot("https://app.example/home", "Home", filled ? "- textbox \"Orders\": Tea" : "- textbox \"Orders\"");
            }
        };
        BuildSession session = new BuildSession(visible -> browser, () -> answering(() -> {
            asked.incrementAndGet();
            return fill;
        }));
        session.newTest("shop", HOME, "NameIt", "Name it Tea", Credentials.none());
        session.proposeNext();
        session.performProposal();
        assertEquals(StepAction.EXPECT_VALUE, assertInstanceOf(StepOutcome.CheckedItself.class, session.proposeNext()).check().action());
        assertEquals("Tea", session.testToSave().test().steps().getLast().expected().value());
        assertEquals(1, asked.get(), "the model was asked for the step alone");
    }

    @Test
    void tellsAFieldThatAloneIsNew() {
        String page = "- checkbox \"All pages\"\n- img \"9 checks\"\n- button \"Save\"";
        assertTrue(FieldCheck.isAllThatCame(page, page.replace("pages\"", "pages\" [checked]").replace("9", "10")), "a figure moves by itself");
        assertFalse(FieldCheck.isAllThatCame(page, page.replace("pages\"", "pages\" [checked]") + "\n- text: Shown everywhere"), "a text came with it");
        assertTrue(FieldCheck.isAllThatCame(page + "\n- textbox \"Which pages\"", page.replace("pages\"", "pages\" [checked]")), "a field it hides leaves nothing to see");
        assertFalse(FieldCheck.isAllThatCame(page, page), "nothing says the field took it");
        assertFalse(FieldCheck.isAllThatCame(page, page.replace("9", "10")));
        assertTrue(FieldCheck.isAllThatCame("- textbox \"Every\": \"60\"", "- textbox \"Every\": \"120\""));
        assertFalse(FieldCheck.isAllThatCame("- textbox \"A\"\n- textbox \"B\"", "- textbox \"A\": x\n- textbox \"B\": x"), "another field follows it");
        assertFalse(FieldCheck.isAllThatCame(null, page));
    }

    @Test
    void checksAFieldItselfWhenTheModelFindsNoCheck() {
        String fill = "{\"action\":\"fill\",\"target\":{\"by\":\"text\",\"text\":\"Orders\"},\"value\":\"Tea\",\"caption\":\"Name it\"}";
        String wrong = "{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"Orders\"},\"value\":\"absent\",\"caption\":\"Saved?\"}";
        BrowserStep own = new BrowserStep(StepAction.EXPECT_VALUE, Target.of(Target.Kind.TEXT, "Orders"), "Tea", "Check the field holds “Tea”.");
        FakeBrowser browser = new FakeBrowser();
        // the model answers no check at all
        BuildSession none = new BuildSession(visible -> browser, () -> answering(fill));
        none.newTest("shop", HOME, "NameIt", "Name it Tea", Credentials.none());
        none.proposeNext();
        none.performProposal();
        assertEquals(own, assertInstanceOf(StepOutcome.CheckedItself.class, none.proposeNext()).check());
        assertEquals(own, none.testToSave().test().steps().getLast().expected());
        assertEquals(own, browser.performed.getLast(), "tried on the page first");

        // checks of the model's that do not hold, until its tries are spent
        java.util.Deque<String> answers = new java.util.ArrayDeque<>(List.of(fill, wrong, wrong, wrong, wrong));
        BuildSession spent = new BuildSession(visible -> new FakeBrowser(), () -> answering(answers::removeFirst));
        spent.newTest("shop", HOME, "NameItAgain", "Name it Tea", Credentials.none());
        spent.proposeNext();
        spent.performProposal();
        StepOutcome last;
        do {
            assertInstanceOf(StepOutcome.Check.class, spent.proposeNext());
            last = spent.performProposal();
        } while (last instanceof StepOutcome.NotHeld);
        assertEquals(own, assertInstanceOf(StepOutcome.CheckedItself.class, last).check());
        assertEquals(own, spent.testToSave().test().steps().getLast().expected());

        // its own check does not hold either: the field writes the value its own way
        FakeBrowser rewrites = new FakeBrowser() {
            @Override
            public void perform(BrowserStep step) throws BrowserException {
                if (step.action() == StepAction.EXPECT_VALUE) throw new BrowserException("The check does not hold.");
                super.perform(step);
            }
        };
        BuildSession without = new BuildSession(visible -> rewrites, () -> answering(fill));
        without.newTest("shop", HOME, "NameItOnce", "Name it Tea", Credentials.none());
        without.proposeNext();
        without.performProposal();
        assertInstanceOf(StepOutcome.NoExpected.class, without.proposeNext());
        assertNull(without.testToSave().test().steps().getLast().expected());
    }

    @Test
    void showsASavedPlanStepByStepAndStopsWhereItsExpectedResultDoesNotHold() {
        FakeBrowser browser = new FakeBrowser();
        BuildSession session = new BuildSession(visible -> browser, () -> answering(CLICK_ORDERS));
        BrowserStep open = new BrowserStep(StepAction.CLICK, Target.of(Target.Kind.TEXT, "Orders"), null, "Open the orders");
        BrowserStep shown = new BrowserStep(StepAction.EXPECT_VISIBLE, Target.of(Target.Kind.TEXT, "Orders"), null, "The orders are shown");
        BrowserStep absent = new BrowserStep(StepAction.EXPECT_TEXT, Target.of(Target.Kind.TEXT, "Orders"), "absent", "Absent");
        TestPlan plan = new TestPlan("OpenOrders", "Open the orders", URI.create("https://app.example/home"), null, List.of(), false, null,
                List.of(new PlanStep(open, shown), new PlanStep(open, absent)));

        BuildState started = demo(session, plan, Credentials.none());
        assertEquals(1, started.demo().currentNumber(), "the demo starts at opening the site");
        assertTrue(browser.highlights.get() > 0);
        assertEquals(2, session.demoNext().demo().currentNumber(), "the site opened, the test's first step is shown");
        browser.performed.clear();
        BuildState second = session.demoNext();
        assertEquals(List.of(open, shown), browser.performed, "the step, then its expected result");
        assertEquals(3, second.demo().currentNumber());
        BuildState stopped = session.demoNext();
        assertTrue(stopped.demo().over());
        assertTrue(stopped.demo().failure().english().startsWith("Step 3 was done, but its expected result does not hold"), String.valueOf(stopped.demo().failure()));
        assertThrows(JTestsException.class, session::demoNext, "nothing more to do");
        assertEquals(null, session.stopDemo().demo());
    }

    @Test
    void drawsTheDemosStepAgainAfterAScreenshot() {
        FakeBrowser browser = new FakeBrowser();
        BuildSession session = new BuildSession(visible -> browser, () -> answering("A list of orders."));
        BrowserStep open = new BrowserStep(StepAction.CLICK, Target.of(Target.Kind.TEXT, "Orders"), null, "Open the orders");
        demo(session, new TestPlan("OpenOrders", "Open the orders", URI.create("https://app.example/home"), null, List.of(),
                false, null, List.of(PlanStep.of(open))), Credentials.none());
        int highlights = browser.highlights.get();
        session.analysePage("", PagePrompt.View.SCREENSHOT);
        assertEquals(highlights + 1, browser.highlights.get(), "the step Next does is highlighted again");
    }

    @Test
    void waitsForALoginByHandBeforeTheDemoGoesOn() {
        FakeBrowser browser = new FakeBrowser();
        BuildSession session = new BuildSession(visible -> browser, () -> answering(CLICK_ORDERS));
        BrowserStep open = new BrowserStep(StepAction.CLICK, Target.of(Target.Kind.TEXT, "Orders"), null, "Open the orders");
        TestPlan plan = new TestPlan("OpenOrders", "Open the orders", URI.create("https://app.example/home"), null, List.of(), true, null,
                List.of(PlanStep.of(open)));
        BuildState started = demo(session, plan, Credentials.none());
        assertTrue(started.windowShown() && started.demo().currentNumber() == 1, "the demo starts at opening the site, in a window");
        assertEquals(2, session.demoNext().demo().currentNumber(), "the site opened: the login by hand is next");
        BuildState asked = session.demoNext();
        assertEquals(Connection.LOGIN_BY_HAND, asked.connection(), "its login is the user's, in the window");
        assertThrows(JTestsException.class, session::demoNext, "not before the login");
        session.confirmLoggedIn();
        browser.performed.clear();
        assertEquals(3, session.demoNext().demo().currentNumber(), "logged in: step 3 shown");
        assertTrue(browser.performed.isEmpty(), "nothing done yet");
        assertTrue(session.demoNext().demo().over());
        assertEquals(List.of(open), browser.performed);
    }

    @Test
    void putsTheTestAsideAndKeepsTheBrowser() {
        FakeBrowser browser = new FakeBrowser();
        BuildSession session = new BuildSession(visible -> browser, () -> answering(CLICK_ORDERS));
        session.newTest("shop", HOME, "OpenTheOrders", "Open the orders", Credentials.none());
        session.proposeNext();
        session.performProposal();
        session.proposeNext();
        int clears = browser.clears.get();

        BuildState cleared = session.clearTest();
        assertEquals("", cleared.testName());
        assertEquals(List.of(), cleared.steps());
        assertThrows(JTestsException.class, session::performProposal, "no step on offer any more");
        assertEquals("", cleared.testSource());
        assertTrue(browser.clears.get() > clears, "the step on offer is no longer highlighted");
        assertEquals(Connection.LOGGED_IN, cleared.connection(), "the browser stays, logged in");
        assertFalse(browser.closed);
    }

    @Test
    void keepsTheStepOnOfferHighlightedWhenTheDomIsRead() {
        FakeBrowser browser = new FakeBrowser();
        BuildSession session = new BuildSession(visible -> browser, () -> answering(CLICK_ORDERS));
        session.newTest("shop", HOME, "OpenTheOrders", "Open the orders", Credentials.none());
        session.proposeNext();
        int clears = browser.clears.get();
        session.readDom();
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
        BuildSession session = new BuildSession(visible -> browser, () -> slow);
        session.newTest("shop", HOME, "OpenTheOrders", "Open the orders", Credentials.none());
        Thread thinking = Thread.ofVirtual().start(() -> {
            try {
                session.proposeNext();
            } catch (RuntimeException ignored) {
                // the browser closed under it
            }
        });
        asked.await();
        assertTimeoutPreemptively(Duration.ofSeconds(2), session::close, "the stop does not wait for the model's answer");
        assertTrue(browser.closed);
        release.countDown();
        thinking.join();
    }

    @Test
    void buildsOutOfSightAndShowsTheDemoInAWindow() {
        FakeBrowser browser = new FakeBrowser();
        List<Boolean> windows = new java.util.ArrayList<>();
        BuildSession session = new BuildSession(visible -> {
            windows.add(visible);
            return browser;
        }, () -> answering(CLICK_ORDERS));
        BuildState opened = session.newTest("shop", HOME, "OpenTheOrders", "Open the orders", Credentials.none());
        assertFalse(opened.windowShown(), "the test is built out of sight");
        assertEquals("OpenTheOrders", opened.testName());
        session.proposeNext();
        session.performProposal();
        assertTrue(session.startDemo(Credentials.none()).windowShown(), "the demo is shown in a window");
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
        BuildSession session = new BuildSession(visible -> {
            windows.add(visible);
            return refusing;
        }, () -> answering(CLICK_ORDERS));
        BuildState opened = session.newTest("shop", HOME, "OpenTheOrders", "Open the orders", new Credentials("ann", "secret"));
        assertEquals(Connection.LOGIN_BY_HAND, opened.connection());
        assertTrue(opened.windowShown() && opened.message().contains("window"), opened.message());
        assertEquals(List.of(false, true), windows, "out of sight first, then a window for the user to log in");
        assertEquals("ann", refusing.keptForHand.username(), "kept for the steps that name the user, never tried again");
        assertThrows(JTestsException.class, session::proposeNext, "not before the login");
        BuildState started = session.confirmLoggedIn();
        assertTrue(started.ready() && started.login().byHand(), "the test starts there, its login by hand");
    }

    @Test
    void showsASavedTestAtOnceAndPlaysItsStepsOnlyWhenAskedForMore() {
        FakeBrowser browser = new FakeBrowser();
        AtomicInteger launches = new AtomicInteger();
        BuildSession session = new BuildSession(visible -> {
            launches.incrementAndGet();
            return browser;
        }, () -> answering(CLICK_ORDERS));
        BrowserStep open = new BrowserStep(StepAction.CLICK, Target.of(Target.Kind.TEXT, "Orders"), null, "Open the orders");
        BrowserStep shown = new BrowserStep(StepAction.EXPECT_VISIBLE, Target.of(Target.Kind.TEXT, "Orders"), null, "The orders are shown");
        TestPlan plan = new TestPlan("OpenOrders", "Open the orders", URI.create(HOME), null, List.of(), false, null,
                List.of(new PlanStep(open, shown), PlanStep.of(open)));

        BuildState loaded = session.loadTest("shop", plan);
        assertEquals(2, loaded.steps().size());
        assertFalse(loaded.ready());
        assertEquals(0, launches.get(), "choosing a test does not act on the site");
        assertThrows(JTestsException.class, session::proposeNext, "the steps are played first");

        BuildState more = session.askMore("Open the help", Credentials.none());
        assertEquals(1, launches.get());
        assertEquals(List.of(open, shown, open), browser.performed, "the steps played again, out of sight");
        assertTrue(more.ready() && more.request().endsWith("Then: Open the help"), more.request());
        assertEquals(StepAction.CLICK, assertInstanceOf(StepOutcome.Action.class, session.proposeNext()).step().action());
    }

    @Test
    void playsADemoToItsEndAndPausesOrStopsIt() throws Exception {
        FakeBrowser browser = new FakeBrowser();
        BuildSession session = new BuildSession(visible -> browser, () -> answering(CLICK_ORDERS));
        BrowserStep open = new BrowserStep(StepAction.CLICK, Target.of(Target.Kind.TEXT, "Orders"), null, "Open the orders");
        TestPlan plan = new TestPlan("OpenOrders", "Open the orders", URI.create("https://app.example/home"), null, List.of(), false, null,
                List.of(PlanStep.of(open), PlanStep.of(open), PlanStep.of(open)));

        demo(session, plan, Credentials.none());
        assertTrue(session.playDemo(Duration.ZERO).demo().playing());
        for (int i = 0; i < 200 && session.state().demo().playing(); i++) Thread.sleep(10);
        BuildState played = session.state();
        assertTrue(played.demo().over() && !played.demo().playing() && played.demo().failure() == null, String.valueOf(played.demo()));
        assertEquals(4, browser.performed.size(), "the site opened, then every step done");

        browser.performed.clear();
        demo(session, plan, Credentials.none());
        session.playDemo(Duration.ofMillis(200));
        assertFalse(session.pauseDemo().demo().playing());
        Thread.sleep(400);
        assertTrue(browser.performed.isEmpty(), "paused before its first step");
        assertEquals(2, session.demoNext().demo().currentNumber(), "Next goes on from there");

        // a play stopped, then a new demo: the old play must not move the new one on
        session.playDemo(Duration.ofMillis(200));
        session.stopDemo();
        demo(session, plan, Credentials.none());
        Thread.sleep(400);
        assertEquals(1, session.state().demo().currentNumber());
        assertThrows(JTestsException.class, () -> session.playDemo(BuildSession.MAX_PLAY_PAUSE.plusSeconds(1)));
    }

    @Test
    void filmsADemoToItsEndThenWritesItsMovieInTheFolder(@TempDir Path folder) throws Exception {
        List<String> filming = new java.util.concurrent.CopyOnWriteArrayList<>();
        FakeBrowser browser = new FakeBrowser() {
            volatile java.util.function.Consumer<Frame> frames;

            @Override
            public void startFilming(java.util.function.Consumer<Frame> frames) {
                filming.add("start");
                this.frames = frames;
                frames.accept(frame(System.currentTimeMillis()));
            }

            @Override
            public void highlight(BrowserStep step, int number) {
                super.highlight(step, number);
                java.util.function.Consumer<Frame> to = frames;
                if (to != null) to.accept(frame(System.currentTimeMillis()));
            }

            @Override
            public void stopFilming() {
                filming.add("stop");
                frames = null;
            }
        };
        BuildSession session = new BuildSession(visible -> browser, () -> answering(CLICK_ORDERS));
        BrowserStep open = new BrowserStep(StepAction.CLICK, Target.of(Target.Kind.TEXT, "Orders"), null, "Open the orders");
        TestPlan plan = new TestPlan("OpenOrders", "Open the orders", URI.create("https://app.example/home"), null, List.of(), false, null,
                List.of(PlanStep.of(open), PlanStep.of(open)));
        session.loadTest("shop", plan);

        BuildState started = session.startDemo(Credentials.none(), MovieFormat.GIF, Optional.empty(), folder);
        assertEquals(BuildState.MovieState.Status.FILMING, started.movie().status());
        assertTrue(started.movie().fileName().matches("OpenOrders-demo-\\d{8}-\\d{6}\\.gif"), started.movie().fileName());
        session.playDemo(Duration.ZERO);
        for (int i = 0; i < 500 && session.state().movie().status() != BuildState.MovieState.Status.WRITTEN; i++) Thread.sleep(10);
        BuildState.MovieState written = session.state().movie();
        assertEquals(BuildState.MovieState.Status.WRITTEN, written.status(), String.valueOf(written));
        assertEquals(List.of("start", "stop"), filming, "filmed from the start to the demo's end, once");
        Path movie = new org.jtools.jtests.core.movie.MovieFolder(folder).file(written.fileName());
        assertEquals(Files.size(movie), written.size());
        assertTrue(javax.imageio.ImageIO.read(movie.toFile()) != null, "a GIF");
        assertThrows(JTestsException.class, () -> new org.jtools.jtests.core.movie.MovieFolder(folder).file("../secret.gif"), "only a movie's name");
        assertEquals(null, session.forgetMovie().movie(), "put away; the file stays");
        assertTrue(Files.exists(movie));
    }

    @Test
    void dropsAFilmUnderWayWithItsFramesWhenTheProgramEnds(@TempDir Path folder) throws Exception {
        java.util.concurrent.atomic.AtomicReference<java.util.function.Consumer<Browser.Frame>> filming = new java.util.concurrent.atomic.AtomicReference<>();
        FakeBrowser browser = new FakeBrowser() {
            @Override
            public void startFilming(java.util.function.Consumer<Frame> frames) {
                filming.set(frames);
            }
        };
        BuildSession session = new BuildSession(visible -> browser, () -> answering(CLICK_ORDERS));
        BrowserStep open = new BrowserStep(StepAction.CLICK, Target.of(Target.Kind.TEXT, "Orders"), null, "Open the orders");
        session.loadTest("shop", new TestPlan("OpenOrders", "Open the orders", URI.create("https://app.example/home"), null, List.of(), false, null,
                List.of(PlanStep.of(open))));
        session.startDemo(Credentials.none(), MovieFormat.GIF, Optional.empty(), folder);
        filming.get().accept(frame(System.currentTimeMillis()));
        Path frames = java.nio.file.Files.list(Path.of(System.getProperty("java.io.tmpdir")))
                .filter(each -> each.getFileName().toString().startsWith("jtests-film-"))
                .max(java.util.Comparator.comparing(each -> each.toFile().lastModified())).orElseThrow();
        session.close();
        assertFalse(Files.exists(frames), "the frames, which may show a username, deleted");
        try (var written = Files.list(folder)) {
            assertEquals(0, written.count(), "no movie of a film cut short by the program's end");
        }
    }

    @Test
    void refusesAMovieNoFfmpegWritesBeforeTheWindowOpens(@TempDir Path folder) {
        FakeBrowser browser = new FakeBrowser();
        BuildSession session = new BuildSession(visible -> browser, () -> answering(CLICK_ORDERS));
        BrowserStep open = new BrowserStep(StepAction.CLICK, Target.of(Target.Kind.TEXT, "Orders"), null, "Open the orders");
        session.loadTest("shop", new TestPlan("OpenOrders", "Open the orders", URI.create("https://app.example/home"), null, List.of(), false, null,
                List.of(PlanStep.of(open))));
        JTestsException refused = assertThrows(JTestsException.class, () -> session.startDemo(Credentials.none(), MovieFormat.MP4, Optional.empty(), folder));
        assertTrue(refused.said().english().contains("FFmpeg"), refused.said().english());
        assertEquals(0, browser.opens.get(), "no window opened");
        assertEquals(List.of(MovieFormat.GIF), BuildSession.movieFormats(Optional.empty()));
    }

    /** A frame of one colour, painted at {@code millis}. */
    private static Browser.Frame frame(long millis) {
        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(32, 24, java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.io.ByteArrayOutputStream jpeg = new java.io.ByteArrayOutputStream();
        try {
            javax.imageio.ImageIO.write(image, "jpg", jpeg);
        } catch (java.io.IOException impossible) {
            throw new java.io.UncheckedIOException(impossible);
        }
        return new Browser.Frame(jpeg.toByteArray(), millis);
    }

    /** The reasons a state gives, as said in English. */
    static Map<Integer, String> english(Map<Integer, Said> reasons) {
        Map<Integer, String> said = new java.util.TreeMap<>();
        reasons.forEach((number, why) -> said.put(number, why.english()));
        return said;
    }
}
