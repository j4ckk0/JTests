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
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;
import java.util.stream.Collectors;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.Browser.BrowserException;

/**
 * What an analysis knows of a site so far: the pages read, those waiting, what it could not read or try. The explorers of
 * a page's links ({@link LinkExplorer}) and forms ({@link FormExplorer}) add to it what they find.
 */
final class SiteSurvey {

    static final int MAX_PAGES = 30;
    static final int MAX_DEPTH = 4;
    /** How many pages of one family — {@code /orders/12}, {@code /orders/13}… — are visited: they show one page with other data. */
    static final int PER_FAMILY = 3;
    static final Duration MAX_TIME = Duration.ofMinutes(3);
    /** How many of the pages not read the map's note names. */
    private static final int MISSING_NAMED = 3;

    /** A page to go to, and how many clicks away from the first it is. */
    record Visit(String address, String key, int depth) {}

    /** What to do on a page opened again, to have it as it was. */
    interface Replay {
        void play() throws BrowserException;
    }

    final Browser browser;
    final OutlineReading reading;
    final Map<String, SiteMap.Page> pages = new LinkedHashMap<>();
    /** The pages to read. */
    final Queue<Visit> queue = new ArrayDeque<>();
    /** The pages waiting that are one more of a kind already queued: read once the others were read and tried. */
    final Queue<Visit> copies = new ArrayDeque<>();
    /** The pages mapped or waiting to be: each is visited once. */
    final Set<String> seen = new HashSet<>();
    /** The pages a link leads to that were not read: one that did not open, or lies deeper than the analysis goes. */
    final Set<String> notRead = new LinkedHashSet<>();
    /** The pages that are not there: a link to one leaves nothing out of the map. */
    final Set<String> gone = new HashSet<>();
    /** Whether a link a script follows, or a menu, could not be tried on a page read: where it leads is not known. */
    boolean triedInPart;
    /** Whether the browser sends nothing but reads: only then are forms' buttons pressed. */
    boolean onlyReads;
    private final URI origin;
    private final Credentials login;
    private final Clock clock;
    private final SiteMapper.Progress progress;
    /** The kinds of pages queued so far. */
    private final Set<String> kinds = new HashSet<>();
    /** How many pages of each family are mapped or waiting to be. */
    private final Map<String, Integer> families = new HashMap<>();
    private Instant deadline;

    SiteSurvey(Browser browser, URI origin, Credentials login, Clock clock, SiteMapper.Progress progress) {
        this.browser = browser;
        this.origin = origin;
        this.login = login;
        this.reading = new OutlineReading(login);
        this.clock = clock;
        this.progress = progress;
    }

    /** From now on, the time the analysis has runs. */
    void startTheClock() { deadline = clock.instant().plus(MAX_TIME); }

    boolean isLate() { return clock.instant().isAfter(deadline); }

    /** Whether nothing more is to be tried: the user stopped the analysis, or its time is up. */
    boolean isOver() { return progress.stopAsked() || isLate(); }

    LocalDate today() { return LocalDate.now(clock); }

    /**
     * The key of an address of the site; none for one that shows the login — {@code /users/alice} —: such a page is
     * left out of the map, which never holds the login.
     */
    String key(String address) {
        return PageKey.of(origin, address, login);
    }

    /** The page queued, unless it is queued already, deeper than the analysis goes, or {@value #PER_FAMILY} of its family are. */
    void enqueue(String address, String key, int depth) {
        if (key == null || seen.contains(key)) return;
        if (depth > MAX_DEPTH) {
            notRead.add(key);
            return;
        }
        String family = PageKey.family(key);
        if (family != null && families.merge(family, 1, Integer::sum) > PER_FAMILY) return;
        seen.add(key);
        String kind = PageKey.kind(key);
        // the page asked plainly is never the copy: a filter of it, met first, may show less
        (kinds.add(kind) || key.equals(kind) ? queue : copies).add(new Visit(address, key, depth));
    }

    /** The page opened again, and what led to the state explored played again; false when it cannot be. */
    boolean backTo(String address, Replay replay) {
        try {
            browser.visit(URI.create(address));
            replay.play();
            browser.takeRefusedWrites();
            return true;
        } catch (BrowserException | IllegalArgumentException lost) {
            return false;
        }
    }

    boolean backTo(String address) { return backTo(address, () -> {}); }

    /**
     * What the map lacks though every page queued was read; empty when nothing is known to be missing. Only a map that
     * lacks nothing may say of an address that it is no page of the site.
     */
    String leftOut(boolean loggedIn, boolean menusLeftClosed) {
        Set<String> familiesRead = pages.keySet().stream().map(PageKey::family).filter(Objects::nonNull).collect(Collectors.toSet());
        List<String> missing = notRead.stream().filter(key -> !pages.containsKey(key) && !gone.contains(key))
                .filter(key -> PageKey.family(key) == null || !familiesRead.contains(PageKey.family(key))).toList();
        if (!missing.isEmpty()) {
            return "Pages its links lead to were not read: " + String.join(", ", missing.subList(0, Math.min(MISSING_NAMED, missing.size())))
                    + (missing.size() > MISSING_NAMED ? "…" : "") + ".";
        }
        // a site has more behind its login than one page without a way on: what it shows was not seen
        if (loggedIn && pages.values().stream().noneMatch(page -> page.links().stream().anyMatch(link -> pages.containsKey(link.to())))) {
            return "No page was found beyond the one shown after the login: the site may have others.";
        }
        if (triedInPart || menusLeftClosed) return "Some of its menus or links could not be tried: the site may have other pages.";
        return "";
    }
    /**
     * Whether a link's {@code href} says where it leads: a route of a single-page application ({@code #/cart}) does;
     * "#", "javascript:" or none leave it to a script.
     */
    static boolean followsAnAddress(String href) {
        String written = href == null ? "" : href.strip();
        if (written.isEmpty() || written.regionMatches(true, 0, "javascript:", 0, 11)) return false;
        return !written.startsWith("#") || written.startsWith("#/") || written.startsWith("#!/");
    }
}
