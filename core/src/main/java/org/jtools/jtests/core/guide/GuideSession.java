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
import java.net.URISyntaxException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import java.util.logging.Logger;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.JTestsException;

import org.jtools.jtests.core.port.GuidedBrowser;
import org.jtools.jtests.core.port.GuidedBrowser.BrowserException;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.LanguageModel.ModelException;
import org.jtools.jtests.core.port.ModelRequest;
import org.jtools.jtests.core.prompt.PagePrompt;
import org.jtools.jtests.core.prompt.StepPrompt;
import org.jtools.jtests.core.script.JavaNames;
import org.jtools.jtests.core.script.PlaywrightTestWriter;
import org.jtools.jtests.core.step.GuideStep;
import org.jtools.jtests.core.step.InvalidStepException;
import org.jtools.jtests.core.step.NextStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.StepParser;

/**
 * The chat that writes a test: it opens a site in a browser and logs in, then guides the user through what they ask,
 * one step at a time — the page read, a language model asked for the next step, that step checked and highlighted,
 * performed once the user agrees — and writes what was done as a JUnit test for Playwright. It also reads the page's
 * DOM, and has the model analyse the page from a screenshot or from that DOM. One guide at a time: every operation
 * holds the same lock, except closing the browser, which never waits; {@link #state()} answers at once with the state
 * the last one left.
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
     * All the page shows of the chat: the site it is on, the connection, the guide, the test it makes — its class
     * name, how many checks it has, its source. Never the credentials.
     */
    public record State(String siteId, Connection connection, String url, String message, String request, List<GuideStep> steps,
                        GuideStep proposal, String finished, String testName, int checks, String testSource) {}

    private final GuidedBrowser.Launcher browsers;
    private final Supplier<LanguageModel> models;
    private final Object lock = new Object();

    /** Volatile: closed without the lock, so that a stop never waits for a model's answer. */
    private volatile GuidedBrowser browser;
    private String siteId = "";
    private Connection connection = Connection.DISCONNECTED;
    private URI url;
    private URI origin;
    private Credentials credentials = Credentials.none();
    private List<GuideStep> loginSteps = List.of();
    private boolean loggedInByHand;
    private String message = "";
    private String request = "";
    /** The page the guide started from: the test and the replay go there once logged in. */
    private URI startUrl;
    private final List<GuideStep> steps = new ArrayList<>();
    private GuideStep proposal;
    private String finished;
    private String feedback = "";
    private volatile State state;

    /** {@code models} gives the model the user chose, or refuses when there is none. */
    public GuideSession(GuidedBrowser.Launcher browsers, Supplier<LanguageModel> models) {
        this.browsers = browsers;
        this.models = models;
        publish();
    }

    public State state() { return state; }

    /**
     * Opens a site in a new browser window and logs in with its credentials, which stay in memory only; empty ones,
     * no login.
     */
    public State connect(String site, String address, Credentials siteLogin) {
        synchronized (lock) {
            URI target = applicationUrl(address);
            closeBrowser();
            siteId = site;
            credentials = siteLogin;
            try {
                browser = browsers.launch();
                GuidedBrowser.Login login = browser.open(target, credentials);
                url = target;
                // the site's origin as it answers, once redirected (http to https, a www.): every navigate must stay on it
                origin = login.loggedIn() ? StepParser.originOf(URI.create(browser.snapshot().url())) : StepParser.originOf(target);
                loginSteps = login.steps();
                loggedInByHand = false;
                connection = login.loggedIn() ? Connection.LOGGED_IN : Connection.LOGIN_BY_HAND;
                message = login.message();
                resetGuide("");
                LOG.info(() -> "connected to " + origin + ": " + connection.jsonName());
            } catch (BrowserException failure) {
                JTestsException refused = failure(failure);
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
            requireBrowser();
            try {
                origin = StepParser.originOf(URI.create(browser.snapshot().url()));
            } catch (BrowserException failure) {
                throw failure(failure);
            }
            connection = Connection.LOGGED_IN;
            loginSteps = List.of();
            loggedInByHand = true;
            message = "Logged in by hand.";
            return publish();
        }
    }

    /** Closes the browser at once — a guide waiting for its model then fails at its next step — and forgets the site. */
    public State disconnect() {
        closeBrowserUnlocked();
        synchronized (lock) {
            forget();
            return publish();
        }
    }

    /** Starts a guide for what the user asks, from the page the browser shows now. */
    public State startGuide(String asked) {
        synchronized (lock) {
            requireLoggedIn();
            if (asked == null || asked.isBlank()) throw new JTestsException("Say what you want to do in the application.");
            clearHighlight();
            resetGuide(asked.strip());
            try {
                startUrl = URI.create(browser.snapshot().url());
            } catch (BrowserException failure) {
                throw failure(failure);
            }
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
            requireLoggedIn();
            if (request.isEmpty()) throw new JTestsException("Start a guide first: say what you want to do.");
            LanguageModel model = model();
            String refusal = feedback;
            try {
                clearHighlightQuietly();
                for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
                    GuidedBrowser.PageSnapshot page = scrubbed(browser.snapshot());
                    String answer = model.answer(StepPrompt.next(request, steps, page, refusal, model.maxPageChars()));
                    try {
                        NextStep next = StepParser.parse(answer, origin);
                        if (next instanceof NextStep.Finished(String summary)) {
                            proposal = null;
                            finished = summary.isBlank() ? "The guide is complete." : summary;
                            feedback = "";
                            return publish();
                        }
                        GuideStep step = ((NextStep.Proposed) next).step();
                        if (step.target() != null) {
                            int found = browser.count(step.target());
                            if (found != 1) {
                                throw new InvalidStepException("The target " + step.target().describe() + " finds " + found
                                        + " elements on the page; name exactly one element the snapshot shows.");
                            }
                        }
                        browser.highlight(step, steps.size() + 1);
                        proposal = step;
                        feedback = "";
                        LOG.info(() -> "step " + (steps.size() + 1) + " proposed by " + model.describe() + ": " + step.action().jsonName());
                        return publish();
                    } catch (InvalidStepException invalid) {
                        refusal = invalid.getMessage();
                        String reason = refusal;
                        LOG.info(() -> "answer refused: " + reason);
                    }
                }
            } catch (ModelException | BrowserException failure) {
                throw failure(failure);
            }
            throw new JTestsException("The model gave no step that can be shown after " + ATTEMPTS + " tries. The last one: " + refusal);
        }
    }

    /** Performs the step shown, which joins the guide and its test. */
    public State performProposal() {
        synchronized (lock) {
            requireLoggedIn();
            if (proposal == null) throw new JTestsException("No step to perform: ask for the next one.");
            try {
                browser.clearHighlight();
                browser.perform(proposal);
            } catch (BrowserException failure) {
                throw failure(failure);
            }
            steps.add(proposal);
            proposal = null;
            return publish();
        }
    }

    /** The user declines the step shown: the model is told so, and why, when it is asked for the next one. */
    public State rejectProposal(String reason) {
        synchronized (lock) {
            if (proposal == null) throw new JTestsException("No step to decline.");
            feedback = "The person declined the step \"" + proposal.describe() + "\""
                    + (reason == null || reason.isBlank() ? "." : ": " + reason.strip());
            proposal = null;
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
            requireLoggedIn();
            if (steps.isEmpty()) throw new JTestsException("No step to replay yet.");
            try {
                clearHighlightQuietly();
                GuidedBrowser.Login login = browser.open(url, credentials);
                if (!login.loggedIn()) throw new JTestsException("The replay could not log in. " + login.message());
                GuideStep start = startStep();
                if (start != null) browser.perform(start);
                for (int i = 0; i < steps.size(); i++) {
                    browser.highlight(steps.get(i), i + 1);
                    sleep(pause);
                    browser.clearHighlight();
                    browser.perform(steps.get(i));
                }
            } catch (BrowserException failure) {
                throw failure(failure);
            }
            proposal = null;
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
            requireBrowser();
            try {
                // the step on offer stays highlighted: the DOM read is of a copy, without the overlay
                GuidedBrowser.PageDom dom = browser.dom();
                return new GuidedBrowser.PageDom(credentials.scrub(dom.url()), dom.frames().stream()
                        .map(frame -> new GuidedBrowser.PageDom.FrameDom(credentials.scrub(frame.url()), credentials.scrub(frame.html())))
                        .toList());
            } catch (BrowserException failure) {
                throw failure(failure);
            }
        }
    }

    /**
     * The model's analysis of the page as it is now, seen as a screenshot (a model that reads images) or as its DOM;
     * {@code question} may be empty. A screenshot cannot be scrubbed: what the window shows is what the model sees.
     */
    public String analysePage(String question, PagePrompt.View view) {
        synchronized (lock) {
            requireBrowser();
            LanguageModel model = model();
            try {
                ModelRequest request = view == PagePrompt.View.SCREENSHOT
                        ? PagePrompt.screenshot(question, screenshotWithoutHighlight())
                        : PagePrompt.dom(question, readDom().asText(), model.maxPageChars());
                String answer = model.answer(request);
                LOG.info(() -> "page analysed from its " + view.name().toLowerCase(Locale.ROOT) + " by " + model.describe());
                return credentials.scrub(answer);
            } catch (ModelException | BrowserException failure) {
                throw failure(failure);
            }
        }
    }

    /** A guide to save as a test, and the site it was made on — both read at once, under the lock. */
    public record GuideToSave(String siteId, PlaywrightTestWriter.GuidedTest test) {}

    /** The guide as a test of that class name, to save, with its site: refused before it has a step. */
    public GuideToSave guideToSave(String className) {
        synchronized (lock) {
            if (url == null || steps.isEmpty()) throw new JTestsException("No step yet: the chat has nothing to save as a test.");
            return new GuideToSave(siteId, new PlaywrightTestWriter.GuidedTest(className, request, url, loginSteps, loggedInByHand,
                    startStep(), List.copyOf(steps)));
        }
    }

    /** The program's end: the browser closed at once, never waiting for a model's answer. */
    public void close() {
        closeBrowserUnlocked();
    }

    private LanguageModel model() {
        return models.get();
    }

    private GuidedBrowser.PageSnapshot scrubbed(GuidedBrowser.PageSnapshot page) {
        return new GuidedBrowser.PageSnapshot(credentials.scrub(page.url()), credentials.scrub(page.title()), credentials.scrub(page.ariaTree()));
    }

    private JTestsException failure(Exception failure) {
        return new JTestsException(credentials.scrub(failure.getMessage()));
    }

    private static URI applicationUrl(String address) {
        if (address == null || address.isBlank()) throw new JTestsException("Give the address of the application.");
        try {
            URI uri = new URI(address.strip());
            if (!"http".equals(uri.getScheme()) && !"https".equals(uri.getScheme()) || uri.getHost() == null) {
                throw new JTestsException(address.strip() + " is not the address of a web page (http:// or https://).");
            }
            return uri;
        } catch (URISyntaxException malformed) {
            throw new JTestsException(address.strip() + " is not an address: " + malformed.getReason() + ".");
        }
    }

    private void requireBrowser() {
        if (browser == null) throw new JTestsException("Connect to the application first.");
    }

    private void requireLoggedIn() {
        requireBrowser();
        if (connection == Connection.LOGIN_BY_HAND) {
            throw new JTestsException("Log in by hand in the browser window first, then say you are logged in.");
        }
    }

    /** The navigate back to where the guide started, when that is not the page connected to. */
    private GuideStep startStep() {
        return startUrl == null || startUrl.equals(url) ? null
                : new GuideStep(StepAction.NAVIGATE, null, credentials.scrub(startUrl.toString()), "Go where the guide started.");
    }

    /** A screenshot of the page as it is, the step on offer highlighted again once it is taken. */
    private byte[] screenshotWithoutHighlight() throws BrowserException {
        clearHighlightQuietly();
        byte[] png = browser.screenshot();
        if (proposal != null) browser.highlight(proposal, steps.size() + 1);
        return png;
    }

    /** The site forgotten: the browser closed, the login, the connection and the guide gone. */
    private void forget() {
        closeBrowser();
        credentials = Credentials.none();
        siteId = "";
        connection = Connection.DISCONNECTED;
        url = null;
        origin = null;
        loginSteps = List.of();
        loggedInByHand = false;
        message = "";
        resetGuide("");
    }

    /** Closes the browser without the lock: whatever holds it then fails at its next call to the browser. */
    private void closeBrowserUnlocked() {
        GuidedBrowser open = browser;
        if (open != null) open.close();
    }

    private void resetGuide(String asked) {
        request = asked;
        startUrl = null;
        steps.clear();
        proposal = null;
        finished = null;
        feedback = "";
    }

    private void clearHighlight() {
        try {
            browser.clearHighlight();
        } catch (BrowserException failure) {
            throw failure(failure);
        }
    }

    /** Before the page is read again: a frame left over must not be in the snapshot, nor stop a step. */
    private void clearHighlightQuietly() {
        try {
            if (browser != null) browser.clearHighlight();
        } catch (BrowserException ignored) {
            // the page changed under the frame: there is nothing left to clear
        }
    }

    private void closeBrowser() {
        if (browser != null) browser.close();
        browser = null;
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
        String testName = request.isEmpty() ? "" : JavaNames.fromWords(request);
        String source = url == null || steps.isEmpty() ? "" : PlaywrightTestWriter.write(
                new PlaywrightTestWriter.GuidedTest(testName, request, url, loginSteps, loggedInByHand, startStep(), steps));
        int checks = (int) steps.stream().filter(step -> step.action().isCheck()).count();
        state = new State(siteId, connection, url == null ? "" : url.toString(), message, request, List.copyOf(steps), proposal,
                finished, testName, checks, source);
        return state;
    }
}
