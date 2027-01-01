package org.jtools.jtests.core.sitemap;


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
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.LoginLimit;
import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.SiteJobs;
import org.jtools.jtests.core.StoppableWork;
import org.jtools.jtests.core.WebAddress;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.Browsers;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.LanguageModel.ModelException;
import org.jtools.jtests.core.workbench.Site;
import org.jtools.jtests.core.workbench.Workspace;

/**
 * The sites' maps: each read from its {@code site.md}; its analysis — one at a time for a site — on a thread and in a
 * browser of its own, out of sight, never Build's. The pages found, the model chosen says what each is for and what
 * people call it ({@link PageNamesPrompt}); without its answer the map stays as found. Build's steps add the pages
 * behind a button or a form ({@link #learn}), and a new analysis keeps them with the user's notes. Each change of a
 * map's file is read and written under its site's lock.
 */
public final class SiteMaps {

    private static final Logger LOG = Logger.getLogger(SiteMaps.class.getName());
    /** The note of an analysis stopped while the model named its pages, or before it could. */
    private static final String STOPPED_NAMING = "Stopped before the model said what the pages are for.";
    /** How a test's step used an element, as {@link Stepped#by} says it: {@code button "Checkout"}. */
    private static final Pattern BY = Pattern.compile("([a-z]+) \"(.*)\"");

    /**
     * A site's analysis: under way, with the pages found so far and the one it reads, or {@code naming} them with the
     * model; or how the last one ended — {@code needsLogin} when it stopped at the login page, for want of the site's
     * login or because it did not work: given, an analysis again maps the pages behind it. {@code waiting}: why nothing
     * moves for now, a site that takes no login being left alone; nothing said otherwise.
     */
    public record Analysis(boolean running, int pagesFound, String at, boolean naming, String note, boolean needsLogin, Said waiting) {
        public static final Analysis NONE = new Analysis(false, 0, "", false, "", false, Said.NOTHING);

        /** Under way: the pages found so far, the one it reads, whether the model names them. */
        static Analysis underWay(int pagesFound, String at, boolean naming) {
            return new Analysis(true, pagesFound, at, naming, "", false, Said.NOTHING);
        }

        /** Under way, the site left alone until it takes logins again. */
        static Analysis waiting(Said why) {
            return new Analysis(true, 0, "", false, "", false, why);
        }

        /** Ended: the pages found, and why it stopped short, when it did. */
        static Analysis ended(int pagesFound, String note, boolean needsLogin) {
            return new Analysis(false, pagesFound, "", false, note, needsLogin, Said.NOTHING);
        }
    }

    private final Workspace workspace;
    private final Browsers browsers;
    /** The language model chosen; it refuses when none is. */
    private final Supplier<LanguageModel> models;
    private final Clock clock;
    private final Map<String, Analysis> analyses = new ConcurrentHashMap<>();
    /** Each site's last analysis, which Stop asks to stop: its wait for the model's answer is cut short. */
    private final SiteJobs jobs = new SiteJobs("site-map");
    private final Set<Browser> open = ConcurrentHashMap.newKeySet();
    /** Each site's lock, held while its map's file is read, changed and written. */
    private final Map<String, Object> locks = new ConcurrentHashMap<>();

    /**
     * What a step a test did in Build showed of the site: it went from one address to another, by the button or field
     * {@code by} — {@code button "Checkout"}; empty when it only went to an address —, and the outline of the page it
     * reached, when the map did not know it (null otherwise).
     */
    public record Stepped(String from, String to, String by, Browser.PageOutline outline) {}

    public SiteMaps(Workspace workspace, Browsers browsers, Supplier<LanguageModel> models, Clock clock) {
        this.workspace = workspace;
        this.browsers = browsers;
        this.models = models;
        this.clock = clock;
    }

    /** The site's map as its file holds it; {@link SiteMap#NONE} when it has none, or one that cannot be read. */
    public SiteMap read(String siteId) {
        try {
            return SiteMapMarkdown.read(workspace.siteMap(siteId));
        } catch (RuntimeException unreadable) {
            LOG.warning(() -> "the site map of " + siteId + " cannot be read: " + unreadable.getMessage());
            return SiteMap.NONE;
        }
    }

    /** The site's map for the model: none when it maps another address than the site's now. */
    public SiteMap forPrompt(Site site) {
        SiteMap map = read(site.id());
        return map.origin().equals(originOf(site)) ? map : SiteMap.NONE;
    }

    public String markdown(String siteId) { return workspace.siteMap(siteId); }

    /**
     * The site's analysis under way, or how its last one ended: this session's; else, before any analysis since JTests
     * started, as the map's file tells it — why it stopped short, and so whether at the login page.
     */
    public Analysis analysis(String siteId) {
        Analysis thisSession = analyses.get(siteId);
        if (thisSession != null) return thisSession;
        String stoppedShort = read(siteId).stoppedShort();
        return Analysis.ended(0, stoppedShort, SiteMapper.stoppedAtTheLogin(stoppedShort));
    }

    /** How the site's last analysis ended: told by the one under way or run this session, else by its map's file. */
    public String lastNote(String siteId) {
        Analysis analysis = analysis(siteId);
        return analysis.running() || !analysis.note().isEmpty() ? analysis.note() : read(siteId).stoppedShort();
    }

    /** Starts mapping the site, logged in with {@code login} when its page asks for one; refused while it maps it already. */
    public void analyse(Site site, Credentials login) {
        synchronized (analyses) {
            if (analyses.getOrDefault(site.id(), Analysis.NONE).running()) throw new JTestsException(Said.of("siteMap.alreadyAnalysing"));
            analyses.put(site.id(), Analysis.underWay(0, "", false));
        }
        jobs.start(site.id(), STOPPED_NAMING, job -> run(site, login, job));
    }

    /** Asks the site's analysis to stop: the pages found until then are kept; the model's answer under way, given up. */
    public void stop(String siteId) {
        jobs.stop(siteId);
    }

    /** The user's notes on the site, kept in its map — a map of no page yet, when it has none. */
    public void saveNotes(Site site, String notes) {
        synchronized (lock(site.id())) {
            SiteMap map = read(site.id());
            SiteMap kept = map.origin().equals(originOf(site)) ? map : new SiteMap(originOf(site), "", "", List.of(), "");
            workspace.writeSiteMap(site.id(), SiteMapMarkdown.write(kept.withNotes(notes)));
        }
    }

    /** Whether the site's map knows the page at that address: one it does not know is outlined, then {@link #learn learned}. */
    public boolean knows(Site site, String address) {
        SiteMap map = forPrompt(site);
        return !map.origin().isEmpty() && map.knows(PageKey.of(URI.create(map.origin()), address));
    }

    /**
     * What a step a test did in Build showed of the site, added to its map: the page it reached, when the map did not
     * know it, and the button or field that led there from the page before. Not a page of another site, nor one whose
     * address shows the password; not a way out, nor what deletes or undoes something. Texts scrubbed of {@code login}.
     */
    public void learn(Site site, Credentials login, Stepped step) {
        synchronized (lock(site.id())) {
            String origin = originOf(site);
            SiteMap map = read(site.id());
            if (!map.origin().equals(origin)) map = new SiteMap(origin, "", "", List.of(), map.notes());
            URI root = URI.create(origin);
            String from = map.keyKnown(key(root, step.from(), login));
            String to = key(root, step.to(), login);
            if (to == null) return;
            SiteMap learned = map;
            OutlineReading reading = new OutlineReading(login);
            if (map.keyKnown(to) == null && step.outline() != null) {
                learned = learned.withPage(reading.page(to, step.outline(), List.of(), linksOf(step.outline(), to, map, root, login), true));
            }
            to = learned.keyKnown(to);
            Matcher by = BY.matcher(step.by() == null ? "" : step.by());
            if (from != null && to != null && !from.equals(to) && by.matches()) {
                String name = reading.text(by.group(2));
                if (!name.isEmpty() && !RiskyNames.risky(name, "")) learned = learned.withLink(from, new SiteMap.Link(name, to, by.group(1)));
            }
            if (!learned.equals(map)) {
                workspace.writeSiteMap(site.id(), SiteMapMarkdown.write(learned));
                LOG.info(() -> "site map of " + site.id() + ": what a test showed added");
            }
        }
    }

    /** The links of a page a test reached that lead to pages the map knows, each once. */
    private static List<SiteMap.Link> linksOf(Browser.PageOutline outline, String key, SiteMap map, URI root, Credentials login) {
        OutlineReading reading = new OutlineReading(login);
        List<SiteMap.Link> links = new ArrayList<>();
        for (Browser.OutlineLink link : outline.links()) {
            String name = reading.text(link.name());
            String to = map.keyKnown(key(root, link.address(), login));
            if (name.isEmpty() || to == null || to.equals(key) || RiskyNames.risky(name, link.href())) continue;
            SiteMap.Link kept = new SiteMap.Link(name, to);
            if (!links.contains(kept) && links.size() < LinkExplorer.MAX_LINKS) links.add(kept);
        }
        return links;
    }

    /** The key of an address of the site, its username told by its placeholder; none for one that shows the password. */
    private static String key(URI origin, String address, Credentials login) {
        return PageKey.of(origin, address, login);
    }

    private Object lock(String siteId) {
        return locks.computeIfAbsent(siteId, id -> new Object());
    }

    /** The program's end: every analysis stopped, its browser closed. */
    public void close() {
        jobs.stopAll();
        open.forEach(Browser::close);
    }

    private void run(Site site, Credentials login, StoppableWork job) {
        Browser browser = null;
        try {
            browser = browsers.launchToMap();
            open.add(browser);
            SiteMapper.Outcome outcome = SiteMapper.map(browser, URI.create(site.url()), login, clock, new SiteMapper.Progress() {
                @Override
                public void at(String key, int pagesFound) { analyses.put(site.id(), Analysis.underWay(pagesFound, key, false)); }

                @Override
                public boolean stopAsked() { return job.stopAsked(); }

                @Override
                public boolean leaveAlone(int seconds) {
                    analyses.put(site.id(), Analysis.waiting(LoginLimit.waiting(seconds)));
                    try {
                        job.waitFor(() -> {
                            Thread.sleep(Duration.ofSeconds(seconds + 1));
                            return null;
                        });
                        return true;
                    } catch (InterruptedException | StoppableWork.Stopped stopped) {
                        return false;
                    } finally {
                        analyses.put(site.id(), Analysis.underWay(0, "", false));
                    }
                }
            });
            // closed before the model is asked: both take much of this computer's memory
            open.remove(browser);
            browser.close();
            browser = null;
            SiteMap found;
            // the pages kept at once, with the notes and what tests found: the map serves while the model names them
            synchronized (lock(site.id())) {
                found = outcome.map().keeping(read(site.id()));
                workspace.writeSiteMap(site.id(), SiteMapMarkdown.write(found));
            }
            LOG.info(() -> "site mapped: " + site.id() + ", " + found.pages().size() + " pages");
            analyses.put(site.id(), Analysis.underWay(found.pages().size(), "", true));
            Named named = name(found, login, job);
            if (named.map() != found) {
                // the notes written and the pages tests found while the model named them, kept
                synchronized (lock(site.id())) {
                    workspace.writeSiteMap(site.id(), SiteMapMarkdown.write(named.map().keeping(read(site.id()))));
                }
            }
            String note = String.join(" ", List.of(outcome.note(), named.note()).stream().filter(said -> !said.isEmpty()).toList());
            analyses.put(site.id(), Analysis.ended(found.pages().size(), note, outcome.needsLogin()));
        } catch (Browser.BrowserException | RuntimeException failed) {
            String why = login.scrub(String.valueOf(failed.getMessage()));
            analyses.put(site.id(), Analysis.ended(0, "The analysis stopped: " + why, false));
            LOG.warning(() -> "site map of " + site.id() + " failed: " + why);
        } finally {
            if (browser != null) {
                open.remove(browser);
                browser.close();
            }
        }
    }

    /** The map with what the model said of its pages, and why it has not, when it has not. */
    private record Named(SiteMap map, String note) {}

    /**
     * The map's pages described by the language model chosen, a few pages a question; as they were when it cannot, or
     * when the analysis is stopped — the model's answer awaited then given up.
     */
    private Named name(SiteMap map, Credentials login, StoppableWork job) {
        if (map.isEmpty()) return new Named(map, "");
        LanguageModel model;
        try {
            model = models.get();
        } catch (JTestsException none) {
            return new Named(map, "No language model chosen: the pages have no purpose nor other names.");
        }
        List<SiteMap.Page> pages = new ArrayList<>(map.pages());
        String summary = "";
        try {
            for (int from = 0; from < pages.size(); from += PageNamesPrompt.PAGES_PER_QUESTION) {
                int to = Math.min(pages.size(), from + PageNamesPrompt.PAGES_PER_QUESTION);
                List<SiteMap.Page> asked = List.copyOf(pages.subList(from, to));
                String answer = job.waitFor(() -> model.answer(PageNamesPrompt.question(map, asked)));
                PageNamesPrompt.Answer read = PageNamesPrompt.read(answer, asked, URI.create(map.origin()), login);
                if (read == null) return new Named(map, model.describe() + " did not answer as asked: the pages have no purpose nor other names.");
                for (int i = 0; i < read.pages().size(); i++) pages.set(from + i, read.pages().get(i));
                if (summary.isEmpty()) summary = read.summary();
            }
            return new Named(map.described(summary, pages, model.describe()), "");
        } catch (StoppableWork.Stopped stopped) {
            return new Named(map, stopped.getMessage());
        } catch (ModelException failed) {
            return new Named(map, login.scrub(String.valueOf(failed.getMessage())) + " The pages are mapped, without their purpose nor other names.");
        }
    }

    private static String originOf(Site site) {
        return WebAddress.originOf(URI.create(site.url())).toString();
    }
}
