package org.jtools.jtests.core.proposal;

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
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.logging.Logger;

import org.jtools.framework.support.Json;
import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.LoginLimit;
import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.SiteJobs;
import org.jtools.jtests.core.StoppableWork;
import org.jtools.jtests.core.build.MapTestBuilder;
import org.jtools.jtests.core.port.Browsers;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.LanguageModel.ModelException;
import org.jtools.jtests.core.script.JavaNames;
import org.jtools.jtests.core.sitemap.MapTests;
import org.jtools.jtests.core.sitemap.MapTests.Kind;
import org.jtools.jtests.core.sitemap.MapTests.Suggestion;
import org.jtools.jtests.core.sitemap.PurposePrompt;
import org.jtools.jtests.core.sitemap.SiteMap;
import org.jtools.jtests.core.sitemap.SiteMaps;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.workbench.SavedTest;
import org.jtools.jtests.core.workbench.Site;
import org.jtools.jtests.core.workbench.Sites;
import org.jtools.jtests.core.workbench.TestLibrary;
import org.jtools.jtests.core.workbench.TestSuite;
import org.jtools.jtests.core.workbench.Workspace;

/**
 * The tests JTests proposes for a site from its map, no document nor model asked: the user chooses, and JTests does
 * each on the site, out of sight, one after the other ({@link MapTestBuilder}), and saves those that hold, in a suite
 * of their own. The proposals are read from the map each time: a site analysed again proposes what it is now. Kept in
 * the workspace: which became which test, and what the site is for as the model said it, when it was asked.
 */
public final class ProposedTests {

    private static final Logger LOG = Logger.getLogger(ProposedTests.class.getName());
    /** The words that name the suite the tests go in; another's when that name is taken. */
    static final String SUITE = "Proposed from the site";
    /** Why a test is not built when its login is refused, and when the site takes none for now. */
    private static final String NO_LOGIN = "mapTests.noLogin", LIMITED = LoginLimit.givenUp(0).key();

    /**
     * A test proposed: {@code key}, what tells it from the others; the test it became, when it is saved; why it could
     * not be built this session.
     */
    public record Proposal(String key, Suggestion suggestion, String test, Said why) {}

    /**
     * The building under way — of the test {@code title}, {@code done} of {@code of} over, {@code waiting}: why nothing
     * moves, the site taking no login for now —, or how the last one ended.
     */
    public record Building(boolean running, String title, int done, int of, Said waiting, Said note) {
        public static final Building NONE = new Building(false, "", 0, 0, Said.NOTHING, Said.NOTHING);
    }

    /**
     * What a site's page shows: what the site is for, empty when it is not known, its proposals in order, their suite
     * (empty before it is made) and the building.
     */
    public record State(String purpose, String analysedAt, boolean complete, List<Proposal> proposals, String suite, Building building) {}

    /** The proposals' record in the workspace. */
    private record Kept(String purpose, String suite, Map<String, String> tests) {}

    private final Workspace workspace;
    private final Sites sites;
    private final TestLibrary library;
    private final SiteMaps maps;
    private final Browsers browsers;
    private final Supplier<LanguageModel> models;
    private final Map<String, Building> buildings = new ConcurrentHashMap<>();
    /** Why a proposal could not be built, by its site and key: this session's, as the site may be mended meanwhile. */
    private final Map<String, Map<String, Said>> refusals = new ConcurrentHashMap<>();
    private final SiteJobs jobs = new SiteJobs("proposed-tests");
    private final Object records = new Object();

    public ProposedTests(Workspace workspace, Sites sites, TestLibrary library, SiteMaps maps, Browsers browsers, Supplier<LanguageModel> models) {
        this.workspace = workspace;
        this.sites = sites;
        this.library = library;
        this.maps = maps;
        this.browsers = browsers;
        this.models = models;
    }

    public State state(String siteId) {
        SiteMap map = maps.forPrompt(sites.require(siteId));
        Kept kept = kept(siteId);
        Set<String> saved = new HashSet<>(library.tests(siteId).stream().map(SavedTest::name).toList());
        Map<String, Said> why = refusals.getOrDefault(siteId, Map.of());
        List<Proposal> proposals = inOrder(MapTests.of(map)).stream().map(one -> {
            String test = kept.tests().getOrDefault(one.request(), "");
            return new Proposal(one.request(), one, saved.contains(test) ? test : "", why.getOrDefault(one.request(), Said.NOTHING));
        }).toList();
        String suite = library.suites(siteId).stream().anyMatch(one -> one.name().equals(kept.suite())) ? kept.suite() : "";
        return new State(kept.purpose().isEmpty() ? map.summary() : kept.purpose(), map.analysedAt(), map.complete(), proposals, suite,
                buildings.getOrDefault(siteId, Building.NONE));
    }

    /**
     * What a user does on the site before what they open: its forms, each followed by the same without a field it
     * requires — which the builder needs done in that order —, then its pages, nearest first.
     */
    static List<Suggestion> inOrder(List<Suggestion> suggestions) {
        List<Suggestion> ordered = new ArrayList<>(suggestions.stream().filter(one -> one.kind() != Kind.PAGE).toList());
        ordered.addAll(suggestions.stream().filter(one -> one.kind() == Kind.PAGE).toList());
        return ordered;
    }

    /** Asks the model chosen what the site is for, by the words of its map, and keeps its sentence; as it was when it says none. */
    public void askPurpose(String siteId) {
        SiteMap map = maps.forPrompt(sites.require(siteId));
        if (map.isEmpty()) throw new JTestsException(Said.of("proposed.noMap"));
        LanguageModel model = models.get();
        String purpose;
        try {
            purpose = PurposePrompt.read(model.answer(PurposePrompt.question(map)), sites.login(siteId));
        } catch (ModelException failed) {
            throw new JTestsException(Said.of("documents.modelFailed", sites.login(siteId).scrub(String.valueOf(failed.getMessage()))));
        }
        if (purpose.isEmpty()) throw new JTestsException(Said.of("proposed.noPurpose"));
        keep(siteId, before -> new Kept(purpose, before.suite(), before.tests()));
    }

    /** Starts building the proposals of those keys, those built already left out; refused while others are being built. */
    public void build(String siteId, Collection<String> keys) {
        Site site = sites.require(siteId);
        List<Proposal> all = state(siteId).proposals();
        List<Proposal> chosen = all.stream().filter(one -> keys.contains(one.key()) && one.test().isEmpty()).toList();
        if (chosen.isEmpty()) throw new JTestsException(Said.of("proposed.noneChosen"));
        Credentials login = sites.login(siteId);
        synchronized (buildings) {
            if (buildings.getOrDefault(siteId, Building.NONE).running()) throw new JTestsException(Said.of("proposed.alreadyBuilding"));
            buildings.put(siteId, new Building(true, "", 0, chosen.size(), Said.NOTHING, Said.NOTHING));
        }
        jobs.start(siteId, Said.of("proposed.stopped").english(), job -> run(site, login, all, chosen, job));
    }

    /** Stops the building once the test under way is over: a form half filled would tell nothing. */
    public void stop(String siteId) {
        jobs.stop(siteId);
    }

    public void close() {
        jobs.stopAll();
    }

    private void run(Site site, Credentials login, List<Proposal> all, List<Proposal> chosen, StoppableWork job) {
        String siteId = site.id();
        MapTestBuilder builder = new MapTestBuilder(browsers, URI.create(site.url()), login, seconds -> leaveAlone(siteId, seconds, job));
        Map<String, Said> why = refusals.computeIfAbsent(siteId, id -> new ConcurrentHashMap<>());
        Set<String> sent = new HashSet<>();
        int done = 0, built = 0;
        Said note = Said.NOTHING;
        try {
            for (Proposal one : chosen) {
                if (job.stopAsked()) break;
                buildings.put(siteId, new Building(true, one.suggestion().title(), done, chosen.size(), Said.NOTHING, Said.NOTHING));
                why.remove(one.key());
                // whether a field is required shows only beside the same form, complete, taken: done first, though not kept
                Proposal whole = one.suggestion().kind() == Kind.REQUIRED ? wholeForm(one, all) : null;
                MapTestBuilder.Outcome outcome = whole != null && sent.add(whole.key()) ? builder.build(whole.suggestion(), "ProposedTest") : null;
                if (one.suggestion().kind() == Kind.FORM) sent.add(one.key());
                if (outcome == null || loggedIn(outcome)) outcome = builder.build(one.suggestion(), freeName(siteId, one.suggestion().title()));
                if (!loggedIn(outcome)) {
                    // refused, or given up on after its waits: no other test would do better
                    why.put(one.key(), outcome.why());
                    note = outcome.why().key().equals(NO_LOGIN) ? Said.of("proposed.noLogin") : outcome.why();
                    break;
                }
                if (outcome.plan() == null) {
                    why.put(one.key(), outcome.why());
                } else {
                    try {
                        save(siteId, one, outcome);
                        built++;
                    } catch (JTestsException refused) {
                        why.put(one.key(), refused.said());
                    }
                }
                done++;
            }
            if (note.isEmpty()) note = job.stopAsked() ? Said.of("proposed.stopped") : Said.of("proposed.done", built, chosen.size());
        } catch (StoppableWork.Stopped stopped) {
            note = Said.of("proposed.stopped");
        } catch (RuntimeException failed) {
            note = Said.of("proposed.failed", login.scrub(String.valueOf(failed.getMessage())));
            LOG.warning(() -> "the tests proposed for " + siteId + " stopped: " + failed.getClass().getSimpleName());
        } finally {
            // whatever happened, the building is over: the page offers to build again
            buildings.put(siteId, new Building(false, "", done, chosen.size(), Said.NOTHING, note));
        }
        int kept = built;
        LOG.info(() -> kept + " of " + chosen.size() + " tests proposed for " + siteId + " built");
    }

    /** Leaves the site alone until it takes logins again, saying so; a stop ends the wait, and the building, at once. */
    private void leaveAlone(String siteId, int seconds, StoppableWork job) {
        Building now = buildings.get(siteId);
        buildings.put(siteId, new Building(true, now.title(), now.done(), now.of(), LoginLimit.waiting(seconds), Said.NOTHING));
        job.waitFor(() -> {
            try {
                Thread.sleep(Duration.ofSeconds(seconds + 1));
            } catch (InterruptedException asked) {
                throw new IllegalStateException("interrupted", asked);
            }
            return null;
        });
        buildings.put(siteId, now);
    }

    private static boolean loggedIn(MapTestBuilder.Outcome outcome) { return !NO_LOGIN.equals(outcome.why().key()) && !LIMITED.equals(outcome.why().key()); }

    /** The same form, complete; null when it is not proposed. */
    private static Proposal wholeForm(Proposal required, List<Proposal> all) {
        return all.stream().filter(one -> one.suggestion().kind() == Kind.FORM && one.suggestion().page().equals(required.suggestion().page())
                && one.suggestion().moves().getLast().equals(required.suggestion().moves().getLast())).findFirst().orElse(null);
    }

    /** The test saved, in the proposals' suite: made with the first one, under a name nothing has. */
    private void save(String siteId, Proposal one, MapTestBuilder.Outcome outcome) {
        String test = outcome.plan().className();
        library.save(siteId, outcome.plan());
        keep(siteId, before -> {
            Map<String, String> tests = new LinkedHashMap<>(before.tests());
            tests.put(one.key(), test);
            return new Kept(before.purpose(), before.suite(), tests);
        });
        TestSuite suite = library.suites(siteId).stream().filter(is -> is.name().equals(kept(siteId).suite())).findFirst().orElse(null);
        if (suite == null) {
            String name = freeName(siteId, SUITE);
            library.createSuite(siteId, name, Said.of("proposed.suiteTitle").english(), List.of(test));
            keep(siteId, before -> new Kept(before.purpose(), name, before.tests()));
        } else {
            Set<String> tests = new LinkedHashSet<>(suite.tests());
            tests.add(test);
            library.saveSuite(siteId, suite.name(), suite.title(), List.copyOf(tests));
        }
    }

    /** A class name of those words, or the first of name2, name3… that nothing of the site has. */
    private String freeName(String siteId, String words) {
        String name = JavaNames.fromWords(words.replace(BrowserStep.USERNAME, "")), free = name;
        for (int number = 2; library.nameRefusal(siteId, free) != null; number++) free = (name.length() > 60 ? name.substring(0, 60) : name) + number;
        return free;
    }

    private Kept kept(String siteId) {
        synchronized (records) {
            Map<?, ?> json = workspace.proposedTests(siteId).orElse(Map.of());
            Map<String, String> tests = new LinkedHashMap<>();
            if (json.get("tests") instanceof Map<?, ?> map) map.forEach((key, test) -> tests.put(String.valueOf(key), String.valueOf(test)));
            return new Kept(text(json.get("purpose")), text(json.get("suite")), tests);
        }
    }

    private void keep(String siteId, UnaryOperator<Kept> change) {
        synchronized (records) {
            Kept kept = change.apply(kept(siteId));
            Map<String, Object> json = Json.obj();
            json.put("purpose", kept.purpose());
            json.put("suite", kept.suite());
            json.put("tests", new LinkedHashMap<String, Object>(kept.tests()));
            workspace.writeProposedTests(siteId, json);
        }
    }

    private static String text(Object value) { return value == null ? "" : String.valueOf(value); }
}
