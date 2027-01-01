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

import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Logger;
import java.util.stream.IntStream;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.WebAddress;
import org.jtools.jtests.core.build.chat.ChatCommand;
import org.jtools.jtests.core.build.chat.ChatReader;
import org.jtools.jtests.core.movie.Ffmpeg;
import org.jtools.jtests.core.movie.MovieFormat;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.Browsers;
import org.jtools.jtests.core.port.LanguageModel.ModelException;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.prompt.EditPrompt;
import org.jtools.jtests.core.prompt.PagePrompt;
import org.jtools.jtests.core.script.JUnitTestWriter;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.InvalidStepException;
import org.jtools.jtests.core.step.NextStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.StepJson;
import org.jtools.jtests.core.step.StepParser;
import org.jtools.jtests.core.step.ValueReplacement;

/**
 * Build: one test at a time, new or loaded, built out of sight step by step ({@link TestBuilder}, steered by the
 * {@link StepOutcome} each move returns) and played in a window ({@link DemoControl}). The site is opened only when it
 * must be: choosing a test never acts on it. The user's messages are the {@link Conversation}'s. Every operation holds
 * the same lock, except closing the browser, which never waits; {@link #state()} answers at once with the state the
 * last one left.
 */
public final class BuildSession {

    /** The longest pause before each step of a demo played to its end. */
    public static final Duration MAX_PLAY_PAUSE = Duration.ofSeconds(10);
    private static final Logger LOG = Logger.getLogger(BuildSession.class.getName());
    /** While the user shows the test what to do in the window ({@link #startShowing}). */
    private volatile boolean showing;

    /** A test to save, and the site it was made on — both read at once, under the lock. */
    public record TestToSave(String siteId, TestPlan test) {}

    /** What waits for the user's login by hand. */
    private enum AfterLogin { NOTHING, START_THE_TEST, PLAY_THE_STEPS }

    private final Supplier<LanguageModel> models;
    private final Object lock = new Object();
    private final SiteConnection site;
    private final TestDraft draft = new TestDraft();
    private final ChatLog chat = new ChatLog();
    private final DemoControl demo;
    private Said message = Said.NOTHING;
    private volatile BuildState state;
    /** Whether the browser is where the test's last step left it: the model can go on from there. */
    private boolean ready;
    private AfterLogin afterLogin = AfterLogin.NOTHING;

    /**
     * A value just replaced, until the steps are played again: the test before it, null once edited since; the steps
     * changed; the user's words.
     */
    private record Replacement(TestPlan before, List<PlanStep> steps, String request) {
        Replacement edited() { return new Replacement(null, steps, request); }
    }

    /** The last value replaced, its steps not played since; null when there is none. */
    private Replacement replacement;
    /**
     * The conversation that works on the user's messages about this session's test: whether it is at work shows in
     * the state, and holds up a change of test. Null for a session used without one.
     */
    private volatile Conversation conversation;

    /** The sites' maps — none until the program gives them —: read for the model, and what the steps show added. */
    private final MapLearner learner;
    /** The pages this session has seen, to tell where a navigation landed. */
    private PagesSeen pagesSeen;
    /** The checks that did not hold when Build last did them, and why ({@link FailingChecks}). */
    private final FailingChecks failingChecks;

    /** {@code models} gives the model the user chose, or refuses when there is none. */
    public BuildSession(Browsers browsers, Supplier<LanguageModel> models) {
        this.site = new SiteConnection(browsers, this::sayWhileOpening);
        // the login given for the site worked on, read without the lock, as the chat is: known before the site is opened
        site.scrubAlso(() -> {
            Conversation talking = conversation;
            BuildState now = state;
            return talking == null || now == null ? Credentials.none() : talking.loginOf(now.siteId());
        });
        this.learner = new MapLearner(site);
        this.failingChecks = new FailingChecks(site::scrub);
        this.models = models;
        this.demo = new DemoControl(lock, site, said -> message = said, this::publish);
        publish();
    }

    public BuildState state() { return state; }

    /**
     * Where the model's questions take a site's map from — its part for each step, and the pages a "navigate" may go
     * to —, and where what the steps show of the site is added.
     */
    public void useSiteMaps(BuildMaps maps) { learner.use(maps); }

    /** The conversation that works on the user's messages about this session's test: one, set as it is made. */
    void attach(Conversation conversation) { this.conversation = conversation; }

    /**
     * Opens a site out of sight and logs in with its credentials, which stay in memory only; empty ones, no login. A
     * login JTests cannot do is left to the user, in a window. The test worked on is put aside.
     */
    public BuildState connect(String siteId, String address, Credentials siteLogin) {
        synchronized (lock) {
            endShowing();
            demo.end();
            draft.clear();
            replacement = null;
            failingChecks.forget();
            openSite(siteId, WebAddress.parse(address), siteLogin, false);
            LOG.info(() -> "connected to " + site.origin() + ": " + site.connection().jsonName());
            return publish();
        }
    }

    /** The user has logged in by hand, in the window: what waited for it goes on — the new test starts, or its steps are played. */
    public BuildState confirmLoggedIn() {
        synchronized (lock) {
            try {
                site.confirmLoggedIn();
                message = Said.of("session.loggedInByHand");
                AfterLogin next = afterLogin;
                afterLogin = AfterLogin.NOTHING;
                if (next == AfterLogin.START_THE_TEST) startHere(draft.testName(), draft.siteId(), draft.request(), Credentials.none());
                if (next == AfterLogin.PLAY_THE_STEPS) playTheStepsOutOfSight();
            } catch (BrowserException failure) {
                throw site.failure(failure);
            }
            return publish();
        }
    }

    /** Closes the browser at once — a model's answer awaited then fails at its next step —; the test stays. */
    public BuildState disconnect() {
        site.closeNow();
        synchronized (lock) {
            forgetSite();
            return publish();
        }
    }

    /**
     * Starts a new test of that name for what the user asks: the site opened anew out of sight and logged in with
     * {@code siteLogin}, the site's login given this session. A page that asks for a login the test does not have yet
     * is logged in first, and that login becomes step 2, after opening the site; without one, the user is asked for it.
     * Nothing is kept until the first step is.
     */
    public BuildState newTest(String siteId, String address, String name, String asked, Credentials siteLogin) {
        if (asked == null || asked.isBlank()) throw new JTestsException(Said.of("chat.sayWhat"));
        synchronized (lock) {
            endShowing();
            demo.end();
            draft.clear();
            replacement = null;
            failingChecks.forget();
            URI url = WebAddress.parse(address);
            try {
                openSite(siteId, url, siteLogin, false);
                if (site.connection() == Connection.LOGIN_BY_HAND) {
                    draft.begin(name, siteId, asked.strip(), site.url(), site.origin(), List.of(), false, null);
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

    /** The new test kept, nothing asked of it yet, when its start failed: Build still works on it. */
    private void keepTheNewTest(String name, String siteId, URI url) {
        if (!draft.hasTest()) {
            draft.begin(name, siteId, "", url, WebAddress.originOf(url), List.of(), false, null);
            publish();
        }
    }

    /** Works on a saved test, as its plan says: its steps shown at once, the site left as it is until it is needed. */
    public BuildState loadTest(String siteId, TestPlan plan) {
        synchronized (lock) {
            refuseWhileWorking();
            endShowing();
            demo.end();
            draft.load(siteId, plan);
            replacement = null;
            failingChecks.forget();
            ready = false;
            afterLogin = AfterLogin.NOTHING;
            message = Said.NOTHING;
            beginTheChatAgain();
            return publish();
        }
    }

    /** A new test of that name, nothing asked of it yet: the site is opened, and the test begun, on its first request. */
    public BuildState createTest(String siteId, String address, String name) {
        synchronized (lock) {
            refuseWhileWorking();
            endShowing();
            demo.end();
            site.clearHighlightQuietly();
            replacement = null;
            URI url = WebAddress.parse(address);
            draft.begin(name, siteId, "", url, WebAddress.originOf(url), List.of(), false, null);
            ready = false;
            afterLogin = AfterLogin.NOTHING;
            message = Said.NOTHING;
            beginTheChatAgain();
            return publish();
        }
    }

    /** A line of the conversation, scrubbed of the credentials. */
    public BuildState addToChat(ChatEntry.Kind kind, Said said) {
        synchronized (lock) {
            chat.add(kind, said.scrubbed(this::scrub));
            return publish();
        }
    }

    /** A line of the conversation with what the page offers under it, both scrubbed of the credentials. */
    BuildState addToChat(ChatEntry.Kind kind, Said said, ChatEntry.Offer offer) {
        synchronized (lock) {
            chat.add(new ChatEntry(kind, said.scrubbed(this::scrub), scrubbed(offer)));
            return publish();
        }
    }

    /**
     * {@link #addToChat(ChatEntry.Kind, Said, ChatEntry.Offer)} without the lock, while the builder works: see
     * {@link #addToChatAtOnce(ChatEntry.Kind, Said)}.
     */
    BuildState addToChatAtOnce(ChatEntry.Kind kind, Said said, ChatEntry.Offer offer) {
        chat.add(new ChatEntry(kind, said.scrubbed(this::scrub), scrubbed(offer)));
        return withTheChatNow();
    }

    private ChatEntry.Offer scrubbed(ChatEntry.Offer offer) {
        return offer == null ? null : new ChatEntry.Offer(offer.mode(), scrub(offer.text()), offer.send());
    }

    /**
     * What a question in the chat is answered from, read under the lock: the page open in the browser — its address
     * and accessibility tree, scrubbed —, empty when the site is not open or the page cannot be read; and the site's
     * map, as its file says it.
     */
    QuestionSources questionSources() {
        synchronized (lock) {
            String map = draft.siteId() == null || draft.siteId().isEmpty() ? "" : learner.maps().text(draft.siteId());
            if (!site.isOpen()) return new QuestionSources("", "", map);
            try {
                Browser.PageSnapshot page = site.browser().snapshot();
                return new QuestionSources(site.scrub(page.url()), site.scrub(page.ariaTree()), map);
            } catch (BrowserException unreadable) {
                String why = site.scrub(String.valueOf(unreadable.getMessage()));
                LOG.info(() -> "page not read for a question: " + why);
                return new QuestionSources("", "", map);
            }
        }
    }

    /** The page open (its address, its accessibility tree) and the site's map's text; each empty when there is none. */
    record QuestionSources(String pageAddress, String page, String map) {}

    /** The model chosen: refused, saying why, when none is. */
    LanguageModel model() { return models.get(); }

    /** Refused, saying to choose a model, when none is: before a message that needs one is set to work. */
    void requireModel() { models.get(); }

    /** Words said as they are — the user's, or a sentence not yet translated — as a line of the conversation. */
    public BuildState addToChat(ChatEntry.Kind kind, String text) {
        return addToChat(kind, Said.asIs(text));
    }

    /**
     * The user's words handed to the builder, under the lock: refused while the conversation works already, and
     * without a test; a demo under way ended; then {@code atWork} marks the conversation at work, and the words are
     * said in the chat — the state published says both.
     */
    BuildState handToTheBuilder(Said said, Runnable atWork) {
        return handToTheBuilder(said, atWork, true);
    }

    /** {@link #handToTheBuilder(Said, Runnable)}, a demo under way left as it is unless {@code endTheDemo}: a question does not end it. */
    BuildState handToTheBuilder(Said said, Runnable atWork, boolean endTheDemo) {
        synchronized (lock) {
            refuseWhileWorking();
            if (!draft.hasTest()) throw new JTestsException(Said.of("chat.chooseTest"));
            if (endTheDemo) demo.end();
            atWork.run();
            chat.add(ChatEntry.Kind.USER, said.scrubbed(this::scrub));
            return publish();
        }
    }

    /** The state published again, under the lock: once the conversation has finished, it says it no longer works. */
    BuildState publishAgain() {
        synchronized (lock) {
            return publish();
        }
    }

    /**
     * A line of the conversation added at once, scrubbed of the credentials, never waiting for the lock the builder may
     * hold: the state as the last operation left it, with the chat as it is now.
     */
    BuildState addToChatAtOnce(ChatEntry.Kind kind, Said said) {
        chat.add(kind, said.scrubbed(this::scrub));
        return withTheChatNow();
    }

    /** A line said by the operation that holds the lock, before it ends: published at once, the test shown as it was. */
    private void sayWhileOpening(Said said) {
        chat.add(ChatEntry.Kind.INFO, said.scrubbed(this::scrub));
        state = withTheChatNow();
    }

    BuildState addToChatAtOnce(ChatEntry.Kind kind, String text) {
        return addToChatAtOnce(kind, Said.asIs(text));
    }

    /** That text with the site's credentials taken out: see {@link SiteConnection#scrub}. */
    String scrub(String text) { return site.scrub(text); }

    /** The state as the last operation left it, with the conversation as it is now: read without the lock. */
    BuildState withTheChatNow() {
        BuildState last = state;
        return new BuildState(last.siteId(), last.connection(), last.url(), last.said(), last.testName(), last.request(), last.login(),
                last.steps(), last.firstStepNumber(), last.checks(), last.testSource(), last.ready(), last.demo(), last.windowShown(),
                chat.entries(), conversationBusy(), showing, last.movie(), last.failingChecks());
    }

    /** What the model works on now: one step of what the message asks. */
    void askFor(String step) {
        synchronized (lock) {
            draft.ask(step);
        }
    }

    /** Whether the steps are not played again before more are added: a test logged in by hand, whose login is done. */
    boolean keepsTheBrowser() {
        synchronized (lock) {
            return ready && draft.plan().loginByHand();
        }
    }

    /** Refused while the conversation works on a message: a change of test, a demo, another message's work. */
    private void refuseWhileWorking() {
        Conversation talk = conversation;
        if (talk != null) talk.refuseWhileWorking();
    }

    /** Whether the conversation is at work, on a message or taking the enqueued ones: the state says so to the page. */
    private boolean conversationBusy() {
        Conversation talk = conversation;
        return talk != null && talk.isBusy();
    }

    /** The chat begun again, on another test or on none: its lines cleared, the message that waited for the login forgotten. */
    private void beginTheChatAgain() {
        chat.clear();
        Conversation talk = conversation;
        if (talk != null) talk.forgetTheWaiting();
    }

    boolean isFresh() {
        synchronized (lock) {
            return draft.isFresh();
        }
    }

    /** The new test begun on its first request: the site opened anew out of sight and logged in. */
    BuildState beginOnFirstRequest(String request, Credentials siteLogin) {
        String name, siteId;
        URI address;
        synchronized (lock) {
            name = draft.testName();
            siteId = draft.siteId();
            address = draft.url();
        }
        return newTest(siteId, address.toString(), name, request, siteLogin);
    }

    /**
     * The step at {@code index}, and those after it, taken out, and the browser taken where the step before it left
     * the page, for the model to find what replaces it: the steps taken out, to put back after it.
     */
    List<PlanStep> cutForChange(int index, String instruction, Credentials siteLogin) {
        synchronized (lock) {
            List<PlanStep> taken = draft.cut(index);
            // the steps played may follow the site onto another origin: those taken out follow it too
            URI before = draft.origin();
            draft.ask(instruction);
            ready = false;
            try {
                goToTheLastStep(siteLogin);
                if (!ready) throw new JTestsException(message);
            } catch (RuntimeException failed) {
                draft.append(draft.onTheOriginNow(taken, before));
                publish();
                throw failed;
            }
            publish();
            return draft.onTheOriginNow(taken, before);
        }
    }

    /**
     * The step at {@code index}, and those after it, taken out, the browser taken where the step before it left the
     * page, and the step's action done again, out of sight: the model is then asked for its expected result, from what
     * it changes on the page, as when it was first added. The steps taken out, the step as it was first, to put back.
     */
    List<PlanStep> cutForCheck(int index, String request, Credentials siteLogin) {
        synchronized (lock) {
            List<PlanStep> taken = cutForChange(index, request, siteLogin);
            draft.askForCheck(request);
            draft.propose(taken.getFirst().action());
            try {
                performAction();
            } catch (RuntimeException failed) {
                draft.dropProposal();
                draft.append(taken);
                publish();
                throw failed;
            }
            return taken;
        }
    }

    /**
     * After a check found again, the next step to check reached without playing the test from its start: the {@code
     * between} steps held out first played on from where the browser is — a check never changes the page — and put
     * back, then the step after them done again, out of sight, for the model to find its check. The steps still held
     * out, that step first, to put back. A step that no longer works puts back every step held, and says so.
     */
    List<PlanStep> advanceForCheck(List<PlanStep> held, int between, String request) {
        synchronized (lock) {
            if (draft.isExpecting()) draft.skipExpected();
            draft.dropProposal();
            int played = 0;
            try {
                Browser browser = site.loggedInBrowser();
                for (; played < between; played++) {
                    PlanStep step = held.get(played);
                    playWhileBuilding(browser, step);
                    draft.append(List.of(step));
                }
                List<PlanStep> taken = List.copyOf(held.subList(between, held.size()));
                draft.askForCheck(request);
                draft.propose(taken.getFirst().action());
                performAction();
                return taken;
            } catch (BrowserException failure) {
                int number = stepNumber(draft.steps().size());
                putTheHeldBack(held.subList(played, held.size()));
                throw new JTestsException(Said.of("session.noLongerWorks", number, site.scrub(failure.getMessage())));
            } catch (RuntimeException failed) {
                putTheHeldBack(held.subList(played, held.size()));
                throw failed;
            }
        }
    }

    private void putTheHeldBack(List<PlanStep> held) {
        draft.dropProposal();
        draft.append(held);
        ready = false;
        publish();
    }

    /**
     * A value replaced in every step that types it, chooses it or checks it, and in the explanations: the indexes of
     * the steps changed, each read again with the checks a step from a file goes through. Refused when the new value is
     * the site's login, or a stand-in for it: a test never holds one. What a field then takes is known on the page only:
     * each value typed is written its field's way when the steps are next played ({@link #asItsFieldTakesIt}).
     * {@code request}: the user's words, whose language says how a date reads.
     */
    List<Integer> replaceValue(String from, String to, String request) {
        synchronized (lock) {
            if (!site.scrub(to).equals(to) || BrowserStep.holdsAPlaceholder(to) || BrowserStep.holdsAPlaceholder(from)) {
                throw new JTestsException(Said.of("session.valueIsLogin"));
            }
            if (draft.isExpecting()) draft.skipExpected();
            draft.dropProposal();
            List<Integer> changed = new ArrayList<>();
            List<PlanStep> steps = draft.steps();
            TestPlan before = draft.plan();
            for (int i = 0; i < steps.size(); i++) {
                PlanStep step = steps.get(i);
                PlanStep now = new PlanStep(checkedAgain(ValueReplacement.replaced(step.action(), from, to)),
                        step.expected() == null ? null : checkedAgain(ValueReplacement.replaced(step.expected(), from, to)));
                if (!now.equals(step)) {
                    draft.replace(i, now);
                    changed.add(i);
                }
            }
            replacement = changed.isEmpty() ? null : new Replacement(before, changed.stream().map(draft.steps()::get).toList(), request);
            if (!changed.isEmpty()) ready = false;
            publish();
            return changed;
        }
    }

    /**
     * A step whose value was just replaced, that value written the way its field takes it, as a new step's is: a date
     * field is left empty, with no error, by any other. One it cannot take has the test put back as it was, saying why.
     */
    private PlanStep asItsFieldTakesIt(Browser browser, int index, PlanStep step) throws BrowserException {
        BrowserStep action = step.action();
        if (replacement == null || action.action() != StepAction.FILL || !replacement.steps().contains(step)) return step;
        String value;
        try {
            // a date written the field's way already is the one meant: only figures are read by the user's language
            value = FieldValue.of(action.value(), browser.kindOf(action.target()), action.value().matches("\\d{4}-.*") ? "" : replacement.request());
        } catch (InvalidStepException unfit) {
            throw putBackAsItWas(Said.of("session.fieldRefuses", stepNumber(index), action.value()));
        } catch (JTestsException twoDates) {
            throw putBackAsItWas(twoDates.said());
        }
        if (value.equals(action.value())) return step;
        BrowserStep expected = step.expected();
        boolean checksIt = expected != null && expected.action() == StepAction.EXPECT_VALUE && action.value().equals(expected.value());
        PlanStep fitted = new PlanStep(withValue(action, value), checksIt ? withValue(expected, value) : expected);
        draft.replace(index, fitted);
        return fitted;
    }

    private static BrowserStep withValue(BrowserStep step, String value) {
        return new BrowserStep(step.action(), step.target(), value, step.caption());
    }

    private JTestsException putBackAsItWas(Said why) {
        // edited since: its edits are kept, and the step refused at each play until it is changed
        if (replacement.before() == null) return new JTestsException(why);
        draft.load(draft.siteId(), replacement.before());
        replacement = null;
        ready = false;
        message = Said.NOTHING;
        publish();
        return new JTestsException(Said.sentences(why, Said.of("session.valuePutBack")));
    }

    /** A step changed by the user's words, read again as a stored one: the value's length, the caption's. */
    private BrowserStep checkedAgain(BrowserStep step) {
        try {
            return StepParser.stored(StepJson.of(step), draft.origin());
        } catch (InvalidStepException refused) {
            throw new JTestsException(Said.of("session.valueRefused", refused.getMessage()));
        }
    }

    /** Copies of steps put at {@code index}: the browser no longer where the test's last step leaves it. */
    void insertCopies(int index, List<PlanStep> copies) {
        synchronized (lock) {
            if (draft.isExpecting()) draft.skipExpected();
            draft.dropProposal();
            draft.insert(index, copies);
            ready = false;
            publish();
        }
    }

    /** The step at {@code index} as it was: none of the expected results the model proposed held. */
    void restoreStep(int index, PlanStep step) {
        synchronized (lock) {
            if (draft.isExpecting()) draft.skipExpected();
            draft.replace(index, step);
            publish();
        }
    }

    /**
     * The change of the test's steps a sentence asks, as the model reads it ({@link EditReader}), told the test's steps
     * as they stand, scrubbed; the browser is not used. Read without the lock.
     */
    Optional<ChatCommand> translate(String sentence) {
        BuildState now = state;
        try {
            return EditReader.read(models.get(), site.scrub(sentence), site.scrub(EditPrompt.steps(now.firstStepNumber(), now.steps())), now);
        } catch (ModelException failure) {
            throw site.failure(failure);
        }
    }

    /** The steps taken out put back after the one that replaced the first of them. */
    BuildState putBack(List<PlanStep> after) {
        synchronized (lock) {
            if (draft.isExpecting()) draft.skipExpected();
            draft.dropProposal();
            draft.append(after);
            ready = false;
            return publish();
        }
    }

    /** The browser taken where the test's last step leaves it, every step played out of sight: a step that fails says so. */
    BuildState playToTheEnd(Credentials siteLogin) {
        synchronized (lock) {
            goToTheLastStep(siteLogin);
            return publish();
        }
    }

    /** Whether the user shows the test what to do in the window: their actions become its steps. */
    boolean isShowing() { return showing; }

    /**
     * Starts showing: the browser taken where the test's last step leaves it, in a window the user acts in — the site
     * opened anew there, logged in, every step played; a new test begun there, as its first request would be —, then
     * each thing the user does there told to {@code shown}, on the browser's thread. Refused when the program opens no
     * window ({@code --headless}), or the login waits for the user.
     */
    BuildState startShowing(Credentials siteLogin, Consumer<Browser.Shown> shown) {
        synchronized (lock) {
            if (showing) return publish();
            demo.end();
            // a window already where the last step leaves it — the user logged in by hand there — is the one shown in
            if (!(ready && site.isShown()) && !draft.hasSteps() && !draft.plan().hasLogin()) {
                String name = draft.testName(), siteId = draft.siteId();
                openSite(siteId, draft.url(), siteLogin, true);
                if (site.connection() == Connection.LOGIN_BY_HAND) {
                    draft.begin(name, siteId, "", site.url(), site.origin(), List.of(), false, null);
                    afterLogin = AfterLogin.START_THE_TEST;
                    throw new JTestsException(Said.of("show.logInFirst"));
                }
                try {
                    startHere(name, siteId, "", siteLogin);
                } catch (BrowserException failure) {
                    throw site.failure(failure);
                }
            } else if (!(ready && site.isShown())) {
                goToTheLastStep(siteLogin, true);
            }
            if (site.connection() == Connection.LOGIN_BY_HAND) throw new JTestsException(Said.of("show.logInFirst"));
            Browser browser = site.browser();
            if (!browser.hasWindow()) throw new JTestsException(Said.of("show.noWindow"));
            try {
                browser.bringToFront();
                browser.startShowing(shown);
            } catch (BrowserException failure) {
                throw site.failure(failure);
            }
            showing = true;
            return publish();
        }
    }

    /**
     * A thing the user did in the window, added as the test's last step: its number. Refused, nothing added, when every
     * target finds several elements, or the step fails the checks ({@link ShownSteps#step}).
     */
    int addShown(Browser.Shown shown) {
        synchronized (lock) {
            if (!showing) throw new JTestsException(Said.of("show.notShowing"));
            Browser browser = site.browser();
            BrowserStep step = ShownSteps.step(shown, target -> {
                try {
                    return browser.count(target);
                } catch (BrowserException gone) {
                    // the page cannot be asked: this target is not chosen
                    return -1;
                }
            }, site::scrub, draft.origin());
            draft.append(List.of(PlanStep.of(step)));
            // the browser is where the step leaves it: the user did it there
            ready = true;
            publish();
            return draft.plan().firstStepNumber() + draft.plan().steps().size() - 1;
        }
    }

    /**
     * Stops showing once what the user did is all told — the field they were typing in a step too —, out of the lock,
     * which each step told takes: the window stays, the steps shown with it.
     */
    BuildState stopShowing() {
        Browser browser;
        synchronized (lock) {
            if (!showing) return publish();
            browser = site.isOpen() ? site.browser() : null;
        }
        try {
            if (browser != null) browser.finishShowing();
        } catch (BrowserException gone) {
            // the window is closed: nothing more to tell
        }
        synchronized (lock) {
            showing = false;
            return publish();
        }
    }

    /** No longer told what the user does: another test, none worked on, the site opened anew or forgotten. */
    private void endShowing() {
        if (!showing) return;
        showing = false;
        try {
            site.browser().stopShowing();
        } catch (JTestsException gone) {
            // the browser is closed: nothing records there
        }
    }

    /** Works on no test. */
    public BuildState clearTest() {
        synchronized (lock) {
            refuseWhileWorking();
            endShowing();
            beginTheChatAgain();
            demo.end();
            site.clearHighlightQuietly();
            draft.clear();
            replacement = null;
            failingChecks.forget();
            ready = false;
            afterLogin = AfterLogin.NOTHING;
            message = Said.NOTHING;
            return publish();
        }
    }

    /**
     * Steps to add after the test's steps: every step played again first, from the start — the site opened anew out
     * of sight, logged in —, so that the model goes on from where they truly leave the page; a step that no longer
     * works stops it there. A login by hand already done is kept, with the browser: the person is not asked again.
     */
    public BuildState askMore(String more, Credentials siteLogin) {
        if (more == null || more.isBlank()) throw new JTestsException(Said.of("session.sayNext"));
        synchronized (lock) {
            if (!draft.hasTest()) throw new JTestsException(Said.of("session.chooseTest"));
            demo.end();
            message = Said.NOTHING;
            if (!keepsTheBrowser()) goToTheLastStep(siteLogin);
            // a login by hand first: the user says it again once logged in
            if (ready) draft.askMore(more.strip());
            return publish();
        }
    }

    /** A saved test whose steps were edited: its steps as they are now, the step now at {@code i} at {@code from.get(i)} before. */
    public BuildState showEditedPlan(TestPlan plan, List<Integer> from) {
        synchronized (lock) {
            boolean sameSteps = from.size() == draft.steps().size()
                    && IntStream.range(0, from.size()).allMatch(i -> from.get(i) == i);
            draft.load(draft.siteId(), plan);
            if (replacement != null) replacement = replacement.edited();
            // only the captions changed: the browser is where it was; otherwise the steps are played again first
            ready = ready && sameSteps;
            message = Said.NOTHING;
            return publish();
        }
    }

    /**
     * Asks the model for the next step from the page as it is now, checks it (closed set, one element, the site's
     * origin) and frames it on the page; or ends when the model says the request is fulfilled. While the last step awaits
     * its expected result, that check is asked for instead, and the step is kept without one when none comes. Public,
     * as {@link #performProposal} and {@link #skipExpected} are, for the tests that build step by step in a real browser.
     */
    public StepOutcome.Offer proposeNext() {
        synchronized (lock) {
            if (!draft.hasTest()) throw new JTestsException(Said.of("session.chooseTest"));
            if (!ready) throw new JTestsException(Said.of("session.sayNextPlayed"));
            Browser browser = site.loggedInBrowser();
            LanguageModel model = models.get();
            message = Said.NOTHING;
            site.clearHighlightQuietly();
            StepOutcome.Offer offer;
            try {
                StepOutcome.CheckedItself itself = checkItsFieldAlone(browser);
                if (itself != null) {
                    publish();
                    return itself;
                }
                StepAsker.Asked asked = StepAsker.ask(site, draft, model, learner.maps().forPrompt(draft.siteId()));
                offer = switch (asked.next()) {
                    case NextStep.Finished(String summary) -> new StepOutcome.Finished(draft.finish(summary));
                    case NextStep.Proposed(BrowserStep step) -> {
                        int number = proposalNumber();
                        browser.highlight(step, number);
                        draft.propose(step);
                        LOG.info(() -> "step " + number + " proposed by " + model.describe() + ": " + step.action().jsonName());
                        yield draft.isExpecting() ? new StepOutcome.Check(step, number)
                                : new StepOutcome.Action(step, number, WordsOnThePage.unnamed(step, draft.goal(), asked.elements()));
                    }
                    case NextStep.Refused(String lastRefusal) -> {
                        if (!draft.isExpecting()) {
                            throw new JTestsException(Said.of("session.noStep", asked.tries(), lastRefusal));
                        }
                        // an expected result never holds the test up: the step goes on with JTests' own check, or without one
                        int number = proposalNumber();
                        boolean checkAsked = draft.isCheckAsked();
                        draft.skipExpected();
                        // a check the user asked for is never replaced by another
                        BrowserStep own = checkAsked ? null : keepFieldCheck(browser);
                        if (own != null) yield new StepOutcome.CheckedItself(own, number);
                        message = Said.of("session.noExpectedFound", number);
                        yield new StepOutcome.NoExpected(message);
                    }
                };
            } catch (ModelException | BrowserException failure) {
                throw site.failure(failure);
            }
            publish();
            return offer;
        }
    }

    /** Does what is on offer: the action ({@link #performAction}), or the check of the last step's result ({@link #performCheck}). */
    public StepOutcome performProposal() {
        synchronized (lock) {
            return draft.isExpecting() ? performCheck() : performAction();
        }
    }

    /** The action on offer done by the browser: it joins the test, and waits for its expected result. */
    StepOutcome.Added performAction() {
        synchronized (lock) {
            Browser browser = site.loggedInBrowser();
            if (draft.proposal() == null) throw new JTestsException(Said.of("session.noStepOnOffer"));
            if (draft.isExpecting()) throw new IllegalStateException("A check is on offer, not an action.");
            message = Said.NOTHING;
            Browser.PageSnapshot before;
            try {
                browser.clearHighlight();
                before = browser.snapshot();
                draft.pageBefore(site.scrub(before.ariaTree()));
                pagesSeen().saw(before.url(), site.scrub(before.ariaTree()));
                // a check the line asks for is kept even when it does not hold; anything else that fails is refused
                playWhileBuilding(browser, draft.proposal(), draft.proposal().action().isCheck() && ChatReader.asksToVerify(draft.goal()));
            } catch (BrowserException failure) {
                throw site.failure(failure);
            }
            Said landing = draft.proposal().action() == StepAction.NAVIGATE ? landing(browser) : Said.NOTHING;
            Said failsNow = failingChecks.of(draft.proposal());
            draft.accept();
            publish();
            return new StepOutcome.Added(draft.last(), stepNumber(draft.steps().size() - 1), landing, failsNow);
        }
    }

    /**
     * A step of the test done again while Build works on it: a check — a check step, or an expected result — that
     * does not hold is noted and stepped over (see below); an action that fails stops there.
     */
    private void playWhileBuilding(Browser browser, PlanStep step) throws BrowserException {
        playWhileBuilding(browser, step.action(), step.action().action().isCheck());
        if (step.expected() != null) playWhileBuilding(browser, step.expected(), true);
    }

    /**
     * A statement of the test done while Build works on it. A check {@code keptFailing} that does not hold is kept,
     * noted with why, and stepped over — it never changes the page, the steps after it can be built —: the test
     * validates the site, and fails there when run until the site does what it says. Any other statement that fails
     * stops there.
     */
    private void playWhileBuilding(Browser browser, BrowserStep statement, boolean keptFailing) throws BrowserException {
        String from = learner.address(browser);
        if (keptFailing) {
            try {
                browser.perform(statement);
                failingChecks.held(statement);
            } catch (BrowserException doesNotHold) {
                failingChecks.failed(browser, statement);
                return;
            }
        } else {
            browser.perform(statement);
        }
        learner.after(draft.siteId(), browser, from, statement);
    }

    /** The pages seen on the site of this session: those of another are forgotten. */
    private PagesSeen pagesSeen() {
        if (pagesSeen == null || !pagesSeen.origin().equals(site.origin())) pagesSeen = new PagesSeen(site.origin());
        return pagesSeen;
    }

    /** Where the navigation just done landed, when it is not a page of its own ({@link PagesSeen#landing}); nothing otherwise. */
    private Said landing(Browser browser) {
        try {
            Browser.PageSnapshot after = browser.snapshot();
            return pagesSeen().landing(after.url(), site.scrub(after.title()), site.scrub(after.ariaTree()), StepAsker.firstPage(draft.plan()));
        } catch (BrowserException | RuntimeException unread) {
            return Said.NOTHING;
        }
    }

    /**
     * The check on offer tried on the page: it joins the last step when it holds — and when it does not, the model is
     * told why and asked for another, never more than {@link TestDraft#MAX_EXPECTED_TRIES} times: the step is then kept
     * without one. A check the user asked for joins it all the same, with why it does not hold.
     */
    StepOutcome.CheckResult performCheck() {
        synchronized (lock) {
            Browser browser = site.loggedInBrowser();
            if (draft.proposal() == null) throw new JTestsException(Said.of("session.noStepOnOffer"));
            if (!draft.isExpecting()) throw new IllegalStateException("An action is on offer, not a check.");
            message = Said.NOTHING;
            BrowserStep check = draft.proposal();
            int number = stepNumber(draft.steps().size() - 1);
            try {
                browser.clearHighlight();
                browser.perform(check);
            } catch (BrowserException doesNotHold) {
                if (draft.isCheckAsked()) {
                    // the check the user asked for says what the site should do: kept as asked, never another found instead
                    Said why = failingChecks.failed(browser, check);
                    draft.acceptExpected();
                    publish();
                    return new StepOutcome.Checked(check, number, why);
                }
                boolean again = draft.expectedFailed("The expected result " + check.describe() + " does not hold on the page: "
                        + site.scrub(doesNotHold.getMessage()) + " Propose another check of what the step changed.");
                BrowserStep own = again ? null : keepFieldCheck(browser);
                if (own != null) {
                    publish();
                    return new StepOutcome.CheckedItself(own, number);
                }
                message = again ? Said.of("session.notHeldAgain") : Said.of("session.noExpectedHeld", number);
                publish();
                return again ? new StepOutcome.NotHeld(message) : new StepOutcome.NoExpected(message);
            }
            failingChecks.held(check);
            draft.acceptExpected();
            publish();
            return new StepOutcome.Checked(check, number, Said.NOTHING);
        }
    }

    /**
     * The last step's check written without the model, when the step brought nothing new but its field: a model reads the
     * whole page to find no better. Null when there is more to check, or that check does not hold.
     */
    private StepOutcome.CheckedItself checkItsFieldAlone(Browser browser) throws BrowserException {
        if (!draft.isExpecting() || draft.isCheckAsked() || !FieldCheck.isAllThatCame(draft.pageBefore(), site.scrub(browser.snapshot().ariaTree()))) return null;
        int number = proposalNumber();
        BrowserStep own = keepFieldCheck(browser);
        return own == null ? null : new StepOutcome.CheckedItself(own, number);
    }

    /**
     * The check JTests writes itself for the last step ({@link FieldCheck}), tried on the page: joined to the step and
     * answered when it holds; else null, and the step stays without one.
     */
    private BrowserStep keepFieldCheck(Browser browser) {
        try {
            BrowserStep check = FieldCheck.of(draft.last().action(), browser, draft.goal());
            if (check == null) return null;
            browser.perform(check);
            draft.propose(check);
            draft.acceptExpected();
            return check;
        } catch (BrowserException doesNotHold) {
            // the field writes the value its own way, or the page took it away: nothing to check there
            return null;
        }
    }

    /** The last step kept without an expected result; public for the tests that build step by step in a real browser. */
    public BuildState skipExpected() {
        synchronized (lock) {
            if (!draft.isExpecting()) throw new JTestsException(Said.of("session.noneWaitsExpected"));
            site.clearHighlightQuietly();
            draft.skipExpected();
            message = Said.NOTHING;
            return publish();
        }
    }

    /** Declines the step on offer: the model is told so, and why, when it is asked for the next one. */
    void rejectProposal(String reason) {
        synchronized (lock) {
            if (draft.proposal() == null) throw new JTestsException(Said.of("session.noneToDecline"));
            draft.reject(reason);
            site.clearHighlightQuietly();
            publish();
        }
    }

    /**
     * Shows the test from its start, in a browser window, one step at a time: the site opened anew, its first step
     * highlighted. The login is a step of the demo — typed with {@code siteLogin}, the site's login given this session,
     * or done by the user when the test's login is by hand.
     */
    public BuildState startDemo(Credentials siteLogin) { return startDemo(siteLogin, null, Optional.empty(), null); }

    /**
     * {@link #startDemo(Credentials)}, filmed for a movie in {@code movie}'s format written into {@code folder}, by
     * {@code ffmpeg} — the FFmpeg in use — unless a GIF; null for none.
     */
    public BuildState startDemo(Credentials siteLogin, MovieFormat movie, Optional<Ffmpeg> ffmpeg, Path folder) {
        synchronized (lock) {
            refuseWhileWorking();
            // a demo's actions on the page would be taken as the user's
            if (showing) throw new JTestsException(Said.of("show.sayDoneFirst"));
            if (!draft.hasSteps()) throw new JTestsException(Said.of("session.nothingToShow"));
            TestPlan plan = draft.plan();
            if (!plan.loginSteps().isEmpty() && siteLogin.isEmpty()) {
                throw new LoginMissingException(Said.of("session.demoNeedsLogin"));
            }
            // refused before the window opens: no FFmpeg to write it
            Optional<Ffmpeg> writer = movie == null ? Optional.empty() : DemoFilming.writerOf(movie, ffmpeg);
            draft.dropProposal();
            ready = false;
            afterLogin = AfterLogin.NOTHING;
            try {
                demo.start(draft.siteId(), plan, siteLogin);
                if (movie != null) demo.film(movie, writer, folder);
            } catch (BrowserException failure) {
                JTestsException refused = site.failure(failure);
                forgetSite();
                publish();
                throw refused;
            }
            return publish();
        }
    }

    /** Does the demo's step shown and checks its expected result, then shows the next one ({@link DemoControl#next}). */
    public BuildState demoNext() { return demo.next(); }

    /** Plays the demo's steps one after another to its end, {@code pause} before each ({@link DemoControl#play}). */
    public BuildState playDemo(Duration pause) { return demo.play(pause); }

    /** Pauses a demo being played: the step highlighted stays, for Next or for Play all again. */
    public BuildState pauseDemo() { return demo.pause(); }

    /** Ends the demo; the browser stays where it is. */
    public BuildState stopDemo() { return demo.stop(); }

    /** What a demo's movie may be written as with that FFmpeg, the one in use: a GIF always, MP4 and WebM when it writes them. */
    public static List<MovieFormat> movieFormats(Optional<Ffmpeg> ffmpeg) { return DemoFilming.formats(ffmpeg); }


    /** The demo's movie put away from the page, once written or not; the file stays in the exports folder. */
    public BuildState forgetMovie() {
        synchronized (lock) {
            demo.forgetMovie();
            return publish();
        }
    }

    /** The demo's movie put away from the page when it is that file, deleted since: its link would lead nowhere. */
    public BuildState forgetMovie(String fileName) {
        synchronized (lock) {
            demo.forgetMovie(fileName);
            return publish();
        }
    }

    /**
     * The page's DOM as the browser holds it now — read through the browser's own connection, nothing installed in
     * the application — scrubbed of the credentials.
     */
    public Browser.PageDom readDom() {
        synchronized (lock) {
            site.requireOpen();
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
            site.requireOpen();
            LanguageModel model = models.get();
            try {
                // the step highlighted is drawn again once the screenshot is taken: the demo's, or the step on offer
                String answer = demo.isOn()
                        ? PageInspection.analyse(site, model, question, view, demo.highlighted(), demo.highlightedNumber())
                        : PageInspection.analyse(site, model, question, view, draft.proposal(), proposalNumber());
                LOG.info(() -> "page analysed from its " + view.name().toLowerCase(Locale.ROOT) + " by " + model.describe());
                return answer;
            } catch (ModelException | BrowserException failure) {
                throw site.failure(failure);
            }
        }
    }

    /**
     * The test as it stands, steps or none, to undo an order back to it — a new test's first order taken back leaves it
     * new again —; null with no test.
     */
    TestPlan planNow() {
        synchronized (lock) {
            return draft.hasTest() ? draft.plan() : null;
        }
    }

    /** A plan put back as it was — an order undone, or done again —: its steps played again before the next one is added. */
    BuildState showRestoredPlan(TestPlan plan) {
        synchronized (lock) {
            draft.load(draft.siteId(), plan);
            replacement = null;
            ready = false;
            message = Said.NOTHING;
            return publish();
        }
    }

    /** The test as it stands, to save, with its site: refused before it has a step. */
    public TestToSave testToSave() {
        synchronized (lock) {
            if (!draft.hasTest() || !draft.hasSteps()) throw new JTestsException(Said.of("session.nothingToSave"));
            return new TestToSave(draft.siteId(), draft.plan());
        }
    }

    /** The site of the test worked on; empty when there is none. */
    public String testSiteId() {
        synchronized (lock) {
            return draft.siteId();
        }
    }

    /** The program's end: the browser closed at once, never waiting for a model's answer; a movie being written, up to 10 s. */
    public void close() {
        site.closeNow();
        demo.closeMovie();
    }

    /** Opens the site anew — in a window when {@code shown}, else out of sight; a failure forgets it, the page told so. */
    private void openSite(String siteId, URI address, Credentials login, boolean shown) {
        ready = false;
        afterLogin = AfterLogin.NOTHING;
        try {
            message = site.open(siteId, address, login, shown);
        } catch (BrowserException failure) {
            JTestsException refused = site.failure(failure);
            forgetSite();
            publish();
            throw refused;
        }
    }

    /**
     * The new test started on the page the browser shows now, logged in: a page that asks for a login the test does
     * not have yet is logged in first; the page it starts from is where the browser is.
     */
    private void startHere(String name, String siteId, String request, Credentials siteLogin) throws BrowserException {
        Browser browser = site.loggedInBrowser();
        // read first: it waits for the page to settle, a login form its scripts draw included
        browser.snapshot();
        boolean loginAdded = site.testHasNoLogin() && browser.asksForLogin();
        if (loginAdded) logInFirst(siteLogin);
        URI here = URI.create(browser.snapshot().url());
        BrowserStep start = here.equals(site.url()) ? null
                : new BrowserStep(StepAction.NAVIGATE, null, site.scrub(here.toString()), "Go where the test starts.");
        draft.begin(name, siteId, request, site.url(), site.origin(), site.loginSteps(), site.loginByHand(), start);
        if (loginAdded) draft.loginAdded();
        ready = true;
    }

    /**
     * The browser taken where the test's last step leaves it: the site opened anew out of sight and logged in as the
     * test does, then its steps played. A login by hand waits for the user, in a window.
     */
    private void goToTheLastStep(Credentials siteLogin) {
        goToTheLastStep(siteLogin, false);
    }

    /** {@code inAWindow}: the site opened anew in a window the user sees, for them to show what comes next. */
    private void goToTheLastStep(Credentials siteLogin, boolean inAWindow) {
        TestPlan plan = draft.plan();
        if (!plan.loginSteps().isEmpty() && siteLogin.isEmpty()) {
            throw new LoginMissingException(Said.of("session.needsLogin"));
        }
        openSite(draft.siteId(), plan.url(), plan.loginSteps().isEmpty() ? Credentials.none() : siteLogin, plan.loginByHand() || inAWindow);
        if (plan.loginByHand()) site.askLoginByHand();
        if (site.connection() == Connection.LOGIN_BY_HAND) {
            afterLogin = AfterLogin.PLAY_THE_STEPS;
            message = Said.of("session.logInByHandToPlay");
            return;
        }
        try {
            playTheStepsOutOfSight();
        } catch (BrowserException failure) {
            throw site.failure(failure);
        }
    }

    /**
     * The test's steps played from where the login left the browser; an action that fails stops there, a check that
     * does not hold is noted and stepped over ({@link #playWhileBuilding(Browser, PlanStep)}). A site that
     * answers on another origin of its own than the test's — its address moved, then redirected — has the test follow
     * it first: the model's steps are checked against the origin it answers on, and the plan must agree with them.
     */
    private void playTheStepsOutOfSight() throws BrowserException {
        Browser browser = site.loggedInBrowser();
        if (WebAddress.sameSite(site.origin(), draft.url())) draft.followOrigin(site.origin());
        TestPlan plan = draft.plan();
        if (plan.start() != null) browser.perform(plan.start());
        for (int i = 0; i < plan.steps().size(); i++) {
            PlanStep step = plan.steps().get(i);
            int number = plan.stepNumber(i);
            try {
                playWhileBuilding(browser, asItsFieldTakesIt(browser, i, step));
            } catch (BrowserException failure) {
                throw new JTestsException(Said.of("session.noLongerWorks", number, site.scrub(failure.getMessage())));
            }
        }
        replacement = null;
        ready = true;
    }

    /** The login the page asks for, done now and put at the test's start; refused, with what to do, when there is none. */
    private void logInFirst(Credentials siteLogin) throws BrowserException {
        if (siteLogin.isEmpty()) {
            throw new LoginMissingException(Said.of("session.missingLogin", TestPlan.LOGIN_STEP));
        }
        message = site.logInHere(siteLogin);
        if (site.connection() == Connection.LOGIN_BY_HAND) {
            publish();
            throw new JTestsException(message);
        }
        message = Said.of("session.loggedIn", TestPlan.LOGIN_STEP);
        LOG.info(() -> "logged in at the test's start: " + site.origin());
    }

    /** The number the step on offer bears: the next step's, or the last step's while its expected result is awaited. */
    private int proposalNumber() {
        return stepNumber(draft.steps().size() - (draft.isExpecting() ? 1 : 0));
    }

    /** The number a step of the test bears: the plan's rule, opening the site step 1, its login step 2 when it has one. */
    private int stepNumber(int index) {
        return draft.plan().stepNumber(index);
    }

    /** The site forgotten: the browser closed, the login and the connection gone; the test stays, its browser to go back to. */
    private void forgetSite() {
        endShowing();
        demo.end();
        site.forget();
        ready = false;
        afterLogin = AfterLogin.NOTHING;
        draft.dropProposal();
        message = Said.NOTHING;
    }

    private BuildState publish() {
        TestPlan test = draft.plan();
        String source = draft.hasSteps() ? JUnitTestWriter.write(test) : "";
        BuildState.TestLogin login = test.hasLogin() ? new BuildState.TestLogin(test.loginSteps(), test.loginByHand(), draft.isLoginAdded()) : null;
        URI address = draft.hasTest() ? draft.url() : site.url();
        state = new BuildState(draft.hasTest() ? draft.siteId() : site.siteId(), site.connection(), address == null ? "" : address.toString(), message,
                draft.testName(), draft.request(), login, test.steps(), test.firstStepNumber(), test.checks(), source, ready,
                demo.state(), site.isShown(), chat.entries(), conversationBusy(), showing, demo.movie(), failingChecks.steps(test));
        return state;
    }
}
