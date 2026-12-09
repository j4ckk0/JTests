package org.jtools.jtests.core.sitemap;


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
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.logging.Logger;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.StoppableWork;
import org.jtools.jtests.core.WebAddress;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.LanguageModel.ModelException;
import org.jtools.jtests.core.workbench.Site;
import org.jtools.jtests.core.workbench.Workspace;

/**
 * The sites' maps: each read from its {@code site.md}, and its analysis — one at a time for a site — on a thread of
 * its own, with a browser of its own, out of sight: never Build's, which it leaves where it is. The pages found,
 * the language model chosen is asked what each is for and what people call it ({@link PageNamesPrompt}); a model
 * that is slow, absent or stopped leaves the map as found. A new analysis keeps the notes the user wrote.
 */
public final class SiteMaps {

    private static final Logger LOG = Logger.getLogger(SiteMaps.class.getName());
    /** The note of an analysis stopped while the model named its pages, or before it could. */
    private static final String STOPPED_NAMING = "Stopped before the model said what the pages are for.";

    /**
     * A site's analysis: under way, with the pages found so far and the one it reads, or {@code naming} them with the
     * model; or how the last one ended — {@code needsLogin} when it stopped at the login page, for want of the site's
     * login or because it did not work: given, an analysis again maps the pages behind it.
     */
    public record Analysis(boolean running, int pagesFound, String at, boolean naming, String note, boolean needsLogin) {
        public static final Analysis NONE = new Analysis(false, 0, "", false, "", false);

        /** Under way: the pages found so far, the one it reads, whether the model names them. */
        static Analysis underWay(int pagesFound, String at, boolean naming) {
            return new Analysis(true, pagesFound, at, naming, "", false);
        }

        /** Ended: the pages found, and why it stopped short, when it did. */
        static Analysis ended(int pagesFound, String note, boolean needsLogin) {
            return new Analysis(false, pagesFound, "", false, note, needsLogin);
        }
    }

    private final Workspace workspace;
    private final Browser.Launcher browsers;
    /** The language model chosen; it refuses when none is. */
    private final Supplier<LanguageModel> models;
    private final Clock clock;
    private final Map<String, Analysis> analyses = new ConcurrentHashMap<>();
    /** Each site's last analysis, which Stop asks to stop: its wait for the model's answer is cut short. */
    private final Map<String, StoppableWork> jobs = new ConcurrentHashMap<>();
    private final Set<Browser> open = ConcurrentHashMap.newKeySet();

    public SiteMaps(Workspace workspace, Browser.Launcher browsers, Supplier<LanguageModel> models, Clock clock) {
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

    /** Starts mapping the site, logged in with {@code login} when its page asks for one; refused while it maps it already. */
    public void analyse(Site site, Credentials login) {
        if (analyses.getOrDefault(site.id(), Analysis.NONE).running()) throw new JTestsException("JTests is analysing this site already.");
        StoppableWork job = new StoppableWork(STOPPED_NAMING);
        jobs.put(site.id(), job);
        analyses.put(site.id(), Analysis.underWay(0, "", false));
        Thread.ofVirtual().name("site-map").start(() -> run(site, login, job));
    }

    /** Asks the site's analysis to stop: the pages found until then are kept; the model's answer under way, given up. */
    public void stop(String siteId) {
        StoppableWork job = jobs.get(siteId);
        if (job != null) job.stop();
    }

    /** The user's notes on the site, kept in its map — a map of no page yet, when it has none. */
    public void saveNotes(Site site, String notes) {
        SiteMap map = read(site.id());
        SiteMap kept = map.origin().equals(originOf(site)) ? map : new SiteMap(originOf(site), "", "", java.util.List.of(), "");
        workspace.writeSiteMap(site.id(), SiteMapMarkdown.write(kept.withNotes(notes)));
    }

    /** The program's end: every analysis stopped, its browser closed. */
    public void close() {
        jobs.values().forEach(StoppableWork::stop);
        open.forEach(Browser::close);
    }

    private void run(Site site, Credentials login, StoppableWork job) {
        Browser browser = null;
        try {
            browser = browsers.launch(false);
            open.add(browser);
            SiteMapper.Outcome outcome = SiteMapper.map(browser, URI.create(site.url()), login, clock, new SiteMapper.Progress() {
                @Override
                public void at(String key, int pagesFound) { analyses.put(site.id(), Analysis.underWay(pagesFound, key, false)); }

                @Override
                public boolean stopAsked() { return job.stopAsked(); }
            });
            // closed before the model is asked: both take much of this computer's memory
            open.remove(browser);
            browser.close();
            browser = null;
            SiteMap found = outcome.map().withNotes(read(site.id()).notes());
            // the pages kept at once: the map serves while the model names them
            workspace.writeSiteMap(site.id(), SiteMapMarkdown.write(found));
            LOG.info(() -> "site mapped: " + site.id() + ", " + found.pages().size() + " pages");
            analyses.put(site.id(), Analysis.underWay(found.pages().size(), "", true));
            Named named = name(found, login, job);
            if (named.map() != found) workspace.writeSiteMap(site.id(), SiteMapMarkdown.write(named.map()));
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
