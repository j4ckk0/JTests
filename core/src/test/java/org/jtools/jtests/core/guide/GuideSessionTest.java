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
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.port.GuidedBrowser;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.ModelRequest;
import org.jtools.jtests.core.step.GuideStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.Test;

/** The chat's rules with a browser and a model of the test's own: no Chromium, no model server. */
class GuideSessionTest {

    /** A browser that answers at once, one link on its page, and counts what it is asked. */
    static class FakeBrowser implements GuidedBrowser {
        final AtomicInteger clears = new AtomicInteger(), highlights = new AtomicInteger();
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

        @Override
        public void perform(GuideStep step) {}

        @Override
        public void close() { closed = true; }
    }

    private static final String CLICK_ORDERS = "{\"action\":\"click\",\"target\":{\"by\":\"text\",\"text\":\"Orders\"},\"caption\":\"Open\"}";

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
        guide.proposeNext();
        GuideSession.State done = guide.performProposal();
        assertEquals("Logged in: the login is step 1 of the test.", done.message());
        String test = done.testSource();
        assertTrue(test.indexOf("@DisplayName(\"1. Log in\")") < test.indexOf("@DisplayName(\"2. Open\")"), "the login comes first: " + test);
        assertFalse(guide.startGuide("Open the help", Credentials.none()).login().addedForThisGuide(), "a next guide finds it there");
        assertFalse(test.contains("pw-1") || test.contains("alice"), "never the login itself");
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
