package org.jtools.jtests.core.document;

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

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Logger;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.SiteJobs;
import org.jtools.jtests.core.StoppableWork;
import org.jtools.jtests.core.port.LanguageModel.ModelException;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.prompt.Passages;
import org.jtools.jtests.core.prompt.Passages.Passage;
import org.jtools.jtests.core.prompt.ProposalPrompt;
import org.jtools.jtests.core.script.JavaNames;
import org.jtools.jtests.core.workbench.SavedTest;
import org.jtools.jtests.core.workbench.Sites;
import org.jtools.jtests.core.workbench.TestLibrary;
import org.jtools.jtests.core.workbench.TestSuite;
import org.jtools.jtests.core.workbench.Workspace;

/**
 * The suites proposed from documents — a user manual, a specification —, for each site: a document read part after
 * part by the language model, out of the page's way, which proposes the tests a tester would make of what it says;
 * the user chooses those to build, and Build makes each as it makes any test, from its request. A test built from a
 * document goes in the document's suite when Build saves it. What was proposed is kept in the workspace, never the
 * document, nor is either logged.
 */
public final class Documents {

    private static final Logger LOG = Logger.getLogger(Documents.class.getName());

    /** The most a part of a document takes, whatever the model would take: a small model's context, and its speed. */
    static final int PART_CHARS = 6_000;
    /** The most of the site's map given with a part — the pages its words name, after what the site is —, and never more than a third of the room. */
    static final int MOST_MAP = 2_500;
    /** The most tests proposed from one document: more than a person builds, fewer than the model could list. */
    static final int MOST_PROPOSALS = 40;

    /**
     * A site's reading of a document: under way, with how many of its parts were read of how many; or how it ended —
     * the document's name, and why it stopped short (scrubbed), empty when it did not.
     */
    public record Reading(String document, boolean running, int done, int of, Said note) {
        public static final Reading NONE = new Reading("", false, 0, 0, Said.NOTHING);
    }

    private final Workspace workspace;
    private final Sites sites;
    private final TestLibrary library;
    private final Supplier<LanguageModel> models;
    private final Function<String, String> maps;
    private final Map<String, Reading> readings = new ConcurrentHashMap<>();
    private final SiteJobs jobs = new SiteJobs("document");
    private final Object records = new Object();

    /** {@code maps}: a site's map as its file says it, the user's notes with it; empty when it has none. */
    public Documents(Workspace workspace, Sites sites, TestLibrary library, Supplier<LanguageModel> models, Function<String, String> maps) {
        this.workspace = workspace;
        this.sites = sites;
        this.library = library;
        this.models = models;
        this.maps = maps;
    }

    /** The site's reading under way, or its last this session; {@link Reading#NONE} before any. */
    public Reading reading(String siteId) { return readings.getOrDefault(siteId, Reading.NONE); }

    /** What was proposed from each of the site's documents, by their names. */
    public List<DocumentTests> list(String siteId) {
        sites.require(siteId);
        synchronized (records) {
            return workspace.documentNames(siteId).stream().map(name -> find(siteId, name)).toList();
        }
    }

    /**
     * Starts reading a document, its file as it is: refused for a file it cannot read ({@link DocumentText}),
     * while the site reads one already, and without a model. The site's login is taken out of it before the model reads
     * it — a manual may print a test account's. Its name is the file's, made a class name, and another's when that one is
     * taken by a test, a suite or another document of the site.
     */
    public String start(String siteId, String fileName, byte[] content) {
        sites.require(siteId);
        Credentials login = sites.login(siteId);
        List<Passage> sections = DocumentText.sections(login.scrub(DocumentText.markdown(fileName, content)));
        LanguageModel model = models.get();
        String name;
        synchronized (readings) {
            if (reading(siteId).running()) throw new JTestsException(Said.of("documents.alreadyReading", reading(siteId).document()));
            name = freeName(siteId, JavaNames.fromWords(baseName(fileName)));
            readings.put(siteId, new Reading(name, true, 0, 0, Said.NOTHING));
        }
        try {
            // the site's map, for the model to name the site's pages, buttons and fields as the site does: room taken from the part
            String map = maps.apply(siteId);
            List<Passage> mapPages = map == null || map.isBlank() ? List.of() : Passages.ofSiteMap(login.scrub(map));
            int room = Math.min(PART_CHARS, model.maxPageChars());
            int mapRoom = mapPages.isEmpty() ? 0 : Math.min(MOST_MAP, room / 3);
            List<List<Passage>> parts = parts(sections, room - mapRoom);
            // the file's name, never the folders it was in on the user's computer
            String path = fileName.strip().replace('\\', '/');
            String file = login.scrub(path.substring(path.lastIndexOf('/') + 1));
            jobs.start(siteId, Said.of("documents.stopped").english(), job -> read(siteId, name, file, parts, new MapPages(mapPages, mapRoom), model, job));
            return name;
        } catch (RuntimeException unstarted) {
            // a reading that could not start leaves the site free to read another
            synchronized (readings) {
                readings.put(siteId, Reading.NONE);
            }
            throw unstarted;
        }
    }

    /** The site's map's pages, and how much of them goes with a part. */
    private record MapPages(List<Passage> pages, int room) {
        /** What the site is, then the pages this part's words name, each under its address: never in brackets, which a model copies. */
        String forPart(List<Passage> part) {
            if (pages.isEmpty()) return "";
            return String.join("\n\n", Passages.chosen(Passages.text(part), pages, 1, room).stream()
                    .map(page -> page.heading().isEmpty() ? page.text() : "Page " + page.heading() + ":\n" + page.text()).toList());
        }
    }

    private void read(String siteId, String name, String file, List<List<Passage>> parts, MapPages map, LanguageModel model, StoppableWork job) {
        List<ProposedTest> proposals = new ArrayList<>();
        Said note = Said.NOTHING;
        int done = 0;
        readings.put(siteId, new Reading(name, true, 0, parts.size(), Said.NOTHING));
        try {
            Set<String> known = new HashSet<>();
            for (SavedTest test : library.tests(siteId)) known.add(plain(test.request()));
            for (List<Passage> part : parts) {
                if (job.stopAsked() || proposals.size() >= MOST_PROPOSALS) break;
                // what the site is, then the map's pages this part's words name
                String partMap = map.forPart(part);
                String answer = job.waitFor(() -> model.answer(ProposalPrompt.of(part, partMap)));
                // what is kept and shown never holds the site's login, whatever the model says
                for (String request : ProposalPrompt.read(sites.login(siteId).scrub(answer))) {
                    // once each, and never a test the site has already
                    if (proposals.size() < MOST_PROPOSALS && known.add(plain(request))) {
                        proposals.add(new ProposedTest(request, headings(part), false, "", ""));
                    }
                }
                done++;
                readings.put(siteId, new Reading(name, true, done, parts.size(), Said.NOTHING));
            }
            if (job.stopAsked()) note = Said.of("documents.stopped");
            int unread = parts.size() - done;
            if (note.isEmpty() && proposals.isEmpty()) note = Said.of("documents.nothingProposed");
            else if (note.isEmpty() && unread > 0) note = Said.of("documents.enough", MOST_PROPOSALS, unread);
            if (!proposals.isEmpty()) {
                synchronized (records) {
                    workspace.writeDocumentRecord(siteId, name, new DocumentTests(name, file, proposals, unread).json());
                }
            }
        } catch (StoppableWork.Stopped stopped) {
            note = Said.of("documents.stopped");
            keepWhatWasProposed(siteId, name, file, proposals, parts.size() - done);
        } catch (ModelException failed) {
            note = Said.of("documents.modelFailed", sites.login(siteId).scrub(String.valueOf(failed.getMessage())));
            keepWhatWasProposed(siteId, name, file, proposals, parts.size() - done);
        } catch (RuntimeException failed) {
            note = Said.of("documents.failed", sites.login(siteId).scrub(String.valueOf(failed.getMessage())));
            LOG.warning(() -> "the reading of a document of " + siteId + " stopped: " + failed.getClass().getSimpleName());
        } finally {
            // whatever happened, the reading is over: the page offers to read again
            readings.put(siteId, new Reading(name, false, done, parts.size(), note));
        }
        int proposed = proposals.size(), read = done;
        LOG.info(() -> "a document of " + siteId + " read by " + model.describe() + ": " + read + " parts, " + proposed + " tests proposed");
    }

    /** The tests proposed until a reading stopped short, kept; nothing when there are none, or they cannot be written. */
    private void keepWhatWasProposed(String siteId, String name, String file, List<ProposedTest> proposals, int unread) {
        if (proposals.isEmpty()) return;
        try {
            synchronized (records) {
                workspace.writeDocumentRecord(siteId, name, new DocumentTests(name, file, proposals, unread).json());
            }
        } catch (RuntimeException unwritten) {
            LOG.warning(() -> "the tests proposed from a document of " + siteId + " could not be kept: " + unwritten.getClass().getSimpleName());
        }
    }

    /** Stops the site's reading under way: the tests proposed until then are kept. */
    public void stop(String siteId) {
        jobs.stop(siteId);
    }

    /** Chooses the tests to build of a document's proposals: those at the places given, and no other. */
    public DocumentTests choose(String siteId, String name, List<Integer> chosen) {
        synchronized (records) {
            DocumentTests document = find(siteId, name);
            for (int index = 0; index < document.proposals().size(); index++) {
                document = document.with(index, document.proposals().get(index).choosing(chosen.contains(index)));
            }
            workspace.writeDocumentRecord(siteId, name, document.json());
            return document;
        }
    }

    /** The longest request the user may give a proposal: several actions, each of a few words. */
    static final int LONGEST_EDIT = 1000;

    /**
     * A proposal's request as the user changed it — the actions it missed, its words —: one action per line becomes
     * actions between semicolons. A proposal built already keeps the request it was built from.
     */
    public DocumentTests edit(String siteId, String name, int index, String request) {
        // the site's login typed in an action is kept as its placeholder, as everywhere else JTests keeps a test
        String typed = request == null ? "" : sites.login(siteId).scrub(request);
        String actions = String.join("; ", typed.strip().lines().map(String::strip).filter(line -> !line.isEmpty()).toList());
        if (actions.isEmpty()) throw new JTestsException(Said.of("documents.emptyRequest"));
        if (actions.length() > LONGEST_EDIT) throw new JTestsException(Said.of("documents.longRequest", LONGEST_EDIT));
        return change(siteId, name, index, proposal -> proposal.asking(actions));
    }

    /**
     * The saved test a proposal starts after — Build plays its steps first, then the proposal's actions —, empty for
     * the site's first page. A test written by hand, or edited by hand since, has no steps Build can play: refused.
     */
    public DocumentTests startAfter(String siteId, String name, int index, String after) {
        String test = after == null ? "" : after.strip();
        if (!test.isEmpty() && !continuable(siteId).contains(test)) {
            throw new JTestsException(Said.of("documents.noStepsToContinue", test));
        }
        return change(siteId, name, index, proposal -> proposal.starting(test));
    }

    /** A proposal not built yet, changed and kept. */
    private DocumentTests change(String siteId, String name, int index, java.util.function.UnaryOperator<ProposedTest> change) {
        synchronized (records) {
            DocumentTests document = find(siteId, name);
            if (index < 0 || index >= document.proposals().size()) throw new JTestsException(Said.of("documents.noSuchProposal"));
            ProposedTest proposal = document.proposals().get(index);
            if (builtTests(siteId).contains(proposal.test())) throw new JTestsException(Said.of("documents.builtAlready", proposal.test()));
            DocumentTests changed = document.with(index, change.apply(proposal));
            workspace.writeDocumentRecord(siteId, name, changed.json());
            return changed;
        }
    }

    /**
     * The test to build of a document's proposal at that place, chosen and named — a class name of its request's
     * first words, another's when that one is taken —: Build is asked to make it.
     */
    public ProposedTest toBuild(String siteId, String name, int index) {
        synchronized (records) {
            DocumentTests document = find(siteId, name);
            if (index < 0 || index >= document.proposals().size()) throw new JTestsException(Said.of("documents.noSuchProposal"));
            ProposedTest proposal = document.proposals().get(index);
            if (builtTests(siteId).contains(proposal.test())) throw new JTestsException(Said.of("documents.builtAlready", proposal.test()));
            String test = proposal.test().isEmpty() || library.nameRefusal(siteId, proposal.test()) != null
                    ? freeName(siteId, JavaNames.fromWords(shortened(proposal.request()))) : proposal.test();
            ProposedTest named = proposal.choosing(true).named(test);
            workspace.writeDocumentRecord(siteId, name, document.with(index, named).json());
            return named;
        }
    }

    /**
     * Where a test stands among those chosen from its document, for Build to offer the next one: the document, its
     * file, the test's place among the chosen ({@code position} of {@code of}), the next chosen proposal not built
     * after it ({@code next}, its place in the document, -1 when none, and its request), and how many chosen ones are
     * not built, but for this one — those before it when none comes after —; and whether this one is saved.
     */
    public record InQueue(String document, String file, int position, int of, int next, String nextRequest, int unbuilt, boolean saved) {}

    /** Where the test stands among those chosen from the document that proposed it; empty when none did. */
    public Optional<InQueue> queueOf(String siteId, String testName) {
        if (testName == null || testName.isEmpty()) return Optional.empty();
        synchronized (records) {
            for (String name : workspace.documentNames(siteId)) {
                DocumentTests document = find(siteId, name);
                List<ProposedTest> proposals = document.proposals();
                int here = -1;
                for (int index = 0; index < proposals.size() && here < 0; index++) {
                    if (proposals.get(index).test().equals(testName)) here = index;
                }
                if (here < 0) continue;
                Set<String> built = builtTests(siteId);
                int position = 0;
                int of = 0;
                int next = -1;
                int unbuilt = 0;
                for (int index = 0; index < proposals.size(); index++) {
                    ProposedTest proposal = proposals.get(index);
                    if (!proposal.chosen() && index != here) continue;
                    of++;
                    if (index <= here) position++;
                    if (index == here || built.contains(proposal.test())) continue;
                    unbuilt++;
                    if (index > here && next < 0) next = index;
                }
                return Optional.of(new InQueue(name, document.file(), position, of, next, next < 0 ? "" : proposals.get(next).request(), unbuilt,
                        built.contains(testName)));
            }
            return Optional.empty();
        }
    }

    /**
     * The place of the proposal to build next of those chosen from the document: the first not built after the
     * proposal of the test {@code after}, else the first not built. The test {@code after} counts as built even when
     * it is not saved, so that one Build could not make does not hold up the others.
     */
    public int nextToBuild(String siteId, String name, String after) {
        synchronized (records) {
            DocumentTests document = find(siteId, name);
            List<ProposedTest> proposals = document.proposals();
            Set<String> built = builtTests(siteId);
            built.add(after == null ? "" : after);
            built.remove("");
            int from = 0;
            for (int index = 0; index < proposals.size(); index++) {
                if (built.contains(after) && proposals.get(index).test().equals(after)) from = index + 1;
            }
            for (int pass = 0; pass < 2; pass++) {
                for (int index = pass == 0 ? from : 0; index < (pass == 0 ? proposals.size() : from); index++) {
                    ProposedTest proposal = proposals.get(index);
                    if (proposal.chosen() && !built.contains(proposal.test())) return index;
                }
            }
            throw new JTestsException(Said.of("documents.noneToBuild", document.file()));
        }
    }

    /** The site's tests a proposal can start after: those whose steps Build can play, which a test written or edited by hand has not. */
    public List<String> continuable(String siteId) {
        return library.tests(siteId).stream().filter(SavedTest::demoable).map(SavedTest::name).toList();
    }

    /** The site's tests saved: a proposal whose test is among them is built. */
    public Set<String> builtTests(String siteId) {
        Set<String> built = new HashSet<>();
        library.tests(siteId).forEach(test -> built.add(test.name()));
        built.remove("");
        return built;
    }

    /**
     * A test Build saved: when a document proposed it, it goes in the document's suite, made with it when there is
     * none — once; nothing else. Why a suite could not take it — its name taken by a test since, its class not
     * compiled —, for the chat to say: the test stays saved.
     */
    public List<Said> testSaved(String siteId, String testName) {
        List<Said> refused = new ArrayList<>();
        synchronized (records) {
            for (String name : workspace.documentNames(siteId)) {
                DocumentTests document = find(siteId, name);
                if (document.proposals().stream().noneMatch(proposal -> proposal.test().equals(testName))) continue;
                try {
                    TestSuite suite = library.suites(siteId).stream().filter(one -> one.name().equals(name)).findFirst().orElse(null);
                    String title = Said.of("documents.suiteTitle", document.file()).english();
                    if (suite == null) {
                        library.createSuite(siteId, name, title, List.of(testName));
                    } else if (!suite.tests().contains(testName)) {
                        List<String> tests = new ArrayList<>(suite.tests());
                        tests.add(testName);
                        library.saveSuite(siteId, name, suite.title(), tests);
                    }
                    LOG.info(() -> "test " + siteId + "/" + testName + " put in the suite of its document " + name);
                } catch (JTestsException notTaken) {
                    refused.add(Said.of("documents.notInSuite", testName, name, notTaken.said()));
                }
            }
        }
        return refused;
    }

    /** Forgets what was proposed from a document; the tests built from it, and its suite, stay. */
    public void delete(String siteId, String name) {
        synchronized (records) {
            find(siteId, name);
            workspace.deleteDocumentRecord(siteId, name);
        }
    }

    /** Stops every reading under way: the program ends. */
    public void close() {
        jobs.stopAll();
    }

    private DocumentTests find(String siteId, String name) {
        sites.require(siteId);
        return DocumentTests.of(name, workspace.documentRecord(siteId, name).orElseThrow(() -> new JTestsException(Said.of("documents.noSuchDocument", name))));
    }

    /** That name, or the first of name2, name3… that no test, suite, document nor proposal of the site has. */
    private String freeName(String siteId, String name) {
        Set<String> taken = new HashSet<>(workspace.documentNames(siteId));
        for (String document : workspace.documentNames(siteId)) {
            workspace.documentRecord(siteId, document).ifPresent(json -> DocumentTests.of(document, json).proposals().forEach(one -> taken.add(one.test())));
        }
        String candidate = name;
        for (int number = 2; taken.contains(candidate) || library.nameRefusal(siteId, candidate) != null; number++) {
            candidate = name.length() > 60 ? name.substring(0, 60) + number : name + number;
        }
        return candidate;
    }

    /** A part small enough to be merged with the next section, whose model's answer would say little alone. */
    static final int SMALL_PART = 600;

    /**
     * The document's parts, each of its sections in order: a part ends where a heading does, once it holds
     * {@link #SMALL_PART} characters — a small model keeps to the section it reads —, and never goes past {@code most};
     * a longer section alone, cut.
     */
    static List<List<Passage>> parts(List<Passage> sections, int most) {
        List<List<Passage>> parts = new ArrayList<>();
        List<Passage> part = new ArrayList<>();
        int length = 0;
        for (Passage section : sections) {
            int size = section.quoted().length() + 1;
            boolean newHeading = !part.isEmpty() && !part.getLast().heading().equals(section.heading());
            if (!part.isEmpty() && (length + size > most || newHeading && length >= SMALL_PART)) {
                parts.add(part);
                part = new ArrayList<>();
                length = 0;
            }
            part.add(size > most ? new Passage(section.heading(), section.text().substring(0, Math.max(0, most - section.heading().length() - 4))) : section);
            length += Math.min(size, most);
        }
        if (!part.isEmpty()) parts.add(part);
        return parts;
    }

    /** What a part is about: its headings, each once, in their order — "Logging in · The basket". */
    static String headings(List<Passage> part) {
        return String.join(" · ", part.stream().map(Passage::heading).filter(heading -> !heading.isBlank()).distinct().toList());
    }

    /** A file's name without its folder nor its extension: {@code User manual} for {@code docs/User manual.md}. */
    static String baseName(String fileName) {
        String name = fileName == null ? "" : fileName.strip().replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1);
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    /** Where a request goes from what the user does to what the site should show: "…, and check that", "… et vérifier". */
    private static final java.util.regex.Pattern THEN_CHECK = java.util.regex.Pattern.compile(
            "(?iu)(,?\\s+and\\s+(then\\s+)?(check(?!\\s+out)|verify|see|make sure)|,?\\s+then\\s+(check|verify)|\\s*[.:;]\\s+(and\\s+|et\\s+)?(check|verify|v[ée]rifier)"
            + "|,?\\s+et\\s+(puis\\s+)?(v[ée]rifier|voir|s'assurer)|,?\\s+puis\\s+v[ée]rifier)\\b.*");

    /** Who does it, which a model often says first and a test's name does without: "The user", "L'utilisateur", "Je". */
    private static final java.util.regex.Pattern WHO = java.util.regex.Pattern.compile(
            "(?iu)^\\s*(the\\s+user|a\\s+user|user|l['’]utilisateur|un\\s+utilisateur|une\\s+utilisateur|utilisateur|il|elle|je|on)\\s+");

    /**
     * The words that name a request's test: what the user does, its first six words —
     * "Log in with a wrong password and check…" is LogInWithAWrongPassword.
     */
    static String shortened(String request) {
        String doing = WHO.matcher(THEN_CHECK.matcher(request).replaceFirst("")).replaceFirst("");
        String[] words = (doing.isBlank() ? request : doing).replace("{{username}}", "").replace("{{password}}", "").split("\\s+");
        return String.join(" ", java.util.Arrays.copyOf(words, Math.min(words.length, 6))).replaceAll("[^\\p{L}\\p{N} ]", " ");
    }

    /** A request as two requests are compared: small letters, its words alone. */
    private static String plain(String request) {
        return request == null ? "" : request.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").strip();
    }
}
