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
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Logger;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.WebAddress;
import org.jtools.jtests.core.guide.GuideState.ChatEntry;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.port.GuidedBrowser;
import org.jtools.jtests.core.port.GuidedBrowser.BrowserException;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.LanguageModel.ModelException;
import org.jtools.jtests.core.prompt.PagePrompt;
import org.jtools.jtests.core.script.PlaywrightTestWriter;
import org.jtools.jtests.core.sitemap.SiteMap;
import org.jtools.jtests.core.step.GuideStep;
import org.jtools.jtests.core.step.StepAction;

/**
 * The chat that builds and shows a test, one test at a time — a new one, or a saved one loaded as it is: its steps are
 * the list Build adds to and Demo plays. The browser works out of sight; the page sees it as screenshots, each step
 * with the page at it. Build: the model asked for the next step from the page, that step checked and framed, done
 * once the user keeps it, then its expected result. Demo: the steps played again, each highlighted first, one per Next
 * or one after another. The browser goes where the test's last step left it only when it must — before the model is
 * asked for more, as the demo starts —: choosing a test never acts on the site. It also reads the page's DOM, and has
 * the model analyse the page. Every operation holds the same lock, except closing the browser, which never waits;
 * {@link #state()} answers at once with the state the last one left.
 */
public final class GuideSession {

    /** The pause before each step of a demo played to its end, when none is asked for. */
    public static final Duration DEFAULT_PLAY_PAUSE = Duration.ofSeconds(2);
    /** The longest pause before each step of a demo played to its end. */
    public static final Duration MAX_PLAY_PAUSE = Duration.ofSeconds(10);
    private static final Logger LOG = Logger.getLogger(GuideSession.class.getName());

    /** Where the browser is. */
    public enum Connection {
        DISCONNECTED, LOGGED_IN,
        /** The login form was not found or not left: the user logs in by hand in a browser window, then says so. */
        LOGIN_BY_HAND;

        public String jsonName() { return name().toLowerCase(Locale.ROOT).replace('_', '-'); }
    }

    /** A test to save, and the site it was made on — both read at once, under the lock. */
    public record GuideToSave(String siteId, TestPlan test) {}

    /** What waits for the user's login by hand. */
    private enum AfterLogin { NOTHING, START_THE_TEST, PLAY_THE_STEPS }

    private final Supplier<LanguageModel> models;
    private final Object lock = new Object();
    private final SiteConnection site;
    private final Guide guide = new Guide();
    private final ChatLog chat = new ChatLog();
    private final Demo demo = new Demo();
    private final DemoPlayer player = new DemoPlayer(lock);
    private String message = "";
    private volatile GuideState state;
    /** Whether the browser is where the test's last step left it: the model can go on from there. */
    private boolean ready;
    private AfterLogin afterLogin = AfterLogin.NOTHING;
    /** Whether the chat's builder is at work, and whether the user asked it to stop: read and set without the lock. */
    private volatile boolean working;
    private volatile boolean stopAsked;
    /** The builder's thread while it waits for the model or the browser, which Stop interrupts; null otherwise. */
    private Thread waiting;
    private final Object waitingLock = new Object();
    /** What the builder says when the user stopped it. */
    static final String STOPPED = "Stopped.";
    /** The user's messages sent while the builder works, in order: taken once it has finished. */
    private final java.util.Queue<String> queued = new java.util.concurrent.ConcurrentLinkedQueue<>();
    /** Whether the messages enqueued are being taken: the page still reads the state again meanwhile. */
    private volatile boolean draining;
    /** What runs once the builder has finished: the next message enqueued taken. */
    private volatile Runnable whenIdle = () -> { };
    /** The user's message at work now: kept as {@link #waitingForLogin} when the site's login is missing. */
    private volatile String said;
    /** The message that stopped for want of the site's login: said again once it is given; null when none. */
    private volatile String waitingForLogin;

    /** {@code models} gives the model the user chose, or refuses when there is none. */
    /** The map of a site, by its id, for the model: {@link SiteMap#NONE} until the program gives its maps. */
    private volatile Function<String, SiteMap> siteMaps = siteId -> SiteMap.NONE;

    public GuideSession(GuidedBrowser.Launcher browsers, Supplier<LanguageModel> models) {
        this.site = new SiteConnection(browsers);
        this.models = models;
        publish();
    }

    public GuideState state() { return state; }

    /** Where the model's questions take a site's map from: its part for each step, and the pages a "navigate" may go to. */
    public void useSiteMaps(Function<String, SiteMap> maps) { siteMaps = maps; }

    /**
     * Opens a site out of sight and logs in with its credentials, which stay in memory only; empty ones, no login. A
     * login JTests cannot do is left to the user, in a window. The test worked on is put aside.
     */
    public GuideState connect(String siteId, String address, Credentials siteLogin) {
        synchronized (lock) {
            endDemo();
            guide.clear();
            open(siteId, WebAddress.parse(address), siteLogin, false);
            LOG.info(() -> "connected to " + site.origin() + ": " + site.connection().jsonName());
            return publish();
        }
    }

    /** The user has logged in by hand, in the window: what waited for it goes on — the new test starts, or its steps are played. */
    public GuideState confirmLoggedIn() {
        synchronized (lock) {
            try {
                site.confirmLoggedIn();
                message = "Logged in by hand.";
                AfterLogin next = afterLogin;
                afterLogin = AfterLogin.NOTHING;
                if (next == AfterLogin.START_THE_TEST) startHere(guide.testName(), guide.siteId(), guide.request(), Credentials.none());
                if (next == AfterLogin.PLAY_THE_STEPS) playTheStepsOutOfSight();
            } catch (BrowserException failure) {
                throw site.failure(failure);
            }
            return publish();
        }
    }

    /** Closes the browser at once — a model's answer awaited then fails at its next step —; the test stays. */
    public GuideState disconnect() {
        site.closeNow();
        synchronized (lock) {
            forget();
            return publish();
        }
    }

    /**
     * Starts a new test of that name for what the user asks: the site opened anew out of sight and logged in with
     * {@code siteLogin}, the site's login given this session. A page that asks for a login the test does not have yet
     * is logged in first, and that login becomes step 2, after opening the site; without one, the user is asked for it. Nothing is kept until
     * the first step is.
     */
    public GuideState newTest(String siteId, String address, String name, String asked, Credentials siteLogin) {
        if (asked == null || asked.isBlank()) throw new JTestsException("Say what the test should do.");
        synchronized (lock) {
            endDemo();
            guide.clear();
            URI url = WebAddress.parse(address);
            try {
                open(siteId, url, siteLogin, false);
                if (site.connection() == Connection.LOGIN_BY_HAND) {
                    guide.begin(name, siteId, asked.strip(), site.url(), site.origin(), List.of(), false, null);
                    afterLogin = AfterLogin.START_THE_TEST;
                    return publish();
                }
                startHere(name, siteId, asked.strip(), siteLogin);
            } catch (BrowserException failure) {
                keepTheNewTest(name, siteId, url);
                throw site.failure(failure);
            } catch (RuntimeException refused) {
                keepTheNewTest(name, siteId, url);
                throw refused;
            }
            return publish();
        }
    }

    /** The new test kept, nothing asked of it yet, when its start failed: the chat still works on it. */
    private void keepTheNewTest(String name, String siteId, URI url) {
        if (!guide.hasTest()) {
            guide.begin(name, siteId, "", url, WebAddress.originOf(url), List.of(), false, null);
            publish();
        }
    }

    /** Works on a saved test, as its plan says: its steps shown at once, the site left as it is until it is needed. */
    public GuideState loadTest(String siteId, TestPlan plan) {
        synchronized (lock) {
            refuseWhileWorking();
            endDemo();
            guide.load(siteId, plan);
            ready = false;
            afterLogin = AfterLogin.NOTHING;
            waitingForLogin = null;
            message = "";
            chat.clear();
            return publish();
        }
    }

    /** A new test of that name, nothing asked of it yet: the site is opened, and the test begun, on its first request. */
    public GuideState createTest(String siteId, String address, String name) {
        synchronized (lock) {
            refuseWhileWorking();
            endDemo();
            clearHighlightQuietly();
            URI url = WebAddress.parse(address);
            guide.begin(name, siteId, "", url, WebAddress.originOf(url), List.of(), false, null);
            ready = false;
            afterLogin = AfterLogin.NOTHING;
            waitingForLogin = null;
            message = "";
            chat.clear();
            return publish();
        }
    }

    /** A line of the conversation, scrubbed of the credentials. */
    public GuideState say(ChatEntry.Kind kind, String text) {
        synchronized (lock) {
            chat.add(kind, site.scrub(text));
            return publish();
        }
    }

    /**
     * Builds the test from what the user said, on a thread of its own, narrating in the conversation: the steps the
     * model finds added one after another, each checked and kept with {@code keep}, until the request is fulfilled,
     * the model finds nothing, or the user stops it. Refused while it works already.
     */
    public GuideState build(String said, Credentials siteLogin, Consumer<GuideToSave> keep) {
        return work(said, () -> new TestBuilder(this, keep).build(said, siteLogin));
    }

    /** Changes the test's step of that index as the user said, on a thread of its own: see {@link TestBuilder#change}. */
    public GuideState change(String said, int index, String instruction, Credentials siteLogin, Consumer<GuideToSave> keep) {
        return work(said, () -> new TestBuilder(this, keep).change(index, instruction, siteLogin));
    }

    /** Asks the builder at work to stop after the step under way, the messages enqueued dropped; never waits for it. */
    /**
     * Stops the builder at once: the model's answer, or the browser's steps, it waits for are given up; the messages
     * enqueued are dropped. Never waits for the builder.
     */
    public GuideState stopWork() {
        if (working && !stopAsked) chat.add(ChatEntry.Kind.INFO, "Stopping…");
        stopAsked = true;
        synchronized (waitingLock) {
            if (waiting != null) waiting.interrupt();
        }
        if (!queued.isEmpty()) {
            queued.clear();
            chat.add(ChatEntry.Kind.INFO, "Your enqueued messages are dropped.");
        }
        return withTheChatNow();
    }

    /**
     * A wait of the builder — the model's answer, the browser opening the site or playing steps — which Stop cuts
     * short: then it ends with {@value #STOPPED}. What the builder saves is never inside one, so that no file is left
     * half written.
     */
    <T> T stoppable(Supplier<T> wait) {
        synchronized (waitingLock) {
            waiting = Thread.currentThread();
        }
        try {
            if (stopAsked) throw new JTestsException(STOPPED);
            return wait.get();
        } catch (RuntimeException failed) {
            if (stopAsked) throw new JTestsException(STOPPED);
            throw failed;
        } finally {
            synchronized (waitingLock) {
                waiting = null;
                // an interruption that came as the wait ended is not carried on to what follows
                Thread.interrupted();
            }
        }
    }

    /**
     * A message sent while the builder works: said in the conversation as enqueued, and taken once it has finished.
     * Never waits for the builder.
     */
    public GuideState enqueue(String message) {
        queued.add(message);
        chat.add(ChatEntry.Kind.QUEUED, "Enqueued: " + site.scrub(message));
        return withTheChatNow();
    }

    /** The next message enqueued, taken out; null when none waits. */
    public String nextQueued() { return queued.poll(); }

    /** What runs once the builder has finished, on its thread: the facade takes the next message enqueued. */
    public void onIdle(Runnable then) { whenIdle = then; }

    /** The state as the last operation left it, with the conversation as it is now: read without the lock. */
    private GuideState withTheChatNow() {
        GuideState last = state;
        return new GuideState(last.siteId(), last.connection(), last.url(), last.message(), last.testName(), last.request(), last.login(),
                last.steps(), last.firstStepNumber(), last.proposal(), last.proposalNumber(), last.expecting(), last.finished(), last.checks(),
                last.testSource(), last.ready(), last.demo(), last.windowShown(), chat.entries(), working || draining);
    }

    public boolean isWorking() { return working; }

    /** What the model works on now: one step of what the message asks. */
    void aim(String step) {
        synchronized (lock) {
            guide.ask(step);
        }
    }

    /** Whether the steps are not played again before more are added: a test logged in by hand, whose login is done. */
    boolean keepsTheBrowser() {
        synchronized (lock) {
            return ready && guide.plan().loggedInByHand();
        }
    }

    /** The message that stopped for want of the site's login, taken out to be said again; null when none waits. */
    public String takeWaitingForLogin() {
        String waiting = waitingForLogin;
        waitingForLogin = null;
        return waiting;
    }

    /** A refusal for want of the site's login: the message at work is said again once the login is given. */
    private JTestsException loginMissing(String why) {
        if (working) waitingForLogin = said;
        return new JTestsException(why);
    }

    /** The user's words in the conversation, then the task on a thread of its own; the state says it works meanwhile. */
    private GuideState work(String said, Runnable task) {
        synchronized (lock) {
            refuseWhileWorking();
            if (!guide.hasTest()) throw new JTestsException("Choose a test, or create one, first.");
            endDemo();
            working = true;
            stopAsked = false;
            this.said = said;
            waitingForLogin = null;
            chat.add(ChatEntry.Kind.USER, site.scrub(said));
            publish();
        }
        Thread.ofVirtual().name("test-builder").start(() -> {
            try {
                task.run();
            } catch (RuntimeException unexpected) {
                LOG.log(java.util.logging.Level.WARNING, "the builder stopped", unexpected);
                say(ChatEntry.Kind.PROBLEM, "Something went wrong: " + unexpected.getMessage());
            } finally {
                draining = true;
                working = false;
                try {
                    whenIdle.run();
                } finally {
                    draining = false;
                    synchronized (lock) {
                        publish();
                    }
                }
            }
        });
        return state;
    }

    private void refuseWhileWorking() {
        if (working) throw new JTestsException("JTests is still working on your last request: wait, or stop it.");
    }

    boolean stopAsked() { return stopAsked; }

    boolean isFresh() {
        synchronized (lock) {
            return guide.isFresh();
        }
    }

    /** The new test begun on its first request: the site opened anew out of sight and logged in. */
    GuideState begin(String request, Credentials siteLogin) {
        String name, siteId;
        URI address;
        synchronized (lock) {
            name = guide.testName();
            siteId = guide.siteId();
            address = guide.url();
        }
        return newTest(siteId, address.toString(), name, request, siteLogin);
    }

    /**
     * The step at {@code index}, and those after it, taken out, and the browser taken where the step before it left
     * the page, for the model to find what replaces it: the steps taken out, to put back after it.
     */
    List<PlanStep> cutForChange(int index, String instruction, Credentials siteLogin) {
        synchronized (lock) {
            List<PlanStep> taken = guide.cut(index);
            guide.ask(instruction);
            ready = false;
            try {
                goToTheLastStep(siteLogin);
                if (!ready) throw new JTestsException(message);
            } catch (RuntimeException failed) {
                guide.append(taken);
                publish();
                throw failed;
            }
            publish();
            return taken;
        }
    }

    /** The steps taken out put back after the one that replaced the first of them. */
    GuideState putBack(List<PlanStep> after) {
        synchronized (lock) {
            if (guide.isExpecting()) guide.skipExpected();
            guide.dropProposal();
            guide.append(after);
            ready = false;
            return publish();
        }
    }

    /** The browser taken where the test's last step leaves it, every step played out of sight: a step that fails says so. */
    GuideState playToTheEnd(Credentials siteLogin) {
        synchronized (lock) {
            goToTheLastStep(siteLogin);
            return publish();
        }
    }

    /** Works on no test. */
    public GuideState clearTest() {
        synchronized (lock) {
            refuseWhileWorking();
            chat.clear();
            endDemo();
            clearHighlightQuietly();
            guide.clear();
            ready = false;
            afterLogin = AfterLogin.NOTHING;
            waitingForLogin = null;
            message = "";
            return publish();
        }
    }

    /**
     * Steps to add after the test's steps: every step played again first, from the start — the site opened anew out
     * of sight, logged in —, so that the model goes on from where they truly leave the page; a step that no longer
     * works stops it there. A login by hand already done is kept, with the browser: the person is not asked again.
     */
    public GuideState askMore(String more, Credentials siteLogin) {
        if (more == null || more.isBlank()) throw new JTestsException("Say what the test should do next.");
        synchronized (lock) {
            if (!guide.hasTest()) throw new JTestsException("Choose a test, or start a new one.");
            endDemo();
            message = "";
            if (!keepsTheBrowser()) goToTheLastStep(siteLogin);
            // a login by hand first: the user says it again once logged in
            if (ready) guide.askMore(more.strip());
            return publish();
        }
    }

    /** A saved test whose steps were edited: its steps as they are now, the step now at {@code i} at {@code from.get(i)} before. */
    public GuideState edited(TestPlan plan, List<Integer> from) {
        synchronized (lock) {
            boolean sameSteps = from.size() == guide.steps().size()
                    && java.util.stream.IntStream.range(0, from.size()).allMatch(i -> from.get(i) == i);
            guide.load(guide.siteId(), plan);
            // only the captions changed: the browser is where it was; otherwise the steps are played again first
            ready = ready && sameSteps;
            message = "";
            return publish();
        }
    }

    /**
     * Asks the model for the next step from the page as it is now, checks it — a step of the closed set, on one
     * element of the page, on the application's own site — and frames it on the page; or ends when the model says
     * the request is fulfilled. While the last step awaits its expected result, that check is asked for instead, and
     * the step is kept without one when none comes. An answer refused is asked again with the reason,
     * {@value StepAsker#ATTEMPTS} times in all.
     */
    public GuideState proposeNext() {
        synchronized (lock) {
            if (!guide.hasTest()) throw new JTestsException("Choose a test, or start a new one.");
            if (!ready) throw new JTestsException("Say what the test should do next: the steps are played again first.");
            GuidedBrowser browser = site.loggedInBrowser();
            LanguageModel model = models.get();
            message = "";
            clearHighlightQuietly();
            try {
                switch (StepAsker.ask(site, guide, model, siteMaps.apply(guide.siteId()))) {
                    case StepAsker.Answer.Finished(String summary) -> guide.finish(summary);
                    case StepAsker.Answer.Step(GuideStep step) -> {
                        int number = proposalNumber();
                        browser.highlight(step, number);
                        guide.propose(step);
                        LOG.info(() -> "step " + number + " proposed by " + model.describe() + ": " + step.action().jsonName());
                    }
                    case StepAsker.Answer.Refused(String lastRefusal) -> {
                        if (!guide.isExpecting()) {
                            throw new JTestsException("The model gave no step that can be shown after " + StepAsker.ATTEMPTS
                                    + " tries. The last one: " + lastRefusal);
                        }
                        // an expected result never holds the test up: the step goes on without one
                        message = "No expected result found for step " + proposalNumber() + ": it is kept without one.";
                        guide.skipExpected();
                    }
                }
            } catch (ModelException | BrowserException failure) {
                throw site.failure(failure);
            }
            return publish();
        }
    }

    /**
     * Keeps the step on offer, which the browser does and which joins the test with the page at it; or checks the
     * expected result on offer, which joins the last step when it holds — and when it does not, the model is told why
     * and asked for another, never more than {@link Guide#MAX_EXPECTED_TRIES} times: the step is then kept without one.
     */
    public GuideState performProposal() {
        synchronized (lock) {
            GuidedBrowser browser = site.loggedInBrowser();
            if (guide.proposal() == null) throw new JTestsException("No step on offer: say what the test should do next.");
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
                guide.pageBefore(site.scrub(browser.snapshot().ariaTree()));
                browser.perform(guide.proposal());
            } catch (BrowserException failure) {
                throw site.failure(failure);
            }
            guide.accept();
            return publish();
        }
    }

    /** The last step kept without an expected result: the user's choice, when none the model proposes fits. */
    public GuideState skipExpected() {
        synchronized (lock) {
            if (!guide.isExpecting()) throw new JTestsException("No step waits for its expected result.");
            clearHighlightQuietly();
            guide.skipExpected();
            message = "";
            return publish();
        }
    }

    /** The user declines the step on offer: the model is told so, and why, when it is asked for the next one. */
    public GuideState rejectProposal(String reason) {
        synchronized (lock) {
            if (guide.proposal() == null) throw new JTestsException("No step to decline.");
            guide.reject(reason);
            clearHighlightQuietly();
            return publish();
        }
    }

    /**
     * Shows the test from its start, out of sight, one step at a time: the site opened anew and logged in — with
     * {@code siteLogin}, the site's login given this session, when the test logs in; by the user, in a window, when its
     * login is by hand —, its first step highlighted.
     */
    public GuideState startDemo(Credentials siteLogin) {
        synchronized (lock) {
            refuseWhileWorking();
            if (!guide.hasSteps()) throw new JTestsException("The test has no step to show yet.");
            TestPlan plan = guide.plan();
            if (!plan.loginSteps().isEmpty() && siteLogin.isEmpty()) {
                throw new JTestsException("This test logs in: give the site's login in the bar above, then start the demo again.");
            }
            endDemo();
            guide.dropProposal();
            ready = false;
            afterLogin = AfterLogin.NOTHING;
            try {
                message = demo.open(site, guide.siteId(), plan, siteLogin);
            } catch (BrowserException failure) {
                JTestsException refused = site.failure(failure);
                forget();
                publish();
                throw refused;
            }
            windowToFront();
            LOG.info(() -> "demo of " + plan.className() + " started");
            return publish();
        }
    }

    /**
     * Does the step shown and checks its expected result, then shows the next one; a step that cannot be done, or an
     * expected result that does not hold, ends the demo there, and says why.
     */
    public GuideState demoNext() {
        synchronized (lock) {
            if (!demo.isOn() || demo.isOver()) throw new JTestsException("No demo step to do: start the demo.");
            player.stop();
            windowToFront();
            message = demo.next(site);
            return publish();
        }
    }

    /**
     * Plays the demo's steps one after another to its end, each highlighted for {@code pause} before it is done and
     * its expected result checked; a step that cannot be done, or an expected result that does not hold, ends it there.
     */
    public GuideState playDemo(Duration pause) {
        if (pause.isNegative() || pause.compareTo(MAX_PLAY_PAUSE) > 0) {
            throw new JTestsException("A demo pauses from 0 to " + MAX_PLAY_PAUSE.toSeconds() + " s before each step.");
        }
        synchronized (lock) {
            if (!demo.isOn() || demo.isOver()) throw new JTestsException("No demo step to do: start the demo.");
            site.loggedInBrowser();
            windowToFront();
            if (!player.isPlaying()) player.play(pause, this::playStep, this::publish);
            return publish();
        }
    }

    /** Pauses a demo being played: the step highlighted stays, for Next or for Play all again. */
    public GuideState pauseDemo() {
        synchronized (lock) {
            player.stop();
            return publish();
        }
    }

    /** Ends the demo; the browser stays where it is. */
    public GuideState stopDemo() {
        synchronized (lock) {
            endDemo();
            clearHighlightQuietly();
            message = "";
            return publish();
        }
    }

    /**
     * The page's DOM as the browser holds it now — read through the browser's own connection, nothing installed in
     * the application — scrubbed of the credentials.
     */
    public GuidedBrowser.PageDom readDom() {
        synchronized (lock) {
            site.browser();
            try {
                return PageInspection.dom(site);
            } catch (BrowserException failure) {
                throw site.failure(failure);
            }
        }
    }

    /**
     * The model's analysis of the page as it is now, seen as a screenshot (a model that reads images) or as its DOM;
     * {@code question} may be empty. A screenshot cannot be scrubbed: what the page shows is what the model sees.
     */
    public String analysePage(String question, PagePrompt.View view) {
        synchronized (lock) {
            site.browser();
            LanguageModel model = models.get();
            try {
                // the step highlighted is drawn again once the screenshot is taken: the demo's, or the step on offer
                String answer = demo.isOn()
                        ? PageInspection.analyse(site, model, question, view, demo.highlighted(), demo.isOver() ? 0 : demo.currentNumber())
                        : PageInspection.analyse(site, model, question, view, guide.proposal(), proposalNumber());
                LOG.info(() -> "page analysed from its " + view.name().toLowerCase(Locale.ROOT) + " by " + model.describe());
                return answer;
            } catch (ModelException | BrowserException failure) {
                throw site.failure(failure);
            }
        }
    }

    /** The test as it stands, to save, with its site: refused before it has a step. */
    public GuideToSave testToSave() {
        synchronized (lock) {
            if (!guide.hasTest() || !guide.hasSteps()) throw new JTestsException("No step yet: there is nothing to save.");
            return new GuideToSave(guide.siteId(), guide.plan());
        }
    }

    /** The site of the test worked on; empty when there is none. */
    public String testSiteId() {
        synchronized (lock) {
            return guide.siteId();
        }
    }

    /** The program's end: the browser closed at once, never waiting for a model's answer. */
    public void close() {
        site.closeNow();
    }

    /** Opens the site anew out of sight; a failure forgets it, the page told so. */
    private void open(String siteId, URI address, Credentials login, boolean shown) {
        ready = false;
        afterLogin = AfterLogin.NOTHING;
        try {
            message = site.open(siteId, address, login, shown);
        } catch (BrowserException failure) {
            JTestsException refused = site.failure(failure);
            forget();
            publish();
            throw refused;
        }
    }

    /**
     * The new test started on the page the browser shows now, logged in: a page that asks for a login the test does
     * not have yet is logged in first; the page it starts from is where the browser is.
     */
    private void startHere(String name, String siteId, String request, Credentials siteLogin) throws BrowserException {
        GuidedBrowser browser = site.loggedInBrowser();
        // read first: it waits for the page to settle, a login form its scripts draw included
        browser.snapshot();
        boolean loginAdded = site.testHasNoLogin() && browser.asksForLogin();
        if (loginAdded) logInFirst(siteLogin);
        URI here = URI.create(browser.snapshot().url());
        GuideStep start = here.equals(site.url()) ? null
                : new GuideStep(StepAction.NAVIGATE, null, site.scrub(here.toString()), "Go where the test starts.");
        guide.begin(name, siteId, request, site.url(), site.origin(), site.loginSteps(), site.loggedInByHand(), start);
        if (loginAdded) guide.loginAdded();
        ready = true;
    }

    /**
     * The browser taken where the test's last step leaves it: the site opened anew out of sight and logged in as the
     * test does, then its steps played, each step's page kept as its picture. A login by hand waits for the user.
     */
    private void goToTheLastStep(Credentials siteLogin) {
        TestPlan plan = guide.plan();
        if (!plan.loginSteps().isEmpty() && siteLogin.isEmpty()) {
            throw loginMissing("This test logs in: give the site's login in the bar above, and JTests goes on with your message.");
        }
        open(guide.siteId(), plan.url(), plan.loginSteps().isEmpty() ? Credentials.none() : siteLogin, plan.loggedInByHand());
        if (plan.loggedInByHand()) site.askLoginByHand();
        if (site.connection() == Connection.LOGIN_BY_HAND) {
            afterLogin = AfterLogin.PLAY_THE_STEPS;
            message = "Log in by hand in the browser window, then say you are logged in: the test's steps are played from there.";
            return;
        }
        try {
            playTheStepsOutOfSight();
        } catch (BrowserException failure) {
            throw site.failure(failure);
        }
    }

    /** The test's steps played from where the login left the browser; a step that fails stops there. */
    private void playTheStepsOutOfSight() throws BrowserException {
        playTheStepsOutOfSight(Integer.MAX_VALUE);
    }

    /** The test's steps before {@code upTo} played from where the login left the browser; a step that fails stops there. */
    private void playTheStepsOutOfSight(int upTo) throws BrowserException {
        GuidedBrowser browser = site.loggedInBrowser();
        TestPlan plan = guide.plan();
        if (plan.start() != null) browser.perform(plan.start());
        for (int i = 0; i < plan.steps().size(); i++) {
            PlanStep step = plan.steps().get(i);
            int number = plan.stepNumber(i);
            if (i >= upTo) break;
            try {
                for (GuideStep statement : step.statements()) browser.perform(statement);
            } catch (BrowserException failure) {
                throw new JTestsException("Step " + number + " no longer works on the site: " + site.scrub(failure.getMessage())
                        + " Change it or delete it, then say again what the test should do.");
            }
        }
        ready = true;
    }

    /** The login the page asks for, done now and put at the test's start; refused, with what to do, when there is none. */
    private void logInFirst(Credentials siteLogin) throws BrowserException {
        if (siteLogin.isEmpty()) {
            throw loginMissing("Missing step: the login. This page asks for one: give the site's login in the bar above, "
                    + "and JTests goes on with your message. The login becomes step " + TestPlan.LOGIN_STEP + ".");
        }
        message = site.logInHere(siteLogin);
        if (site.connection() == Connection.LOGIN_BY_HAND) {
            publish();
            throw new JTestsException(message);
        }
        message = "Logged in: the login is step " + TestPlan.LOGIN_STEP + " of the test, after opening the site.";
        LOG.info(() -> "logged in at the test's start: " + site.origin());
    }

    /** The number the step on offer bears: the next step's, or the last step's while its expected result is awaited. */
    private int proposalNumber() {
        return stepNumber(guide.steps().size() - (guide.isExpecting() ? 1 : 0));
    }

    /** The number a step of the test bears: the plan's rule, opening the site step 1, its login step 2 when it has one. */
    private int stepNumber(int index) {
        return guide.plan().stepNumber(index);
    }

    /** The site forgotten: the browser closed, the login and the connection gone; the test stays, its browser to go back to. */
    private void forget() {
        endDemo();
        site.forget();
        ready = false;
        afterLogin = AfterLogin.NOTHING;
        guide.dropProposal();
        message = "";
    }

    /** Before the page is read again: a frame left over must not be in the snapshot, nor stop a step. */
    private void clearHighlightQuietly() {
        try {
            if (site.isOpen()) site.browser().clearHighlight();
        } catch (BrowserException ignored) {
            // the page changed under the frame: there is nothing left to clear
        }
    }

    /** The demo's window brought in front of the others, for the person to watch it; a window that cannot come says nothing. */
    private void windowToFront() {
        try {
            if (site.isOpen()) site.browser().bringToFront();
        } catch (BrowserException ignored) {
            // the desktop keeps the window where it is: the demo plays all the same
        }
    }

    /** The demo ended, and its play with it. */
    private void endDemo() {
        player.stop();
        demo.stop();
    }

    /** A step of the demo played, under the lock: whether there is another to play. */
    private boolean playStep() {
        try {
            message = demo.next(site);
        } catch (JTestsException failure) {
            message = failure.getMessage();
            return false;
        }
        if (demo.isOver()) return false;
        publish();
        return true;
    }

    private GuideState publish() {
        TestPlan test = guide.plan();
        String source = guide.hasSteps() ? PlaywrightTestWriter.write(test) : "";
        GuideState.TestLogin login = test.hasLogin() ? new GuideState.TestLogin(test.loginSteps(), test.loggedInByHand(), guide.isLoginAdded()) : null;
        URI address = guide.hasTest() ? guide.url() : site.url();
        state = new GuideState(guide.hasTest() ? guide.siteId() : site.siteId(), site.connection(), address == null ? "" : address.toString(), message,
                guide.testName(), guide.request(), login, test.steps(), test.firstStepNumber(), guide.proposal(),
                guide.proposal() == null ? 0 : proposalNumber(), guide.isExpecting(), guide.finished(), test.checks(), source, ready,
                demo.state(player.isPlaying()), site.isShown(), chat.entries(), working || draining);
        return state;
    }
}
