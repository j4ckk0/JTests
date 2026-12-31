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
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.regex.Pattern;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.LoginLimit;
import org.jtools.jtests.core.WebAddress;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.port.Browser.OutlineForm;
import org.jtools.jtests.core.port.Browser.PageOutline;
import org.jtools.jtests.core.port.Browser.TooManyRequests;

/**
 * A site's pages found as a person browsing it would find them, out of sight: its links, menus and buttons followed, its
 * forms filled for what they show, {@value SiteSurvey#MAX_DEPTH} deep, {@value SiteSurvey#MAX_PAGES} pages at most. It changes nothing on
 * the site beyond what opening its pages does: once logged in, whatever is clicked, only reads leave
 * ({@link Browser#onlyReadOnceOpened}). As a read may act too, a way out or a deletion ({@link RiskyNames#risky}) is never
 * followed, nor a form's sending button pressed ({@link RiskyNames#pressable}). The map is scrubbed of the login.
 */
public final class SiteMapper {

    /** How many pages in a row may fail to open before the site is taken as gone. */
    static final int MOST_FAILURES = 3;
    /** What a page that is not there says of itself. */
    private static final Pattern NOT_FOUND = Pattern.compile("(?iu)(^|\\W)(404|not\\s+found|introuvable|error|erreur|forbidden|unavailable)(\\W|$)");
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    /** How the note of an analysis that stopped at the login page begins, when no login was given. */
    static final String LOGIN_NOT_GIVEN = "The site asks for a login";
    /** How the note of an analysis that stopped at the login page begins, when the login given did not work. */
    static final String LOGIN_REFUSED = "The login did not work";

    /** What the analysis tells as it goes, and whether it should stop. */
    public interface Progress {
        void at(String key, int pagesFound);

        boolean stopAsked();

        /** Leaves a site that takes no login for now ({@link LoginLimit}) alone that long; false when asked to stop meanwhile. */
        boolean leaveAlone(int seconds);
    }

    /**
     * The map, and why it stopped short of its limits' end, when it did — empty otherwise —; {@code needsLogin} when it
     * stopped at the login page, for want of the site's login or because it did not work.
     */
    public record Outcome(SiteMap map, String note, boolean needsLogin) {}

    private final Browser browser;
    private final URI origin;
    private final Credentials login;
    private final Clock clock;
    private final Progress progress;
    private final SiteSurvey survey;
    private final LinkExplorer links;
    private final FormExplorer forms;
    /** The pages read, whose menus, scripts' links and forms are still to be tried. */
    private final Queue<SiteSurvey.Visit> toTry = new ArrayDeque<>();
    /** The pages tried that hold buttons not said to be navigation: pressed last, with the time the rest left. */
    private final Queue<SiteSurvey.Visit> toPress = new ArrayDeque<>();
    /** The form of the login page, by which that page is known again; null when it has none. */
    private OutlineForm loginForm;
    /** How many times the site was left alone until it takes a login again. */
    private int waits;

    private SiteMapper(Browser browser, URI origin, Credentials login, Clock clock, Progress progress) {
        this.browser = browser;
        this.origin = origin;
        this.login = login;
        this.clock = clock;
        this.progress = progress;
        this.survey = new SiteSurvey(browser, origin, login, clock, progress);
        this.links = new LinkExplorer(survey);
        this.forms = new FormExplorer(survey);
    }

    /** Maps the site at that address with that browser, logged in with {@code login} when its page asks for one. */
    public static Outcome map(Browser browser, URI site, Credentials login, Clock clock, Progress progress) throws BrowserException {
        return new SiteMapper(browser, WebAddress.originOf(site), login, clock, progress).run(site);
    }

    private Outcome run(URI site) throws BrowserException {
        String analysedAt = WHEN.format(clock.instant().atZone(clock.getZone()));
        open(site);
        PageOutline first = browser.outline();
        boolean loggedIn = false;
        if (browser.asksForLogin()) {
            loginForm = passwordForm(first);
            // the login page as it is before logging in; not visited again once logged in
            String key = survey.key(first.url());
            if (key != null) {
                survey.pages.put(key, survey.reading.page(key, first, List.of(), List.of(), false));
                survey.seen.add(key);
            }
            if (login.isEmpty()) {
                return outcome(analysedAt, LOGIN_NOT_GIVEN + ": give it, then analyse the site again to map the pages behind it.", true);
            }
            if (!logIn(site)) {
                return outcome(analysedAt, LOGIN_REFUSED + ": only the login page is mapped.", true);
            }
            loggedIn = true;
            first = browser.outline();
            // a site that shows its login form at the address of the page behind it: that page, now
            String landed = survey.key(first.url());
            if (landed != null && landed.equals(key)) {
                survey.pages.remove(landed);
                survey.seen.remove(landed);
            }
        }
        // the time is the map's: what the site had JTests wait before the login is not taken from it
        survey.startTheClock();
        try {
            browser.onlyReadOnceOpened();
            survey.onlyReads = true;
        } catch (BrowserException cannot) {
            // a browser that cannot keep to reads maps the links alone
        }
        survey.enqueue(first.url(), survey.key(first.url()), 0);
        // the page the login answered with, without leading to an address of its own: opened again, it may be the login form, or nothing
        SiteSurvey.Visit landing = loggedIn ? survey.queue.peek() : null;
        int failures = 0;
        // every page its links reach is read first, then what each shows is tried: a map stopped by its time knows the site's breadth
        while (!survey.queue.isEmpty() || !toTry.isEmpty() || !survey.copies.isEmpty() || !toPress.isEmpty()) {
            if (progress.stopAsked()) return outcome(analysedAt, "Stopped: the pages found until then are mapped.");
            if (survey.isLate()) return outcome(analysedAt, "The analysis took " + SiteSurvey.MAX_TIME.toMinutes() + " minutes: it stops there.");
            boolean full = survey.pages.size() >= SiteSurvey.MAX_PAGES;
            if (full && toTry.isEmpty()) break;
            if (survey.queue.isEmpty() && toTry.isEmpty() && !full && !survey.copies.isEmpty()) survey.queue.add(survey.copies.poll());
            boolean trying = full || survey.queue.isEmpty();
            boolean pressing = trying && toTry.isEmpty();
            SiteSurvey.Visit visit = pressing ? toPress.poll() : trying ? toTry.poll() : survey.queue.poll();
            if (pressing && !links.leadsToFew(visit.key())) continue;
            PageOutline outline;
            boolean asShown = false;
            try {
                outline = browser.visit(URI.create(visit.address()));
                failures = 0;
                asShown = visit == landing && (notThere(outline) || isTheLogin(outline));
                if (asShown) outline = first;
            } catch (BrowserException notOpened) {
                asShown = visit == landing;
                outline = first;
                // one page that does not open is left out; several in a row, and the site no longer answers
                if (!asShown && ++failures < MOST_FAILURES) {
                    if (trying) survey.triedInPart = true;
                    else survey.notRead.add(visit.key());
                    continue;
                }
                if (!asShown && survey.pages.isEmpty()) throw notOpened;
                if (!asShown) return outcome(analysedAt, "The site stopped answering: the pages found until then are mapped.");
            }
            if (notThere(outline)) {
                survey.gone.add(visit.key());
                continue;
            }
            if (loggedIn && !asShown && isTheLogin(outline)) return outcome(analysedAt, "The site logged JTests out at " + visit.key() + ": the map stops there.");
            String key = survey.key(outline.url());
            if (trying) {
                // the page tried is the one read: a site may answer another by now
                if (!visit.key().equals(key)) survey.triedInPart = true;
                else if (pressing) links.pressButtons(outline, key, visit.depth());
                else tryOut(outline, key, visit.depth());
                continue;
            }
            if (key == null || survey.pages.containsKey(key)) continue;
            survey.seen.add(key);
            progress.at(key, survey.pages.size() + 1);
            List<SiteMap.Link> written = links.written(outline, key, visit.depth());
            survey.pages.put(key, survey.reading.page(key, outline, List.of(), written, false));
            // what it holds cannot be tried on a page that does not open again
            if (links.hasToTry(outline) || forms.hasToTry(outline, visit.depth())) {
                if (asShown) survey.triedInPart = true;
                else toTry.add(new SiteSurvey.Visit(outline.url(), key, visit.depth()));
            }
        }
        if (toPress.stream().anyMatch(visit -> links.leadsToFew(visit.key()))) survey.triedInPart = true;
        return outcome(analysedAt, survey.queue.isEmpty() && survey.copies.isEmpty() ? survey.leftOut(loggedIn, links.leftMenusClosed()) : SiteSurvey.MAX_PAGES + " pages mapped: the map stops there.");
    }

    /** The form of a page that takes a password; null when none of its forms does. */
    private static OutlineForm passwordForm(PageOutline page) {
        return page.forms().stream().filter(form -> form.fields().stream().anyMatch(field -> field.type().equals("password"))).findFirst().orElse(null);
    }

    /**
     * Whether a page read once logged in is the login page again: a password field alone does not say so, a page of
     * settings has some. One whose fields are not those of the login's form is another page.
     */
    private boolean isTheLogin(PageOutline page) throws BrowserException {
        if (!browser.asksForLogin()) return false;
        OutlineForm asks = passwordForm(page);
        return loginForm == null || asks == null || asks.fields().equals(loginForm.fields());
    }

    /** The site opened, not logged in; opened again later when it answers the page itself 429 and a login is to be done on it. */
    private void open(URI site) throws BrowserException {
        browser.open(site, Credentials.none());
        while (!login.isEmpty()) {
            TooManyRequests refused = browser.tooManyRequests(false);
            if (!refused.thePage()) return;
            leaveAlone(refused.seconds());
            browser.open(site, Credentials.none());
        }
    }

    /** Whether the login went through; done again only when the site refused it by {@link LoginLimit}'s rule. */
    private boolean logIn(URI site) throws BrowserException {
        while (true) {
            boolean[] loggedIn = {false};
            int seconds = LoginLimit.attempt(browser, () -> loggedIn[0] = browser.logIn(login).loggedIn());
            if (seconds == 0) return loggedIn[0] && !browser.asksForLogin();
            leaveAlone(seconds);
            open(site);
        }
    }

    /**
     * Waits until the site takes logins again. Given up, or stopped, the analysis fails rather than ends with a map of
     * the login page: the site's map, if it has one, stays as it was.
     */
    private void leaveAlone(int seconds) throws BrowserException {
        if (LoginLimit.givesUp(seconds, waits)) throw new LoginLimit.GivenUp(seconds);
        waits++;
        if (!progress.leaveAlone(seconds)) throw new BrowserException("it was waiting for the site to take logins again.");
    }

    /** What a page read shows once its menus are opened, its scripts' links clicked and its forms' buttons pressed, added to it. */
    private void tryOut(PageOutline outline, String key, int depth) throws BrowserException {
        List<String> revealed = new ArrayList<>();
        List<SiteMap.Link> found = links.explore(outline, key, depth, revealed);
        SiteMap.Page page = survey.reading.page(key, outline, revealed, found, false);
        survey.pages.put(key, page);
        if (forms.hasToTry(outline, depth)) survey.pages.put(key, forms.explore(page, outline, depth));
        if (outline.ways().stream().anyMatch(way -> !way.navigates())) toPress.add(new SiteSurvey.Visit(outline.url(), key, depth));
    }

    /**
     * Whether the page is not there: served with an error status, and saying so — or showing nothing. A site made of
     * one script's page answers 404 for its pages' addresses, and shows them all the same.
     */
    private static boolean notThere(PageOutline outline) {
        if (outline.status() < 400) return false;
        if (outline.links().isEmpty() && outline.controls().isEmpty()) return true;
        return NOT_FOUND.matcher(outline.title() + " " + String.join(" ", outline.headings())).find();
    }

    /**
     * Whether a map's note — the analysis' own, or as its file keeps it — says it stopped at the login page. The file
     * keeps no more than the note: its words are read, those this class writes.
     */
    public static boolean stoppedAtTheLogin(String note) {
        return note.startsWith(LOGIN_NOT_GIVEN) || note.startsWith(LOGIN_REFUSED);
    }

    private Outcome outcome(String analysedAt, String note) {
        return outcome(analysedAt, note, false);
    }

    /**
     * The map of the pages found, without the links to a page that is not there; one that was not reached in time keeps
     * its links, which name it.
     */
    private Outcome outcome(String analysedAt, String note, boolean needsLogin) {
        List<SiteMap.Page> mapped = survey.pages.values().stream()
                .map(page -> page.withLinks(page.links().stream().filter(link -> !survey.gone.contains(link.to())).toList()))
                .toList();
        return new Outcome(new SiteMap(origin.toString(), analysedAt, note, mapped, ""), note, needsLogin);
    }
}
