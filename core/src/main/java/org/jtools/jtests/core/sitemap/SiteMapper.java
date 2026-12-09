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
import org.jtools.jtests.core.port.Browser.PageOutline;

/**
 * A site's pages found as a person browsing it would find them, out of sight: the site opened and logged in, then
 * each page's links followed — by their address, or clicked when a script follows them —, {@value #MAX_DEPTH} links
 * deep and {@value #MAX_PAGES} pages at most. It never presses a button nor sends a form, and never follows a link
 * named like a way out or a deletion (Log out, Reset, Delete…): mapping a site changes nothing on it. What the pages
 * show is scrubbed of the login.
 */
public final class SiteMapper {

    static final int MAX_PAGES = 30;
    static final int MAX_DEPTH = 3;
    /** How many links a page has clicked at most: those its script follows, which an address does not say. */
    static final int MAX_CLICKS = 15;
    static final Duration MAX_TIME = Duration.ofMinutes(3);
    static final int MAX_CONTROLS = 15;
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

    private final Browser browser;
    private final URI origin;
    private final Credentials login;
    private final Clock clock;
    private final Progress progress;
    private final Map<String, SiteMap.Page> pages = new LinkedHashMap<>();
    private final Queue<Visit> queue = new ArrayDeque<>();
    /** The pages mapped or waiting to be: each is visited once. */
    private final Set<String> seen = new HashSet<>();

    private SiteMapper(Browser browser, URI origin, Credentials login, Clock clock, Progress progress) {
        this.browser = browser;
        this.origin = origin;
        this.login = login;
        this.clock = clock;
        this.progress = progress;
    }

    /** Maps the site at that address with that browser, logged in with {@code login} when its page asks for one. */
    public static Outcome map(Browser browser, URI site, Credentials login, Clock clock, Progress progress) throws BrowserException {
        return new SiteMapper(browser, WebAddress.originOf(site), login, clock, progress).run(site);
    }

    private Outcome run(URI site) throws BrowserException {
        Instant deadline = clock.instant().plus(MAX_TIME);
        String analysedAt = WHEN.format(clock.instant().atZone(clock.getZone()));
        browser.open(site, Credentials.none());
        PageOutline first = browser.outline();
        boolean loggedIn = false;
        if (browser.asksForLogin()) {
            // the login page as it is before logging in; not visited again once logged in
            String key = key(first.url());
            if (key != null) {
                pages.put(key, page(key, first, List.of()));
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
            pages.put(key, page(key, outline, links(outline, key, visit.depth(), deadline)));
        }
        return outcome(analysedAt, "");
    }

    /** Where the page's links lead, the pages they reach queued; a link its script follows is clicked, then the page opened again. */
    private List<SiteMap.Link> links(PageOutline outline, String key, int depth, Instant deadline) throws BrowserException {
        List<SiteMap.Link> links = new ArrayList<>();
        Map<String, Integer> namesPerPage = new HashMap<>();
        int clicks = 0;
        for (OutlineLink link : outline.links()) {
            String name = name(link.name());
            if (risky(name, link.href())) continue;
            String to;
            String address;
            if (followsAnAddress(link.href())) {
                address = link.address();
                to = key(address);
            } else {
                if (!link.visible() || ACTS.matcher(name).lookingAt() || clicks >= MAX_CLICKS || depth >= MAX_DEPTH || progress.stopAsked()
                        || clock.instant().isAfter(deadline)) continue;
                clicks++;
                try {
                    address = browser.follow(link);
                } catch (BrowserException notFollowed) {
                    address = outline.url();
                }
                // back on the page as it was, its links where they were
                browser.visit(URI.create(outline.url()));
                to = key(address);
            }
            if (to == null || to.equals(key)) continue;
            if (depth < MAX_DEPTH) enqueue(address, to, depth + 1);
            SiteMap.Link found = new SiteMap.Link(name, to);
            if (name.isEmpty() || links.contains(found) || links.size() >= MAX_LINKS) continue;
            if (namesPerPage.merge(to, 1, Integer::sum) <= NAMES_PER_PAGE) links.add(found);
        }
        return links;
    }

    /**
     * The key of an address of the site; none for one that shows the login — {@code /users/alice} —: such a page is
     * left out of the map, which never holds the login.
     */
    private String key(String address) {
        return address == null || !login.scrub(address).equals(address) ? null : PageKey.of(origin, address);
    }

    private void enqueue(String address, String key, int depth) {
        if (key != null && seen.add(key)) queue.add(new Visit(address, key, depth));
    }

    /** What the map keeps of the page, scrubbed of the login: its buttons and fields of one name told once, with how many. */
    private SiteMap.Page page(String key, PageOutline outline, List<SiteMap.Link> links) {
        Map<String, Integer> controls = new LinkedHashMap<>();
        for (String control : outline.controls()) controls.merge(control(control), 1, Integer::sum);
        List<String> shown = controls.entrySet().stream().limit(MAX_CONTROLS)
                .map(control -> control.getKey() + (control.getValue() > 1 ? " ×" + control.getValue() : "")).toList();
        List<String> headings = outline.headings().stream().map(this::name).filter(heading -> !heading.isEmpty()).distinct().limit(6).toList();
        return new SiteMap.Page(key, name(outline.title()), headings, shown, links);
    }

    /** {@code role "name"}, as the map's file writes it. */
    private String control(String control) {
        int quote = control.indexOf('"');
        if (quote < 1) return "element \"" + name(control) + "\"";
        String role = control.substring(0, quote).strip().toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z]", "");
        String name = control.substring(quote + 1, control.endsWith("\"") ? control.length() - 1 : control.length());
        return (role.isEmpty() ? "element" : role) + " \"" + name(name) + "\"";
    }

    /** A text of the page as the map writes it: scrubbed of the login, on one line, without the file's own marks. */
    private String name(String text) {
        String one = login.scrub(text == null ? "" : text).replaceAll("\\s+", " ").replace('"', '\'').replace(';', ',').strip();
        return one.length() > 60 ? one.substring(0, 60).strip() + "…" : one;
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

    /** Whether a link's {@code href} says where it leads; "#", "javascript:" or none leave it to a script. */
    private static boolean followsAnAddress(String href) {
        String written = href == null ? "" : href.strip();
        return !written.isEmpty() && !written.startsWith("#") && !written.regionMatches(true, 0, "javascript:", 0, 11);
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
                .map(page -> new SiteMap.Page(page.key(), page.title(), page.headings(), page.controls(),
                        page.links().stream().filter(link -> pages.containsKey(link.to())).toList()))
                .toList();
        return new Outcome(new SiteMap(origin.toString(), analysedAt, note, mapped, ""), note, needsLogin);
    }
}
