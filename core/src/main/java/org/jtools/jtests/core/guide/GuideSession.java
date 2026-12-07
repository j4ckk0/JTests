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

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import java.util.logging.Logger;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.WebAddress;
import org.jtools.jtests.core.port.GuidedBrowser;
import org.jtools.jtests.core.port.GuidedBrowser.BrowserException;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.LanguageModel.ModelException;
import org.jtools.jtests.core.port.ModelRequest;
import org.jtools.jtests.core.prompt.PagePrompt;
import org.jtools.jtests.core.prompt.StepPrompt;
import org.jtools.jtests.core.script.GuidedTest;
import org.jtools.jtests.core.script.JavaNames;
import org.jtools.jtests.core.script.PlaywrightTestWriter;
import org.jtools.jtests.core.step.GuideStep;
import org.jtools.jtests.core.step.InvalidStepException;
import org.jtools.jtests.core.step.NextStep;
import org.jtools.jtests.core.step.PlanStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.StepParser;

/**
 * The chat that writes a test: it opens a site in a browser and logs in, then guides the user through what they ask,
 * one step at a time — the page read, a language model asked for the next step, that step checked and highlighted,
 * performed once the user agrees — and writes what was done as a JUnit test for Playwright. It also reads the page's
 * DOM, and has the model analyse the page from a screenshot or from that DOM. One guide at a time: every operation
 * holds the same lock, except closing the browser, which never waits; {@link #state()} answers at once with the state
 * the last one left. The site's connection is a {@link SiteConnection}, the guide under way a {@link Guide}.
 */
public final class GuideSession {

    /** The pause before each step of a replay, when none is asked for. */
    public static final Duration DEFAULT_REPLAY_PAUSE = Duration.ofSeconds(1);
    /** The longest a replay pauses before each step. */
    public static final Duration MAX_REPLAY_PAUSE = Duration.ofSeconds(10);
    /** How many times in all a model is asked for one step: an answer that cannot be shown is asked again, with why. */
    static final int ATTEMPTS = 3;
    private static final Logger LOG = Logger.getLogger(GuideSession.class.getName());

    /** Where the browser is. */
    public enum Connection {
        DISCONNECTED, LOGGED_IN,
        /** The login form was not found or not left: the user logs in by hand in the browser window, then says so. */
        LOGIN_BY_HAND;

        public String jsonName() { return name().toLowerCase(Locale.ROOT).replace('_', '-'); }
    }

    /**
     * All the page shows of the chat: the site it is on, the connection, the guide — its login first, when the test
     * has one, then its steps numbered from {@code firstStepNumber}, each with its expected result; the step on offer,
     * which is the last step's expected result while {@code expecting} —, the test it makes: its class name, how many
     * checks it has, its source. Never the credentials.
     */
    public record State(String siteId, Connection connection, String url, String message, String request, TestLogin login,
                        List<PlanStep> steps, int firstStepNumber, GuideStep proposal, boolean expecting, String finished,
                        String testName, int checks, String testSource, DemoState demo) {}

    /**
     * The test's login, its step 1: the steps that fill the login form (with the placeholders, never the login), or a
     * login by hand; {@code addedForThisGuide} when it was missing and done as this guide started.
     */
    public record TestLogin(List<GuideStep> steps, boolean byHand, boolean addedForThisGuide) {}

    /**
     * A saved test shown step by step: its name and request, its steps from {@code firstStepNumber} (its login, when
     * it has one, is step 1, done as the demo starts), the step Next does — 0 once over —, and why it stopped early.
     */
    public record DemoState(String testName, String request, boolean hasLogin, List<PlanStep> steps, int firstStepNumber,
                            int currentNumber, boolean over, String failure) {}

    /** A guide to save as a test, and the site it was made on — both read at once, under the lock. */
    public record GuideToSave(String siteId, GuidedTest test) {}

    private final Supplier<LanguageModel> models;
    private final Object lock = new Object();
    private final SiteConnection site;
    private final Guide guide = new Guide();
    private final Demo demo = new Demo();
    private String message = "";
    private volatile State state;

    /** {@code models} gives the model the user chose, or refuses when there is none. */
    public GuideSession(GuidedBrowser.Launcher browsers, Supplier<LanguageModel> models) {
        this.site = new SiteConnection(browsers);
        this.models = models;
        publish();
    }

    public State state() { return state; }

    /**
     * Opens a site in a new browser window and logs in with its credentials, which stay in memory only; empty ones,
     * no login.
     */
    public State connect(String siteId, String address, Credentials siteLogin) {
        synchronized (lock) {
            URI target = WebAddress.parse(address);
            try {
                message = site.open(siteId, target, siteLogin);
                guide.reset("", null);
                demo.stop();
                LOG.info(() -> "connected to " + site.origin() + ": " + site.connection().jsonName());
            } catch (BrowserException failure) {
                JTestsException refused = site.failure(failure);
                forget();
                publish();
                throw refused;
            }
            return publish();
        }
    }

    /** The user has logged in by hand: the guide can start, and its test will pause there, in Playwright's Inspector, for them to do it again. */
    public State confirmLoggedIn() {
        synchronized (lock) {
            try {
                site.confirmLoggedIn();
            } catch (BrowserException failure) {
                throw site.failure(failure);
            }
            message = "Logged in by hand.";
            return publish();
        }
    }

    /** Closes the browser at once — a guide waiting for its model then fails at its next step — and forgets the site. */
    public State disconnect() {
        site.closeNow();
        synchronized (lock) {
            forget();
            return publish();
        }
    }

    /**
     * Starts a guide for what the user asks, from the page the browser shows now. A page that asks for a login the
     * test does not have yet is logged in first, with {@code siteLogin} — the site's login given this session — and
     * that login becomes the test's first steps; without one, the user is asked for it.
     */
    public State startGuide(String asked, Credentials siteLogin) {
        synchronized (lock) {
            GuidedBrowser browser = site.loggedInBrowser();
            if (asked == null || asked.isBlank()) throw new JTestsException("Say what you want to do in the application.");
            String request = asked.strip();
            demo.stop();
            boolean loginAdded;
            try {
                browser.clearHighlight();
                // read first: it waits for the page to settle, a login form its scripts draw included
                browser.snapshot();
                loginAdded = site.testHasNoLogin() && browser.asksForLogin();
                if (loginAdded) logInFirst(siteLogin);
            } catch (BrowserException failure) {
                throw site.failure(failure);
            }
            try {
                guide.reset(request, URI.create(browser.snapshot().url()));
            } catch (BrowserException failure) {
                guide.reset(request, null);
                throw site.failure(failure);
            }
            if (loginAdded) guide.loginAdded();
            return publish();
        }
    }

    /**
     * Shows a saved test's plan in a new browser window, step by step: the site opened and logged in — with {@code
     * siteLogin}, the site's login given this session, when the plan logs in — then its first step highlighted. A
     * guide under way is dropped: the page asks first.
     */
    public State startDemo(String siteId, GuidedTest plan, Credentials siteLogin) {
        synchronized (lock) {
            if (!plan.loginSteps().isEmpty() && siteLogin.isEmpty()) {
                throw new JTestsException("This test logs in: give the site's login in the bar above, then start the demo again.");
            }
            try {
                message = site.open(siteId, plan.url(), plan.loginSteps().isEmpty() ? Credentials.none() : siteLogin);
            } catch (BrowserException failure) {
                JTestsException refused = site.failure(failure);
                forget();
                publish();
                throw refused;
            }
            guide.reset("", null);
            demo.start(plan);
            if (site.connection() == Connection.LOGIN_BY_HAND) {
                message = "Log in by hand in the browser window, then say you are logged in: the demo goes on from there.";
                return publish();
            }
            try {
                openDemo();
            } catch (BrowserException failure) {
                demo.fail("The demo could not start: " + site.scrub(failure.getMessage()));
            }
            LOG.info(() -> "demo of " + plan.className() + " started");
            return publish();
        }
    }

    /**
     * Does the step shown and checks its expected result, then shows the next one; a step that cannot be done, or an
     * expected result that does not hold, ends the demo there, and says why.
     */
    public State demoNext() {
        synchronized (lock) {
            if (!demo.isOn() || demo.isOver()) throw new JTestsException("No demo step to do: start a demo.");
            GuidedBrowser browser = site.loggedInBrowser();
            message = "";
            try {
                if (!demo.isOpened()) {
                    // after a login by hand: the demo starts here
                    openDemo();
                    return publish();
                }
                browser.clearHighlight();
            } catch (BrowserException failure) {
                demo.fail("The demo could not go on: " + site.scrub(failure.getMessage()));
                return publish();
            }
            PlanStep step = demo.current();
            int number = demo.currentNumber();
            try {
                browser.perform(step.action());
            } catch (BrowserException failure) {
                demo.fail("Step " + number + " could not be done: " + site.scrub(failure.getMessage()));
                return publish();
            }
            if (step.expected() != null) {
                try {
                    browser.perform(step.expected());
                } catch (BrowserException doesNotHold) {
                    demo.fail("Step " + number + " was done, but its expected result does not hold: " + site.scrub(doesNotHold.getMessage()));
                    return publish();
                }
            }
            demo.advance();
            try {
                if (!demo.isOver()) browser.highlight(demo.current().action(), demo.currentNumber());
                else message = "The demo is over: every step was done.";
            } catch (BrowserException failure) {
                demo.fail("The next step cannot be shown: " + site.scrub(failure.getMessage()));
            }
            return publish();
        }
    }

    /** Ends the demo; the browser stays where it is. */
    public State stopDemo() {
        synchronized (lock) {
            demo.stop();
            clearHighlightQuietly();
            message = "";
            return publish();
        }
    }

    /** The demo's start, once logged in: the page the guide started from, then the first step highlighted. */
    private void openDemo() throws BrowserException {
        GuidedBrowser browser = site.loggedInBrowser();
        if (demo.plan().start() != null) browser.perform(demo.plan().start());
        demo.opened();
        if (!demo.isOver()) browser.highlight(demo.current().action(), demo.currentNumber());
    }

    /**
     * Clears the chat for a new test: the request, its steps and the step on offer gone, its highlight with it; the
     * browser stays open where it is, logged in. A guide not saved is lost: the page asks first.
     */
    public State resetGuide() {
        synchronized (lock) {
            clearHighlightQuietly();
            guide.reset("", null);
            demo.stop();
            return publish();
        }
    }

    /**
     * Asks the model for the next step from the page as it is now, checks it — a step of the closed set, on one
     * element of the page, on the application's own site — and highlights it; or ends the guide when the model says
     * the request is fulfilled. An answer refused is asked again with the reason, {@value #ATTEMPTS} times in all.
     */
    public State proposeNext() {
        synchronized (lock) {
            GuidedBrowser browser = site.loggedInBrowser();
            if (guide.request().isEmpty()) throw new JTestsException("Start a guide first: say what you want to do.");
            LanguageModel model = models.get();
            String refusal = guide.feedback();
            boolean expecting = guide.isExpecting();
            message = "";
            try {
                clearHighlightQuietly();
                for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
                    GuidedBrowser.PageSnapshot page = scrubbed(browser.snapshot());
                    List<GuideStep> done = PlanStep.statements(guide.steps());
                    String answer = model.answer(expecting
                            ? StepPrompt.expectedOf(guide.request(), done, guide.last().action(), page, refusal, model.maxPageChars())
                            : StepPrompt.next(guide.request(), done, page, refusal, model.maxPageChars()));
                    try {
                        NextStep next = StepParser.parse(answer, site.origin());
                        if (next instanceof NextStep.Finished(String summary)) {
                            if (expecting) throw new InvalidStepException("Propose the check of the step just done, not \"done\".");
                            guide.finish(summary);
                            return publish();
                        }
                        GuideStep step = ((NextStep.Proposed) next).step();
                        if (expecting && !step.action().isCheck()) {
                            throw new InvalidStepException("An expected result is a check: expect_visible or expect_text, not "
                                    + step.action().jsonName() + ".");
                        }
                        if (step.target() != null) {
                            int found = browser.count(step.target());
                            if (found != 1) {
                                throw new InvalidStepException("The target " + step.target().describe() + " finds " + found
                                        + " elements on the page; name exactly one element the snapshot shows.");
                            }
                        }
                        int number = stepNumber(guide.steps().size() - (expecting ? 1 : 0));
                        browser.highlight(step, number);
                        guide.propose(step);
                        LOG.info(() -> "step " + number + " proposed by " + model.describe() + ": " + step.action().jsonName());
                        return publish();
                    } catch (InvalidStepException invalid) {
                        refusal = invalid.getMessage();
                        String reason = refusal;
                        LOG.info(() -> "answer refused: " + reason);
                    }
                }
            } catch (ModelException | BrowserException failure) {
                throw site.failure(failure);
            }
            if (expecting) {
                // an expected result never holds the guide up: the step goes on without one
                int number = stepNumber(guide.steps().size() - 1);
                guide.skipExpected();
                message = "No expected result found for step " + number + ": it is kept without one.";
                return publish();
            }
            throw new JTestsException("The model gave no step that can be shown after " + ATTEMPTS + " tries. The last one: " + refusal);
        }
    }

    /**
     * Performs the step shown, which joins the guide and its test; or checks the expected result shown, which joins
     * the last step when it holds — and when it does not, the model is told why and asked for another, never more
     * than {@link Guide#MAX_EXPECTED_TRIES} times: the step is then kept without one.
     */
    public State performProposal() {
        synchronized (lock) {
            GuidedBrowser browser = site.loggedInBrowser();
            if (guide.proposal() == null) throw new JTestsException("No step to perform: ask for the next one.");
            message = "";
            if (guide.isExpecting()) {
                GuideStep check = guide.proposal();
                try {
                    browser.clearHighlight();
                    browser.perform(check);
                } catch (BrowserException doesNotHold) {
                    int number = stepNumber(guide.steps().size() - 1);
                    boolean again = guide.expectedFailed("The expected result " + check.describe() + " does not hold on the page: "
                            + site.scrub(doesNotHold.getMessage()) + " Propose another check of what the step changed.");
                    message = again ? "That expected result does not hold on the page: another is asked for."
                            : "No expected result held for step " + number + ": it is kept without one.";
                    return publish();
                }
                guide.acceptExpected();
                return publish();
            }
            try {
                browser.clearHighlight();
                browser.perform(guide.proposal());
            } catch (BrowserException failure) {
                throw site.failure(failure);
            }
            guide.accept();
            return publish();
        }
    }

    /** The last step kept without an expected result: the user's choice, when none the model proposes fits. */
    public State skipExpected() {
        synchronized (lock) {
            if (!guide.isExpecting()) throw new JTestsException("No step waits for its expected result.");
            clearHighlightQuietly();
            guide.skipExpected();
            message = "";
            return publish();
        }
    }

    /** The user declines the step shown: the model is told so, and why, when it is asked for the next one. */
    public State rejectProposal(String reason) {
        synchronized (lock) {
            if (guide.proposal() == null) throw new JTestsException("No step to decline.");
            guide.reject(reason);
            clearHighlightQuietly();
            return publish();
        }
    }

    /**
     * Plays the guide again from its first page, as its test would, each step highlighted for {@code pause} before
     * it is done: the login again if the application asks for it, then the steps.
     */
    public State replay(Duration pause) {
        if (pause.isNegative() || pause.compareTo(MAX_REPLAY_PAUSE) > 0) {
            throw new JTestsException("A replay pauses from 0 to " + MAX_REPLAY_PAUSE.toSeconds() + " s before each step.");
        }
        synchronized (lock) {
            GuidedBrowser browser = site.loggedInBrowser();
            if (!guide.hasSteps()) throw new JTestsException("No step to replay yet.");
            List<PlanStep> steps = guide.steps();
            try {
                clearHighlightQuietly();
                GuidedBrowser.Login login = site.reopen();
                if (!login.loggedIn()) throw new JTestsException("The replay could not log in. " + login.message());
                GuideStep start = startStep();
                if (start != null) browser.perform(start);
                for (int i = 0; i < steps.size(); i++) {
                    browser.highlight(steps.get(i).action(), stepNumber(i));
                    sleep(pause);
                    browser.clearHighlight();
                    for (GuideStep statement : steps.get(i).statements()) browser.perform(statement);
                }
            } catch (BrowserException failure) {
                throw site.failure(failure);
            }
            guide.dropProposal();
            message = "Replayed " + steps.size() + " step" + (steps.size() == 1 ? "" : "s") + ".";
            return publish();
        }
    }

    /**
     * The page's DOM as the browser holds it now — read through the browser's own connection, nothing installed in
     * the application — scrubbed of the credentials.
     */
    public GuidedBrowser.PageDom readDom() {
        synchronized (lock) {
            GuidedBrowser browser = site.browser();
            try {
                // the step on offer stays highlighted: the DOM read is of a copy, without the overlay
                GuidedBrowser.PageDom dom = browser.dom();
                return new GuidedBrowser.PageDom(site.scrub(dom.url()), dom.frames().stream()
                        .map(frame -> new GuidedBrowser.PageDom.FrameDom(site.scrub(frame.url()), site.scrub(frame.html())))
                        .toList());
            } catch (BrowserException failure) {
                throw site.failure(failure);
            }
        }
    }

    /**
     * The model's analysis of the page as it is now, seen as a screenshot (a model that reads images) or as its DOM;
     * {@code question} may be empty. A screenshot cannot be scrubbed: what the window shows is what the model sees.
     */
    public String analysePage(String question, PagePrompt.View view) {
        synchronized (lock) {
            site.browser();
            LanguageModel model = models.get();
            try {
                ModelRequest request = view == PagePrompt.View.SCREENSHOT
                        ? PagePrompt.screenshot(question, screenshotWithoutHighlight())
                        : PagePrompt.dom(question, readDom().asText(), model.maxPageChars());
                String answer = model.answer(request);
                LOG.info(() -> "page analysed from its " + view.name().toLowerCase(Locale.ROOT) + " by " + model.describe());
                return site.scrub(answer);
            } catch (ModelException | BrowserException failure) {
                throw site.failure(failure);
            }
        }
    }

    /** The guide as a test of that class name, to save, with its site: refused before it has a step. */
    public GuideToSave guideToSave(String className) {
        synchronized (lock) {
            if (site.url() == null || !guide.hasSteps()) throw new JTestsException("No step yet: the chat has nothing to save as a test.");
            return new GuideToSave(site.siteId(), guidedTest(className));
        }
    }

    /** The program's end: the browser closed at once, never waiting for a model's answer. */
    public void close() {
        site.closeNow();
    }

    /** The login the page asks for, done now and put at the test's start; refused, with what to do, when there is none. */
    private void logInFirst(Credentials siteLogin) throws BrowserException {
        if (siteLogin.isEmpty()) {
            throw new JTestsException("Missing step: the login. This page asks for one: give the site's login in the bar above, "
                    + "then send your request again. It becomes step 1.");
        }
        message = site.logInHere(siteLogin);
        if (site.connection() == Connection.LOGIN_BY_HAND) {
            publish();
            throw new JTestsException(message);
        }
        message = "Logged in: the login is step 1 of the test.";
        LOG.info(() -> "logged in at the guide's start: " + site.origin());
    }

    private DemoState demoState() {
        if (!demo.isOn()) return null;
        GuidedTest shown = demo.plan();
        return new DemoState(shown.className(), shown.request(), shown.hasLogin(), shown.steps(), shown.firstStepNumber(),
                demo.isOver() ? 0 : demo.currentNumber(), demo.isOver(), demo.failure());
    }

    /** The number a step of the guide is shown with: from 2 when the test's login is step 1, as its test file says. */
    private int stepNumber(int index) {
        return (site.testHasNoLogin() ? 1 : 2) + index;
    }

    /** The guide as it stands, as a test of that class name. */
    private GuidedTest guidedTest(String className) {
        return new GuidedTest(className, guide.request(), site.url(), site.origin(), site.loginSteps(), site.loggedInByHand(), startStep(),
                guide.steps());
    }

    /** The navigate back to where the guide started, when that is not the page connected to. */
    private GuideStep startStep() {
        URI startUrl = guide.startUrl();
        return startUrl == null || startUrl.equals(site.url()) ? null
                : new GuideStep(StepAction.NAVIGATE, null, site.scrub(startUrl.toString()), "Go where the guide started.");
    }

    private GuidedBrowser.PageSnapshot scrubbed(GuidedBrowser.PageSnapshot page) {
        return new GuidedBrowser.PageSnapshot(site.scrub(page.url()), site.scrub(page.title()), site.scrub(page.ariaTree()));
    }

    /** A screenshot of the page as it is, the step on offer highlighted again once it is taken. */
    private byte[] screenshotWithoutHighlight() throws BrowserException {
        clearHighlightQuietly();
        GuidedBrowser browser = site.browser();
        byte[] png = browser.screenshot();
        if (guide.proposal() != null) browser.highlight(guide.proposal(), stepNumber(guide.steps().size()));
        return png;
    }

    /** The site forgotten: the browser closed, the login, the connection and the guide gone. */
    private void forget() {
        demo.stop();
        site.forget();
        message = "";
        guide.reset("", null);
    }

    /** Before the page is read again: a frame left over must not be in the snapshot, nor stop a step. */
    private void clearHighlightQuietly() {
        try {
            if (site.isOpen()) site.browser().clearHighlight();
        } catch (BrowserException ignored) {
            // the page changed under the frame: there is nothing left to clear
        }
    }

    private static void sleep(Duration pause) {
        try {
            Thread.sleep(pause);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new JTestsException("The replay was interrupted.");
        }
    }

    private State publish() {
        String testName = guide.request().isEmpty() ? "" : JavaNames.fromWords(guide.request());
        GuidedTest test = guidedTest(testName);
        String source = site.url() == null || !guide.hasSteps() ? "" : PlaywrightTestWriter.write(test);
        TestLogin login = test.hasLogin() ? new TestLogin(test.loginSteps(), test.loggedInByHand(), guide.isLoginAdded()) : null;
        state = new State(site.siteId(), site.connection(), site.url() == null ? "" : site.url().toString(), message,
                guide.request(), login, test.steps(), test.firstStepNumber(), guide.proposal(), guide.isExpecting(), guide.finished(), testName,
                test.checks(), source, demoState());
        return state;
    }
}
