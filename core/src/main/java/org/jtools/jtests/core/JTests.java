package org.jtools.jtests.core;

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
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.jtools.jtests.core.guide.GuideSession;
import org.jtools.jtests.core.guide.ChatCommand;
import org.jtools.jtests.core.guide.GuideState;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.port.GuidedBrowser;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.LanguageModel.ModelException;
import org.jtools.jtests.core.port.LanguageModels;
import org.jtools.jtests.core.port.ModelSettings;
import org.jtools.jtests.core.port.ModelSettingsStore;
import org.jtools.jtests.core.script.JavaNames;
import org.jtools.jtests.core.sitemap.SiteMap;
import org.jtools.jtests.core.sitemap.SiteMaps;
import org.jtools.jtests.core.workbench.PlanEdit;
import org.jtools.jtests.core.workbench.RunRecord;
import org.jtools.jtests.core.workbench.SavedTest;
import org.jtools.jtests.core.workbench.Site;
import org.jtools.jtests.core.workbench.Sites;
import org.jtools.jtests.core.workbench.Workbench;

/**
 * JTests: the one entry point to its business, for the server as for any other Java program. The language model the
 * user chose; the chat that writes a test in a browser ({@link GuideSession}); the sites, tests, suites and runs
 * ({@link Workbench}); the sites' maps ({@link SiteMaps}); and what joins them — the chat opened on a site with its
 * login, its guide saved as a test of it.
 */
public final class JTests {

    /** The application's name, as the page and the console show it. */
    public static final String NAME = "JTests";

    private final LanguageModels models;
    private final ModelSettingsStore settingsStore;
    private final GuideSession guide;
    private final Workbench workbench;
    private volatile ModelSettings modelSettings;
    private final SiteMaps siteMaps;
    /** The test the chat worked on for each site, this session only: a restart opens Build on no test. */
    private final Map<String, String> chatTests = new ConcurrentHashMap<>();

    public JTests(GuidedBrowser.Launcher browsers, LanguageModels models, ModelSettingsStore settingsStore, Workbench workbench) {
        this.models = models;
        this.settingsStore = settingsStore;
        ModelSettings saved = settingsStore.load().withApiKey("");
        // a "with model" distribution answers at once: its integrated model, until the user chooses another
        this.modelSettings = !saved.isComplete() && models.offers(ModelSettings.Provider.EMBEDDED) ? ModelSettings.embedded() : saved;
        this.guide = new GuideSession(browsers, this::model);
        this.workbench = workbench;
        guide.onIdle(this::takeTheEnqueued);
        this.siteMaps = new SiteMaps(workbench.workspace(), browsers, this::model, java.time.Clock.systemDefaultZone());
        guide.useSiteMaps(this::mapForTheModel);
    }

    /** The site's map, for the model's questions; none for a site removed meanwhile. */
    private SiteMap mapForTheModel(String siteId) {
        try {
            return siteMaps.forPrompt(workbench.sites().require(siteId));
        } catch (JTestsException gone) {
            return SiteMap.NONE;
        }
    }

    /** The sites' maps: read, analysed, their notes kept. */
    public SiteMaps siteMaps() { return siteMaps; }

    /** Starts analysing the site, out of sight, logged in with the site's login given this session when its page asks for one. */
    public void analyseSite(String siteId) {
        Site site = workbench.sites().require(siteId);
        refuseItself(site.url());
        siteMaps.analyse(site, workbench.sites().login(site.id()));
    }

    /** The test the chat worked on for that site this session loaded, when it still is, with its plan; forgotten otherwise. Whether it was loaded. */
    private boolean loadRemembered(String siteId) {
        String name = chatTests.getOrDefault(siteId, "");
        if (name.isEmpty()) return false;
        try {
            guide.loadTest(workbench.sites().require(siteId).id(), workbench.library().plan(siteId, name));
            return true;
        } catch (JTestsException gone) {
            chatTests.remove(siteId);
            return false;
        }
    }

    /** The chat on that site: the test it worked on there loaded again, when there is one; none otherwise. */
    public GuideState switchSite(String siteId) {
        Site site = workbench.sites().require(siteId);
        GuideState state = guide.state();
        if (state.siteId().equals(site.id()) && !state.testName().isEmpty()) return state;
        if (loadRemembered(site.id())) return guide.state();
        return state.testName().isEmpty() ? state : guide.clearTest();
    }

    /** The port this program serves its page on, once a request said it; 0 before. */
    private volatile int ownPort;

    /** The port this program serves its page on: what tells JTests itself from a site under test. */
    public void servedOn(int port) {
        ownPort = port;
    }

    /** Whether that address is this program's own page: on this computer, at the port it serves. */
    public boolean isItself(String address) {
        if (ownPort == 0) return false;
        try {
            URI url = WebAddress.parse(address);
            String host = url.getHost() == null ? "" : url.getHost().toLowerCase(java.util.Locale.ROOT);
            boolean here = host.equals("localhost") || host.startsWith("127.") || host.equals("[::1]") || host.equals("::1") || host.equals("0.0.0.0");
            int port = url.getPort() != -1 ? url.getPort() : "https".equals(url.getScheme()) ? 443 : 80;
            return here && port == ownPort;
        } catch (JTestsException notAnAddress) {
            return false;
        }
    }

    /**
     * Refuses to act on JTests itself: a test built, shown or run on its own page would act on this very program —
     * its page under test clicking in the chat that builds it.
     */
    public void refuseItself(String address) {
        if (isItself(address)) {
            throw new JTestsException(address + " is this JTests itself: a test built, shown or run on it acts on this very page. "
                    + "To test JTests, start another one on another port (scripts/linux/run.sh --port 8097) and add that one.");
        }
    }

    public GuideSession guide() { return guide; }

    public Workbench workbench() { return workbench; }

    /** Whether this program can give a model of that provider: the integrated one only in a "with model" distribution. */
    public boolean offers(ModelSettings.Provider provider) { return models.offers(provider); }

    /** The model chosen, without its API key. */
    public ModelSettings modelSettings() { return modelSettings.withApiKey(""); }

    public boolean apiKeySet() { return !modelSettings.apiKey().isEmpty(); }

    /**
     * Sets the model to ask. Its API key is kept in memory — the one typed, else the one set before for the same
     * provider at the same address, never sent to another — and the rest in the store. A site's login is refused as a
     * model or a key: a browser's password manager fills it into this form, and the model would receive it.
     */
    public synchronized void useModel(ModelSettings settings) {
        if (!models.offers(settings.provider())) throw new JTestsException("This JTests carries no integrated model: choose another, or take the \"with model\" version.");
        if (workbench.sites().isLogin(settings.model())) throw notASiteLogin();
        String key = keyFor(settings);
        modelSettings = settings.withApiKey(key);
        settingsStore.save(settings.withApiKey(""));
    }

    /**
     * The models the provider of these settings serves, to choose from: asked with the key typed, else the one kept for
     * the same provider at the same address.
     */
    public List<String> availableModels(ModelSettings settings) {
        if ((settings.provider() == ModelSettings.Provider.OLLAMA || settings.provider() == ModelSettings.Provider.OPENAI_COMPATIBLE)
                && settings.url().isEmpty()) {
            throw new JTestsException("Give the server's address first.");
        }
        try {
            return models.available(settings.withApiKey(keyFor(settings)));
        } catch (ModelException failed) {
            throw new JTestsException(failed.getMessage());
        }
    }

    /** Opens the chat's browser on a site, out of sight, logged in with the login given for it this session, if any. */
    public GuideState connect(String siteId) {
        Site site = workbench.sites().require(siteId);
        return guide.connect(site.id(), site.url(), workbench.sites().login(siteId));
    }

    /**
     * Works on that saved test of the site, as its plan says; an empty name, on none. A test written or edited by hand
     * has no plan: it is run in Test only.
     */
    public GuideState chooseTest(String siteId, String name) {
        if (name == null || name.isBlank()) {
            GuideState none = guide.clearTest();
            chatTests.remove(siteId);
            return none;
        }
        Site site = workbench.sites().require(siteId);
        GuideState chosen = guide.loadTest(site.id(), workbench.library().plan(site.id(), name));
        chatTests.put(site.id(), name);
        return chosen;
    }

    /** Why that name cannot be a new test of the site — not a class name, or a test's or suite's already —; null when it can. */
    public String nameRefusal(String siteId, String name) {
        String refusal = JavaNames.refusal(name == null ? "" : name.strip());
        if (refusal != null) return refusal;
        String className = name.strip();
        boolean taken = workbench.library().tests(siteId).stream().anyMatch(test -> test.name().equals(className))
                || workbench.library().suites(siteId).stream().anyMatch(suite -> suite.name().equals(className));
        return taken ? "This site already has a test or suite named " + className + "." : null;
    }

    /** A new test of the site, under that name: nothing is kept, nor is the site opened, until the chat says what it does. */
    public GuideState createTest(String siteId, String name) {
        Site site = workbench.sites().require(siteId);
        refuseItself(site.url());
        String refusal = nameRefusal(site.id(), name);
        if (refusal != null) throw new JTestsException(refusal);
        return guide.createTest(site.id(), site.url(), name.strip());
    }

    /**
     * A message of the chat about the test worked on: a simple change of its steps done at once — "remove step 3",
     * "move step 4 before step 2" —; a step changed in words, or what the test should do next, done by the builder on
     * a thread of its own, which says in the chat what it does. Every change is saved.
     */
    public GuideState chat(String message) {
        if (message == null || message.isBlank()) throw new JTestsException("Say what the test should do.");
        GuideState state = guide.state();
        if (state.testName().isEmpty()) throw new JTestsException("Choose a test, or create one, first.");
        refuseItself(state.url());
        if (guide.isWorking()) return guide.enqueue(message.strip());
        return switch (ChatCommand.read(message)) {
            case ChatCommand.Build build -> guide.build(build.request(), siteLogin(), this::keepTest);
            case ChatCommand.Change change -> guide.change(message, indexOf(state, change.number()), change.instruction(), siteLogin(), this::keepTest);
            case ChatCommand.Remove remove -> {
                int index = indexOf(state, remove.number());
                List<PlanEdit> edits = new java.util.ArrayList<>(edits(state));
                edits.remove(index);
                String caption = state.steps().get(index).action().caption().replaceAll("[.\\s]+$", "");
                yield editInChat(message, edits, "Step " + remove.number() + " removed: " + caption
                        + (index < edits.size() ? ". The steps after it are numbered one less." : "."));
            }
            case ChatCommand.LoginByHand byHand -> loginByHand(message);
            case ChatCommand.Rename rename -> {
                int index = indexOf(state, rename.number());
                List<PlanEdit> edits = new java.util.ArrayList<>(edits(state));
                PlanEdit was = edits.get(index);
                edits.set(index, new PlanEdit(was.from(), rename.caption(), was.keepExpected()));
                yield editInChat(message, edits, "Step " + rename.number() + " now reads: " + rename.caption());
            }
            case ChatCommand.Move move -> {
                int from = indexOf(state, move.number());
                int to = indexOf(state, move.target());
                List<PlanEdit> all = edits(state);
                List<PlanEdit> edits = new java.util.ArrayList<>(all);
                PlanEdit moved = edits.remove(from);
                edits.add(edits.indexOf(all.get(to)) + (move.before() ? 0 : 1), moved);
                yield editInChat(message, edits, "Step " + move.number() + " moved " + (move.before() ? "before" : "after") + " step "
                        + move.target() + ": the steps are numbered again.");
            }
        };
    }

    /**
     * The site's login, given for this session: kept in memory only. A message of the chat that stopped for want of
     * it is taken again, as if it had just been said.
     */
    public void giveLogin(String siteId, String username, String password) {
        workbench.sites().setLogin(siteId, username, password);
        if (!guide.testSiteId().equals(siteId) || guide.isWorking()) return;
        String waiting = guide.takeWaitingForLogin();
        if (waiting == null) return;
        guide.say(GuideState.ChatEntry.Kind.INFO, "The login is given: JTests goes on with your message.");
        try {
            chat(waiting);
        } catch (JTestsException refused) {
            guide.say(GuideState.ChatEntry.Kind.PROBLEM, refused.getMessage());
        }
    }

    /** The messages enqueued while the builder worked, taken in order, until one sets it to work again. */
    private void takeTheEnqueued() {
        for (String next = guide.nextQueued(); next != null; next = guide.nextQueued()) {
            try {
                chat(next);
            } catch (JTestsException refused) {
                guide.say(GuideState.ChatEntry.Kind.PROBLEM, refused.getMessage());
            }
            if (guide.isWorking()) return;
        }
    }

    /** Stops the chat's builder at once, its enqueued messages dropped. */
    public GuideState stopWork() {
        return guide.stopWork();
    }

    /** The test's steps as they are, for an edit. */
    private static List<PlanEdit> edits(GuideState state) {
        List<PlanEdit> edits = new java.util.ArrayList<>();
        for (int i = 0; i < state.steps().size(); i++) {
            edits.add(new PlanEdit(i, state.steps().get(i).action().caption(), state.steps().get(i).expected() != null));
        }
        return edits;
    }

    /** The index, in the test's steps, of the step the user numbered; refused for the login and for a step there is not. */
    private static int indexOf(GuideState state, int number) {
        if (number == TestPlan.OPEN_STEP) throw new JTestsException("Step 1 opens the site: it stays, at the address the test was made with.");
        if (state.login() != null && number == TestPlan.LOGIN_STEP) {
            throw new JTestsException("Step " + number + " is the login: select it to see how it logs in, or say “log in by hand”.");
        }
        int index = number - state.firstStepNumber();
        if (index < 0 || index >= state.steps().size()) {
            throw new JTestsException(state.steps().isEmpty() ? "The test has no step yet." : "There is no step " + number + ": the steps are "
                    + state.firstStepNumber() + " to " + (state.firstStepNumber() + state.steps().size() - 1) + ".");
        }
        return index;
    }

    /**
     * The test's login done by hand from now on — a site with a captcha, a code by text message —: JTests' login steps
     * dropped, the test pausing there, in a window, for a person to log in.
     */
    private GuideState loginByHand(String message) {
        if (guide.isWorking()) throw new JTestsException("JTests is still working on your last request: wait, or stop it.");
        guide.say(GuideState.ChatEntry.Kind.USER, message);
        GuideState state = guide.state();
        if (state.steps().isEmpty()) return guide.say(GuideState.ChatEntry.Kind.PROBLEM, "The test has no step yet: say first what it should do.");
        if (state.login() != null && state.login().byHand()) return guide.say(GuideState.ChatEntry.Kind.INFO, "The login is already by hand.");
        GuideSession.GuideToSave current = guide.testToSave();
        TestPlan plan = current.test();
        TestPlan byHand = new TestPlan(plan.className(), plan.request(), plan.url(), plan.origin(), List.of(), true, plan.start(), plan.steps());
        try {
            workbench.library().keepTest(current.siteId(), byHand);
        } catch (JTestsException refused) {
            return guide.say(GuideState.ChatEntry.Kind.PROBLEM, refused.getMessage());
        }
        guide.edited(byHand, java.util.stream.IntStream.range(0, plan.steps().size()).boxed().toList());
        return guide.say(GuideState.ChatEntry.Kind.DONE, "Step " + TestPlan.LOGIN_STEP + " is now a login by hand: the test pauses there, "
                + "in a browser window, for a person to log in. Run it with its window shown.");
    }

    /** A simple change the chat asked, done and saved at once, and said in the conversation. */
    private GuideState editInChat(String message, List<PlanEdit> edits, String done) {
        if (guide.isWorking()) throw new JTestsException("JTests is still working on your last request: wait, or stop it.");
        guide.say(GuideState.ChatEntry.Kind.USER, message);
        try {
            editSteps(edits);
        } catch (JTestsException refused) {
            return guide.say(GuideState.ChatEntry.Kind.PROBLEM, refused.getMessage());
        }
        return guide.say(GuideState.ChatEntry.Kind.DONE, done);
    }

    private void keepTest(GuideSession.GuideToSave test) {
        workbench.library().keepTest(test.siteId(), test.test());
        chatTests.put(test.siteId(), test.test().className());
    }

    /**
     * Starts a new test of the site for what the user asks, under that name — or one made of the request's words —:
     * refused when a test or suite of the site has it. It is saved once its first step is kept.
     */
    public GuideState newTest(String siteId, String name, String request) {
        Site site = workbench.sites().require(siteId);
        String className = name == null || name.isBlank() ? JavaNames.fromWords(request) : name.strip();
        String refusal = JavaNames.refusal(className);
        if (refusal != null) throw new JTestsException(refusal);
        boolean taken = workbench.library().tests(site.id()).stream().anyMatch(test -> test.name().equals(className))
                || workbench.library().suites(site.id()).stream().anyMatch(suite -> suite.name().equals(className));
        if (taken) throw new JTestsException("This site already has a test or suite named " + className + ": choose another name.");
        return guide.newTest(site.id(), site.url(), className, request, workbench.sites().login(site.id()));
    }

    /** What the test should do next: the model goes on from its last step, the browser taken there first. */
    public GuideState askMore(String request) {
        return guide.askMore(request, siteLogin());
    }

    /** Keeps the step or the expected result on offer, and saves the test as it stands. */
    public GuideState keep() {
        GuideState state = guide.performProposal();
        return save(state);
    }

    /** The last step kept without an expected result, and the test saved as it stands. */
    public GuideState skipExpected() {
        return save(guide.skipExpected());
    }

    /** Edits the test's steps — reordered, deleted, explained otherwise, an expected result dropped — and saves it. */
    public GuideState editSteps(List<PlanEdit> edits) {
        GuideSession.GuideToSave current = guide.testToSave();
        String name = current.test().className();
        workbench.library().keepTest(current.siteId(), current.test());
        workbench.library().editPlan(current.siteId(), name, edits);
        return guide.edited(workbench.library().plan(current.siteId(), name), edits.stream().map(PlanEdit::from).toList());
    }

    /** Edits a saved test's steps from its page; the chat, when it works on that test, shows it as it is now. */
    public SavedTest editTest(String siteId, String name, List<PlanEdit> edits) {
        SavedTest saved = workbench.library().editPlan(siteId, name, edits);
        if (worksOn(siteId, name)) guide.edited(workbench.library().plan(siteId, name), edits.stream().map(PlanEdit::from).toList());
        return saved;
    }

    /** Deletes a test; the chat, when it works on it, works on none — its next step must not write it again. */
    public void deleteTest(String siteId, String name) {
        workbench.library().deleteTest(siteId, name);
        if (worksOn(siteId, name)) guide.clearTest();
        chatTests.remove(siteId, name);
    }

    /** Shows the test the chat works on from its start, in a browser window, step by step, its login typed with the site's login given this session. */
    public GuideState startDemo() {
        return guide.startDemo(siteLogin());
    }

    /** Shows the test the chat works on from its start, in a browser window, and plays it to its end, a pause before each step. */
    public GuideState playDemo(java.time.Duration pause) {
        refuseItself(guide.state().url());
        GuideState started = guide.startDemo(siteLogin());
        if (started.demo() == null || started.demo().over()) return started;
        return guide.playDemo(pause);
    }

    /** The test's last run, when it ran the test as it is now; read from the state, never waiting for a model. */
    public Optional<RunRecord> lastRun() {
        GuideState state = guide.state();
        if (state.testName().isEmpty() || state.steps().isEmpty()) return Optional.empty();
        return workbench.library().lastRunOf(state.siteId(), state.testName());
    }

    /** Whether the chat works on that test. */
    private boolean worksOn(String siteId, String name) {
        GuideState state = guide.state();
        return state.testName().equals(name) && state.siteId().equals(siteId);
    }

    /** The test saved as the state shows it, once it has a step. */
    private GuideState save(GuideState state) {
        if (state.steps().isEmpty()) return state;
        keepTest(guide.testToSave());
        return state;
    }

    /** The login given this session for the site of the test the chat works on; none without one. */
    private Credentials siteLogin() {
        String siteId = guide.testSiteId();
        return siteId.isEmpty() ? Credentials.none() : workbench.sites().login(siteId);
    }

    /** The program's end: the chat's browser closed, a run under way and a site's analysis stopped. */
    public void close() {
        workbench.close();
        guide.close();
        siteMaps.close();
    }

    /**
     * The key to use with these settings: the one typed, else the one kept for the same provider at the same address —
     * never a site's login, which a browser's password manager may have filled in.
     */
    private String keyFor(ModelSettings settings) {
        Sites sites = workbench.sites();
        if (sites.isLogin(settings.apiKey())) throw notASiteLogin();
        ModelSettings current = modelSettings;
        boolean sameService = settings.provider() == current.provider() && settings.url().equals(current.url());
        String kept = sites.isLogin(current.apiKey()) ? "" : current.apiKey();
        return settings.apiKey().isEmpty() && sameService ? kept : settings.apiKey();
    }

    private static JTestsException notASiteLogin() {
        return new JTestsException("That is a site's login, not a model or its API key: your browser may have filled it in. Type the model's own.");
    }

    private LanguageModel model() {
        ModelSettings settings = modelSettings;
        if (!settings.isComplete()) throw new JTestsException("Choose a language model first: the integrated one, Ollama on this computer, a server, or Claude.");
        return models.of(settings);
    }
}
