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
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.regex.Pattern;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.WebAddress;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.port.Browser.OutlineLink;
import org.jtools.jtests.core.port.Browser.OutlineOpener;
import org.jtools.jtests.core.port.Browser.PageOutline;

/**
 * A site's pages found as a person browsing it would find them, out of sight: the site opened and logged in, then
 * each page's links followed — by their address, or clicked when a script follows them —, {@value #MAX_DEPTH} links
 * deep and {@value #MAX_PAGES} pages at most. A button that opens a menu, a tab or a list is clicked, for the links it
 * shows; no other: it never presses a button in a form nor sends one, and never follows a link named like a way out or
 * a deletion (Log out, Reset, Delete…) — mapping a site changes nothing on it. What the pages show is scrubbed of the
 * login.
 */
public final class SiteMapper {

    static final int MAX_PAGES = 30;
    static final int MAX_DEPTH = 3;
    /** How many links a page has clicked at most: those its script follows, which an address does not say. */
    static final int MAX_CLICKS = 15;
    /**
     * How many buttons that open a menu, a tab or a list a page has clicked at most; each name once for the whole site,
     * whose menu is on every page.
     */
    static final int MAX_OPENERS = 4;
    /** How many pages of one family — {@code /orders/12}, {@code /orders/13}… — are visited: they show one page with other data. */
    static final int PER_FAMILY = 3;
    static final Duration MAX_TIME = Duration.ofMinutes(3);
    static final int MAX_LINKS = 20;
    /** How many of a page's links that lead to the same page are kept: six products' links say one thing. */
    static final int NAMES_PER_PAGE = 3;
    /** A way out, wherever a link's name or address says it: never followed — the map would go on logged out. */
    static final Pattern WAY_OUT = Pattern.compile("(?iu)(^|\\W)(log\\s*-?\\s*out|log\\s*-?\\s*off|sign\\s*-?\\s*out|logout|signout|"
            + "d[ée]connexion|se\\s+d[ée]connecter)(\\W|$)");
    /**
     * What deletes, empties or undoes something: never followed when a link's name starts with it — "Empty cart",
     * "Reset App State" — or its address says it; "Cart, empty" only tells how the cart is.
     */
    static final Pattern UNDOES = Pattern.compile("(?iu)(delete|remove|reset|clear|empty|cancel|unsubscribe|supprimer|effacer|vider|annuler)(?!\\p{L})");
    /**
     * What a link a script follows does when its name starts with it: an action, not a way to a page — "Add to cart",
     * "Buy now", "Save". Never clicked; a link with an address only opens its page.
     */
    static final Pattern ACTS = Pattern.compile("(?iu)(add|buy|order|pay|submit|send|save|confirm|check\\s*out|checkout|finish|place|"
            + "purchase|subscribe|book|vote|like|follow|accept|apply|upload|post|publish|approve|register|sign\\s*up|create|update|edit|"
            + "rename|move|archive|restore|start|stop|run|ajouter|acheter|commander|payer|envoyer|valider|enregistrer|confirmer|"
            + "cr[ée]er|modifier|s'inscrire)(?!\\p{L})");
    private static final Pattern UNDOES_IN_ADDRESS = Pattern.compile("(?i)(^|[^a-z])(delete|remove|reset|clear|empty|cancel|unsubscribe)([^a-z]|$)");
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
    }

    /**
     * The map, and why it stopped short of its limits' end, when it did — empty otherwise —; {@code needsLogin} when it
     * stopped at the login page, for want of the site's login or because it did not work.
     */
    public record Outcome(SiteMap map, String note, boolean needsLogin) {}

    private record Visit(String address, String key, int depth) {}

    /** A page's links as they are found: those kept, how many lead to each page, how many were clicked. */
    private static final class Found {
        final List<SiteMap.Link> links = new ArrayList<>();
        final Map<String, Integer> namesPerPage = new HashMap<>();
        int clicks;
    }

    private final Browser browser;
    private final URI origin;
    private final Credentials login;
    private final OutlineReading reading;
    private final Clock clock;
    private final Progress progress;
    private final Map<String, SiteMap.Page> pages = new LinkedHashMap<>();
    private final Queue<Visit> queue = new ArrayDeque<>();
    /** The pages mapped or waiting to be: each is visited once. */
    private final Set<String> seen = new HashSet<>();
    /** How many pages of each family are mapped or waiting to be. */
    private final Map<String, Integer> families = new HashMap<>();
    /** The names of the buttons opened so far, on any page. */
    private final Set<String> opened = new HashSet<>();
    private Instant deadline;

    private SiteMapper(Browser browser, URI origin, Credentials login, Clock clock, Progress progress) {
        this.browser = browser;
        this.origin = origin;
        this.login = login;
        this.reading = new OutlineReading(login);
        this.clock = clock;
        this.progress = progress;
    }

    /** Maps the site at that address with that browser, logged in with {@code login} when its page asks for one. */
    public static Outcome map(Browser browser, URI site, Credentials login, Clock clock, Progress progress) throws BrowserException {
        return new SiteMapper(browser, WebAddress.originOf(site), login, clock, progress).run(site);
    }

    private Outcome run(URI site) throws BrowserException {
        deadline = clock.instant().plus(MAX_TIME);
        String analysedAt = WHEN.format(clock.instant().atZone(clock.getZone()));
        browser.open(site, Credentials.none());
        PageOutline first = browser.outline();
        boolean loggedIn = false;
        if (browser.asksForLogin()) {
            // the login page as it is before logging in; not visited again once logged in
            String key = key(first.url());
            if (key != null) {
                pages.put(key, reading.page(key, first, List.of(), List.of(), false));
                seen.add(key);
            }
            if (login.isEmpty()) {
                return outcome(analysedAt, LOGIN_NOT_GIVEN + ": give it, then analyse the site again to map the pages behind it.", true);
            }
            if (!browser.logIn(login).loggedIn() || browser.asksForLogin()) {
                return outcome(analysedAt, LOGIN_REFUSED + ": only the login page is mapped.", true);
            }
            loggedIn = true;
            first = browser.outline();
            // a site that shows its login form at the address of the page behind it: that page, now
            String landed = key(first.url());
            if (landed != null && landed.equals(key)) {
                pages.remove(landed);
                seen.remove(landed);
            }
        }
        enqueue(first.url(), key(first.url()), 0);
        while (!queue.isEmpty()) {
            if (progress.stopAsked()) return outcome(analysedAt, "Stopped: the pages found until then are mapped.");
            if (pages.size() >= MAX_PAGES) return outcome(analysedAt, MAX_PAGES + " pages mapped: the map stops there.");
            if (clock.instant().isAfter(deadline)) return outcome(analysedAt, "The analysis took " + MAX_TIME.toMinutes() + " minutes: it stops there.");
            Visit visit = queue.poll();
            PageOutline outline = browser.visit(URI.create(visit.address()));
            if (notThere(outline)) continue;
            if (loggedIn && browser.asksForLogin()) return outcome(analysedAt, "The site logged JTests out at " + visit.key() + ": the map stops there.");
            String key = key(outline.url());
            if (key == null || pages.containsKey(key)) continue;
            seen.add(key);
            progress.at(key, pages.size() + 1);
            List<String> revealed = new ArrayList<>();
            List<SiteMap.Link> links = links(outline, key, visit.depth(), revealed);
            pages.put(key, reading.page(key, outline, revealed, links, false));
        }
        return outcome(analysedAt, "");
    }

    /**
     * Where the page's links lead, the pages they reach queued; then the links its menus, tabs and lists show, each
     * opened in turn. A link a script follows is clicked — its menu opened first —, then the page opened again; so is
     * the page once a menu was opened. The buttons and fields an opened one shows join {@code revealed}.
     */
    private List<SiteMap.Link> links(PageOutline outline, String key, int depth, List<String> revealed) throws BrowserException {
        Found found = new Found();
        for (OutlineLink link : outline.links()) take(link, null, outline, key, depth, found);
        for (OutlineOpener opener : openers(outline)) {
            if (progress.stopAsked() || clock.instant().isAfter(deadline)) break;
            opened.add(opener.name());
            PageOutline open;
            try {
                open = browser.open(opener);
            } catch (BrowserException notOpened) {
                continue;
            } finally {
                // closed again: the page as it was, its links where they were
                browser.visit(URI.create(outline.url()));
            }
            // a button that led to another page — a restaurant's Menu —: that page, queued, not this one's menu
            String led = key(open.url());
            if (!key.equals(led)) {
                if (led != null && depth < MAX_DEPTH) enqueue(open.url(), led, depth + 1);
                continue;
            }
            revealed.addAll(added(outline.controls(), open.controls()));
            for (OutlineLink link : open.links()) {
                if (link.visible() && outline.links().stream().noneMatch(before -> before.visible() && sameLink(before, link))) {
                    take(link, opener, outline, key, depth, found);
                }
            }
        }
        return found.links;
    }

    /** A link of the page kept, and the page it leads to queued — clicked first when a script follows it, after its menu is opened. */
    private void take(OutlineLink link, OutlineOpener opener, PageOutline outline, String key, int depth, Found found) throws BrowserException {
        String name = reading.text(link.name());
        if (risky(name, link.href())) return;
        String address;
        if (followsAnAddress(link.href())) {
            address = link.address();
        } else {
            if (!link.visible() || ACTS.matcher(name).lookingAt() || found.clicks >= MAX_CLICKS || depth >= MAX_DEPTH || progress.stopAsked()
                    || clock.instant().isAfter(deadline)) return;
            found.clicks++;
            try {
                if (opener != null) browser.open(opener);
                address = browser.follow(link);
            } catch (BrowserException notFollowed) {
                address = outline.url();
            }
            // back on the page as it was, its links where they were
            browser.visit(URI.create(outline.url()));
        }
        String to = key(address);
        if (to == null || to.equals(key)) return;
        if (depth < MAX_DEPTH) enqueue(address, to, depth + 1);
        SiteMap.Link kept = new SiteMap.Link(name, to);
        if (name.isEmpty() || found.links.contains(kept) || found.links.size() >= MAX_LINKS) return;
        if (found.namesPerPage.merge(to, 1, Integer::sum) <= NAMES_PER_PAGE) found.links.add(kept);
    }

    /** The page's buttons that open something, to open: not one opened already on another page, nor one named like an action. */
    private List<OutlineOpener> openers(PageOutline outline) {
        return outline.openers().stream().filter(opener -> {
            String name = reading.text(opener.name());
            return !name.isEmpty() && !opened.contains(opener.name()) && !risky(name, "") && !ACTS.matcher(name).lookingAt();
        }).limit(MAX_OPENERS).toList();
    }

    /** What {@code after} holds that {@code before} does not, one for one. */
    private static List<String> added(List<String> before, List<String> after) {
        List<String> left = new ArrayList<>(before);
        List<String> added = new ArrayList<>();
        for (String one : after) if (!left.remove(one)) added.add(one);
        return added;
    }

    private static boolean sameLink(OutlineLink one, OutlineLink other) {
        return one.name().equals(other.name()) && one.href().equals(other.href());
    }

    /**
     * The key of an address of the site; none for one that shows the login — {@code /users/alice} —: such a page is
     * left out of the map, which never holds the login.
     */
    private String key(String address) {
        return address == null || !login.scrub(address).equals(address) ? null : PageKey.of(origin, address);
    }

    /** The page queued, unless it is queued already, or {@value #PER_FAMILY} of its family are. */
    private void enqueue(String address, String key, int depth) {
        if (key == null || seen.contains(key)) return;
        String family = PageKey.family(key);
        if (family != null && families.merge(family, 1, Integer::sum) > PER_FAMILY) return;
        seen.add(key);
        queue.add(new Visit(address, key, depth));
    }

    /** Whether a link is never followed: a way out, or one that deletes, empties or undoes something. */
    static boolean risky(String name, String href) {
        String address = href == null ? "" : href;
        if (WAY_OUT.matcher(name).find() || WAY_OUT.matcher(address).find()) return true;
        return UNDOES.matcher(name.strip()).lookingAt() || UNDOES_IN_ADDRESS.matcher(address).find();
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
     * Whether a link's {@code href} says where it leads: a route of a single-page application ({@code #/cart}) does;
     * "#", "javascript:" or none leave it to a script.
     */
    private static boolean followsAnAddress(String href) {
        String written = href == null ? "" : href.strip();
        if (written.isEmpty() || written.regionMatches(true, 0, "javascript:", 0, 11)) return false;
        return !written.startsWith("#") || written.startsWith("#/") || written.startsWith("#!/");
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

    /** The map of the pages found, their links to those alone: a link to a page that was not there, or not reached, says nothing true. */
    private Outcome outcome(String analysedAt, String note, boolean needsLogin) {
        List<SiteMap.Page> mapped = pages.values().stream()
                .map(page -> page.withLinks(page.links().stream().filter(link -> pages.containsKey(link.to())).toList()))
                .toList();
        return new Outcome(new SiteMap(origin.toString(), analysedAt, note, mapped, ""), note, needsLogin);
    }
}
