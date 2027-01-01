package org.jtools.jtests.core;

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

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.jtools.jtests.core.build.BuildMaps;
import org.jtools.jtests.core.build.BuildSession;
import org.jtools.jtests.core.build.BuildState;
import org.jtools.jtests.core.build.ChatEntry;
import org.jtools.jtests.core.build.ChatMode;
import org.jtools.jtests.core.build.Conversation;
import org.jtools.jtests.core.build.chat.ChatCommand;
import org.jtools.jtests.core.certificate.TrustedCertificates;
import org.jtools.jtests.core.document.Documents;
import org.jtools.jtests.core.document.ProposedTest;
import org.jtools.jtests.core.integrated.IntegratedModels;
import org.jtools.jtests.core.movie.Ffmpeg;
import org.jtools.jtests.core.movie.FfmpegChoice;
import org.jtools.jtests.core.movie.MovieFolder;
import org.jtools.jtests.core.movie.MovieFormat;
import org.jtools.jtests.core.plan.PlanEdit;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.Browsers;
import org.jtools.jtests.core.port.LanguageModels;
import org.jtools.jtests.core.port.ModelSettings;
import org.jtools.jtests.core.port.ModelSettingsStore;
import org.jtools.jtests.core.prompt.PagePrompt;
import org.jtools.jtests.core.prompt.ProposalPrompt;
import org.jtools.jtests.core.proposal.ProposedTests;
import org.jtools.jtests.core.sitemap.SiteMap;
import org.jtools.jtests.core.sitemap.SiteMaps;
import org.jtools.jtests.core.variant.Variants;
import org.jtools.jtests.core.workbench.RunRecord;
import org.jtools.jtests.core.workbench.SavedTest;
import org.jtools.jtests.core.workbench.Site;
import org.jtools.jtests.core.workbench.TestTransfer;
import org.jtools.jtests.core.workbench.Workbench;

/**
 * JTests: the one entry point to its business, for the server as for any other Java program — the model chosen
 * ({@link ModelChoice}); Build, the chat that writes a test in a browser ({@link BuildSession}, {@link Conversation});
 * the sites, tests, suites and runs ({@link Workbench}); the sites' maps ({@link SiteMaps}); the monkey test ({@link
 * Variants}); the suites from documents ({@link Documents});
 * the tests proposed from a site's map ({@link ProposedTests}); and what joins them, Build opened on a site with its login,
 * its test saved as a test of it. Everything about Build goes through here; the
 * workbench's plain reads and writes need not (doc/ARCHITECTURE.md, "Where a new feature goes").
 */
public final class JTests {

    /** The application's name, as the page and the console show it. */
    public static final String NAME = "JTests";
    /** The pause before each step of a demo played to its end, when none is asked for. */
    public static final Duration DEFAULT_PLAY_PAUSE = Duration.ofSeconds(2);

    private final ModelChoice modelChoice;
    private final BuildSession build;
    /** The FFmpeg that writes the demos' movies as MP4 or WebM: chosen, downloaded, or the PATH's. */
    private final FfmpegChoice ffmpeg;
    /** The demos' movies in the exports folder: listed, deleted, converted. */
    private final MovieFolder movies;
    private final Conversation conversation;
    private final Workbench workbench;
    /** The rule that JTests never builds, shows, runs nor maps its own page: the workbench's, which refuses it as a site too. */
    private final OwnAddress ownAddress;
    private final SiteMaps siteMaps;
    private final Variants variants;
    private final Documents documents;
    private final ProposedTests proposed;
    /** The certificates the user trusts beyond the Java runtime's, for the models' servers. */
    private final TrustedCertificates certificates;
    /** Where the user's answers outlive the program: whether documents may be sent to a model not on this computer. */
    private final ModelSettingsStore settingsStore;
    /** The test Build worked on for each site, this session only: a restart opens Build on no test. */
    private final Map<String, String> chatTests = new ConcurrentHashMap<>();

    public JTests(Browsers browsers, LanguageModels models, ModelSettingsStore settingsStore, Workbench workbench) {
        this.workbench = workbench;
        this.ownAddress = workbench.ownAddress();
        this.certificates = new TrustedCertificates(workbench.workspace().certificatesFolder());
        models.trust(certificates);
        this.modelChoice = new ModelChoice(models, settingsStore, workbench.sites()::isLogin,
                new IntegratedModels(workbench.workspace().llmFolder(), IntegratedModels.programFolders()));
        this.build = new BuildSession(browsers, modelChoice::model);
        this.ffmpeg = new FfmpegChoice(workbench.workspace().ffmpegFolder());
        this.movies = new MovieFolder(workbench.workspace().exportsFolder());
        this.conversation = new Conversation(build, this::keepTest, this::editSaved, siteId -> workbench.sites().login(siteId), ownAddress::refuseItself);
        this.siteMaps = new SiteMaps(workbench.workspace(), browsers, modelChoice::model, Clock.systemDefaultZone());
        this.variants = new Variants(browsers, workbench.sites(), workbench.library());
        this.documents = new Documents(workbench.workspace(), workbench.sites(), workbench.library(), modelChoice::model,
                siteId -> site(siteId).isPresent() ? siteMaps.markdown(siteId) : "");
        this.proposed = new ProposedTests(workbench.workspace(), workbench.sites(), workbench.library(), siteMaps, browsers, modelChoice::model);
        this.settingsStore = settingsStore;
        build.useSiteMaps(new BuildMaps() {
            @Override
            public SiteMap forPrompt(String siteId) { return mapForTheModel(siteId); }

            @Override
            public boolean knows(String siteId, String address) {
                return site(siteId).map(site -> siteMaps.knows(site, address)).orElse(true);
            }

            @Override
            public void learn(String siteId, Credentials login, SiteMaps.Stepped step) {
                site(siteId).ifPresent(site -> siteMaps.learn(site, login, step));
            }

            @Override
            public String text(String siteId) {
                return site(siteId).isPresent() ? siteMaps.markdown(siteId) : "";
            }
        });
    }

    /** The site's map, for the model's questions; none for a site removed meanwhile. */
    private SiteMap mapForTheModel(String siteId) {
        try {
            return siteMaps.forPrompt(workbench.sites().require(siteId));
        } catch (JTestsException gone) {
            return SiteMap.NONE;
        }
    }

    /** The site of that id; none for a site removed meanwhile. */
    private Optional<Site> site(String siteId) {
        return workbench.sites().all().stream().filter(site -> site.id().equals(siteId)).findFirst();
    }

    /** The sites' maps: read, analysed, their notes kept. */
    public SiteMaps siteMaps() { return siteMaps; }

    /** The monkey test: a test's variants, played out of sight, and kept as tests. */
    public Variants variants() { return variants; }

    /** Starts playing the test's variants out of sight: never on JTests' own page. */
    public void playVariants(String siteId, String testName) {
        ownAddress.refuseItself(workbench.sites().require(siteId).url());
        variants.start(siteId, testName);
    }

    public Documents documents() { return documents; }

    /** The tests proposed from a site's map: read, built, stopped. */
    public ProposedTests proposedTests() { return proposed; }

    /** Starts building the tests proposed of those keys, out of sight: never on JTests' own page. */
    public void buildProposed(String siteId, List<String> keys) {
        ownAddress.refuseItself(workbench.sites().require(siteId).url());
        proposed.build(siteId, keys);
    }

    /**
     * Starts reading a document to propose tests of the site from it: refused, before anything is sent, while the
     * model chosen is not on this computer and the user has not let documents be sent to it.
     */
    public String readDocument(String siteId, String fileName, byte[] content) {
        if (documentsAskFirst()) throw new JTestsException(Said.of("documents.askRemote"));
        return documents.start(siteId, fileName, content);
    }

    /**
     * Whether a document would leave this computer for a model the user has not let documents go to: Claude, or a
     * server — Ollama, OpenAI-compatible — at another computer's address.
     */
    public boolean documentsAskFirst() {
        return !settingsStore.documentsMaySend() && modelChoice.modelSettings().leavesThisComputer();
    }

    /**
     * Whether the model chosen is a small one ({@link ModelChoice#isSmall}): it leaves actions out of the tests it
     * proposes from a document.
     */
    public boolean documentsModelSmall() { return modelChoice.isSmall(); }

    /** Lets documents be sent to a model not on this computer, or no longer. */
    public void letDocumentsSend(boolean allowed) { settingsStore.letDocumentsSend(allowed); }

    /**
     * Has Build make the next test chosen from a document — the first not built after the test {@code after}, else
     * the first not built —: a new test of the site, named for its request, which Build is asked at once. Saved, it
     * goes in the document's suite. Its actions, between semicolons, are sent one per line: Build makes a step of
     * each. The request, the model's or the user's edit, is taken as what the test should do, never read for an
     * order, which "undo" or "remove step 3" would be, nor asked whether it changes a step. A proposal that starts after
     * a saved test begins as a copy of its steps, which Build plays before it adds the proposal's.
     */
    public BuildState buildFromDocument(String siteId, String document, String after) {
        ProposedTest proposal = documents.toBuild(siteId, document, documents.nextToBuild(siteId, document, after));
        if (proposal.after().isEmpty()) {
            createTest(siteId, proposal.test());
        } else {
            continueTest(siteId, proposal.after(), proposal.test(), proposal.request());
        }
        documents.queueOf(siteId, proposal.test()).ifPresent(place -> build.addToChat(ChatEntry.Kind.INFO,
                Said.of("documents.startingTest", place.position(), place.of(), place.file())));
        return conversation.takeAsSteps(new ChatCommand.Build(String.join("\n", ProposalPrompt.actions(proposal.request()))));
    }

    /**
     * A new test that starts as a copy of a saved one — its login and its steps —, in Build and not saved yet: what is
     * asked next is added after them, and the test is saved once it has a step of its own. A test written or changed
     * by hand has no steps to copy: refused.
     */
    private void continueTest(String siteId, String from, String name, String request) {
        Site site = workbench.sites().require(siteId);
        ownAddress.refuseItself(site.url());
        Said refusal = nameRefusal(site.id(), name);
        if (refusal != null) throw new JTestsException(refusal);
        if (!documents.continuable(site.id()).contains(from)) {
            throw new JTestsException(Said.of("documents.noStepsToContinue", from));
        }
        TestPlan earlier = workbench.library().plan(site.id(), from);
        build.loadTest(site.id(), new TestPlan(name, request, earlier.url(), earlier.origin(), earlier.loginSteps(),
                earlier.loginByHand(), earlier.start(), earlier.steps()));
        chatTests.put(site.id(), name);
    }

    /** Starts analysing the site, out of sight, logged in with the site's login given this session when its page asks for one. */
    public void analyseSite(String siteId) {
        Site site = workbench.sites().require(siteId);
        ownAddress.refuseItself(site.url());
        siteMaps.analyse(site, workbench.sites().login(site.id()));
    }

    /**
     * The test Build worked on for that site this session loaded, when it still is, with its plan; forgotten otherwise.
     * Whether it was loaded.
     */
    private boolean loadRemembered(String siteId) {
        String name = chatTests.getOrDefault(siteId, "");
        if (name.isEmpty()) return false;
        try {
            build.loadTest(workbench.sites().require(siteId).id(), workbench.library().plan(siteId, name));
            return true;
        } catch (JTestsException gone) {
            chatTests.remove(siteId);
            return false;
        }
    }

    /** Build on that site: the test it worked on there loaded again, when there is one; none otherwise. */
    public BuildState switchSite(String siteId) {
        Site site = workbench.sites().require(siteId);
        BuildState state = build.state();
        if (state.siteId().equals(site.id()) && !state.testName().isEmpty()) return state;
        if (loadRemembered(site.id())) return build.state();
        return state.testName().isEmpty() ? state : build.clearTest();
    }

    /** The language model the user chose, for the API to show and change. */
    public ModelChoice modelChoice() { return modelChoice; }

    /** The certificates trusted beyond the Java runtime's: Language model's, for a model's server over https. */
    public TrustedCertificates certificates() { return certificates; }

    public Workbench workbench() { return workbench; }

    /** Build's state, as the page shows it: the test worked on, its steps, the conversation, the demo. */
    public BuildState state() { return build.state(); }

    /** Opens Build's browser on a site, out of sight, logged in with the login given for it this session, if any. */
    public BuildState connect(String siteId) {
        Site site = workbench.sites().require(siteId);
        return build.connect(site.id(), site.url(), workbench.sites().login(siteId));
    }

    /** The user has logged in by hand, in the window: what waited for it goes on ({@link BuildSession#confirmLoggedIn}). */
    public BuildState confirmLoggedIn() { return build.confirmLoggedIn(); }

    /** Closes Build's browser at once; the test stays. */
    public BuildState disconnect() { return build.disconnect(); }

    /**
     * Works on that saved test of the site, as its plan says; an empty name, on none. A test written or edited by hand
     * has no plan: it is run in Test only.
     */
    public BuildState chooseTest(String siteId, String name) {
        if (name == null || name.isBlank()) {
            BuildState none = build.clearTest();
            chatTests.remove(siteId);
            return none;
        }
        Site site = workbench.sites().require(siteId);
        BuildState chosen = build.loadTest(site.id(), workbench.library().plan(site.id(), name));
        chatTests.put(site.id(), name);
        return chosen;
    }

    /** Why that name cannot be a new test of the site — not a class name, or a test's or suite's already —; null when it can. */
    public Said nameRefusal(String siteId, String name) {
        return workbench.library().nameRefusal(siteId, name);
    }

    /** A new test of the site, under that name: nothing is kept, nor is the site opened, until the chat says what it does. */
    public BuildState createTest(String siteId, String name) {
        Site site = workbench.sites().require(siteId);
        ownAddress.refuseItself(site.url());
        Said refusal = nameRefusal(site.id(), name);
        if (refusal != null) throw new JTestsException(refusal);
        return build.createTest(site.id(), site.url(), name.strip());
    }

    /** A message of the chat about the test worked on: see {@link Conversation#take(String)}. */
    public BuildState chat(String message) { return conversation.take(message); }

    /** A message of the chat in the mode the user chose beside it: the test built, or a question answered. */
    public BuildState chat(String message, ChatMode mode) { return conversation.take(message, mode); }

    /** A change of the steps a button of the page asks, taken as the message it stands for: see {@link Conversation#take(ChatCommand)}. */
    public BuildState chat(ChatCommand command) { return conversation.take(command); }

    /**
     * The site's login, given for this session: kept in memory only. A message of the chat that stopped for want of
     * it is taken again, as if it had just been said.
     */
    public void giveLogin(String siteId, String username, String password) {
        workbench.sites().setLogin(siteId, username, password);
        conversation.loginGiven(siteId);
    }

    /** Stops Build's builder at once, its enqueued messages dropped. */
    public BuildState stopWork() { return conversation.stop(); }

    /**
     * Saves the test Build works on as it stands; the site's test in Build from now on. A test with nothing in it — its
     * first order undone — is not kept: deleted when no suite names it, and never put in a document's suite.
     */
    private void keepTest(BuildSession.TestToSave test) {
        TestPlan plan = test.test();
        chatTests.put(test.siteId(), plan.className());
        if (plan.steps().isEmpty() && plan.loginSteps().isEmpty()) {
            boolean saved = workbench.library().tests(test.siteId()).stream().anyMatch(one -> one.name().equals(plan.className()));
            boolean inASuite = workbench.library().suites(test.siteId()).stream().anyMatch(suite -> suite.tests().contains(plan.className()));
            if (inASuite) workbench.library().save(test.siteId(), plan);
            else if (saved) workbench.library().deleteTest(test.siteId(), plan.className());
            return;
        }
        workbench.library().save(test.siteId(), plan);
        // a document's suite that cannot take the test says so: the test is saved all the same
        documents.testSaved(test.siteId(), plan.className()).forEach(said -> build.addToChat(ChatEntry.Kind.PROBLEM, said));
    }

    /** Saves the test Build works on as it stands, then edits its saved steps — the chat's edit —: its plan as saved now. */
    private TestPlan editSaved(BuildSession.TestToSave current, List<PlanEdit> edits) {
        String name = current.test().className();
        workbench.library().save(current.siteId(), current.test());
        workbench.library().editPlan(current.siteId(), name, edits);
        return workbench.library().plan(current.siteId(), name);
    }

    /** Edits a saved test's steps from its page; Build, when it works on that test, shows it as it is now. */
    public SavedTest editTest(String siteId, String name, List<PlanEdit> edits) {
        SavedTest saved = workbench.library().editPlan(siteId, name, edits);
        if (worksOn(siteId, name)) build.showEditedPlan(workbench.library().plan(siteId, name), edits.stream().map(PlanEdit::from).toList());
        return saved;
    }

    /** Deletes a test; Build, when it works on it, works on none — its next step must not write it again. */
    public void deleteTest(String siteId, String name) {
        workbench.library().deleteTest(siteId, name);
        if (worksOn(siteId, name)) build.clearTest();
        chatTests.remove(siteId, name);
    }

    /**
     * Imports a JTests file into the site, with the user's choices ({@link TestTransfer#importFile}); Build, when it
     * works on a test the file replaced, works on none — its next step must not write the old test again.
     */
    public TestTransfer.ImportReport importTests(String siteId, String fileText, TestTransfer.Choices choices) {
        TestTransfer.ImportReport report = workbench.transfer().importFile(siteId, fileText, choices);
        for (TestTransfer.TestItem test : report.tests()) {
            if (test.action() != TestTransfer.Action.REPLACE) continue;
            if (worksOn(siteId, test.name())) build.clearTest();
            chatTests.remove(siteId, test.name());
        }
        return report;
    }

    /** Shows the test Build works on from its start, in a browser window, and plays it to its end, a pause before each step. */
    public BuildState startDemo(Duration pause) { return startDemo(pause, null); }

    /**
     * {@link #startDemo(Duration)}, filmed for a movie in {@code movie}'s format, written into the exports folder once
     * it ends; null for none.
     */
    public BuildState startDemo(Duration pause, MovieFormat movie) {
        ownAddress.refuseItself(build.state().url());
        BuildState started = build.startDemo(siteLogin(), movie, ffmpegInUse(), workbench.workspace().exportsFolder());
        if (started.demo() == null || started.demo().over()) return started;
        return build.playDemo(pause);
    }

    /** Does the demo's step shown and checks its expected result, then shows the next one. */
    public BuildState demoNext() { return build.demoNext(); }

    /** Plays the demo already open from its step shown to its end, {@code pause} before each step. */
    public BuildState playDemo(Duration pause) { return build.playDemo(pause); }

    /** Pauses a demo being played: the step highlighted stays, for Next or for Play all again. */
    public BuildState pauseDemo() { return build.pauseDemo(); }

    /** Ends the demo; the browser stays where it is. */
    public BuildState stopDemo() { return build.stopDemo(); }

    /** What a demo's movie may be written as here: a GIF always, MP4 and WebM when the FFmpeg in use writes them. */
    public List<MovieFormat> movieFormats() { return BuildSession.movieFormats(ffmpegInUse()); }

    /** Which FFmpeg writes the movies: chosen, downloaded on the user's request, or the PATH's. */
    public FfmpegChoice ffmpeg() { return ffmpeg; }

    private Optional<Ffmpeg> ffmpegInUse() { return ffmpeg.inUse().map(FfmpegChoice.InUse::ffmpeg); }

    /** A demo's movie written into the exports folder, by its file's name: refused for any other file. */
    public Path movieFile(String name) { return movies.file(name); }

    /** The demos' movies written into the exports folder, newest first. */
    public List<MovieFolder.Movie> movies() { return movies.list(); }

    /** Deletes a demo's movie; Build's line for it put away, its link leading nowhere since. */
    public void deleteMovie(String name) {
        movies.delete(name);
        build.forgetMovie(name);
    }

    /** Writes a demo's movie again in another format, beside it, by the FFmpeg in use: refused without one. */
    public MovieFolder.Conversion convertMovie(String name, MovieFormat format) {
        Ffmpeg ffmpeg = ffmpegInUse().orElseThrow(() -> new JTestsException(Said.of("demos.noFfmpeg")));
        return movies.convert(name, format, ffmpeg);
    }

    /** The last conversion of a demo's movie, under way or ended; null for none. */
    public MovieFolder.Conversion movieConversion() { return movies.conversion(); }

    /** What a demo's movie may be written again as, by the FFmpeg in use: none without one. */
    public Set<MovieFormat> movieConversions() { return ffmpegInUse().map(Ffmpeg::conversions).orElse(Set.of()); }

    /** The demo's movie put away from the page; its file stays. */
    public BuildState forgetMovie() { return build.forgetMovie(); }

    /** The DOM of the page Build's browser shows, scrubbed of the credentials. */
    public Browser.PageDom readDom() { return build.readDom(); }

    /**
     * The model's analysis of the page Build's browser shows, seen as a screenshot or as its DOM, with the question it
     * was asked: the user's, or the default one when {@code question} is empty.
     */
    public PageAnalysis analysePage(String question, PagePrompt.View view) {
        return new PageAnalysis(PagePrompt.asked(question), build.analysePage(question, view));
    }

    /** A page analysed: the question the model was asked, and its answer. */
    public record PageAnalysis(String question, String answer) {}

    /** The test's last run, when it ran the test as it is now; read from the state, never waiting for a model. */
    public Optional<RunRecord> lastRun() {
        BuildState state = build.state();
        if (state.testName().isEmpty() || state.steps().isEmpty()) return Optional.empty();
        return workbench.library().lastRunOf(state.siteId(), state.testName());
    }

    /** Whether Build works on that test. */
    private boolean worksOn(String siteId, String name) {
        BuildState state = build.state();
        return state.testName().equals(name) && state.siteId().equals(siteId);
    }

    /** The login given this session for the site of the test Build works on; none without one. */
    private Credentials siteLogin() {
        String siteId = build.testSiteId();
        return siteId.isEmpty() ? Credentials.none() : workbench.sites().login(siteId);
    }

    /**
     * The program's end: Build's browser closed; a run, a site's analysis, a play of variants, a document's reading, a
     * model's import, an FFmpeg download and a movie's conversion under way stopped.
     */
    public void close() {
        modelChoice.integrated().close();
        ffmpeg.close();
        movies.close();
        workbench.close();
        build.close();
        siteMaps.close();
        variants.close();
        documents.close();
        proposed.close();
    }
}
