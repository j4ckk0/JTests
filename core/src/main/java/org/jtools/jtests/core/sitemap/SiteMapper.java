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
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.LoginLimit;
import org.jtools.jtests.core.WebAddress;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.port.Browser.OutlineForm;
import org.jtools.jtests.core.port.Browser.OutlineLink;
import org.jtools.jtests.core.port.Browser.OutlineOpener;
import org.jtools.jtests.core.port.Browser.OutlineWay;
import org.jtools.jtests.core.port.Browser.PageOutline;
import org.jtools.jtests.core.port.Browser.TooManyRequests;

/**
 * A site's pages found as a person browsing it would find them, out of sight: the site opened and logged in, its links
 * followed (clicked when a script follows them), the buttons of its navigation pressed, its menus, tabs and lists opened, its forms filled
 * ({@link FormValues}) and their buttons pressed for the sub-forms and pages they show — {@value #MAX_DEPTH} deep,
 * {@value #MAX_PAGES} pages at most. Mapping changes nothing on the site beyond what opening its pages does: once logged in, whatever
 * is clicked, the browser sends reads only ({@link Browser#onlyReadOnceOpened}), a write a button sent is stopped and told on its form, and a browser that cannot keep to reads presses no form. Never
 * a form's sending button ({@link #pressable}), a form asking for a password or a file, nor a link named like a way out
 * or a deletion ({@link #risky}), which a read may do. What the pages show is scrubbed of the login.
 */
public final class SiteMapper {

    static final int MAX_PAGES = 30;
    static final int MAX_DEPTH = 4;
    /** How many buttons of a page's forms, and of the sub-forms they show, are pressed at most. */
    static final int MAX_PRESSES = 8;
    /** How many links a page has clicked at most: those its script follows, which an address does not say. */
    static final int MAX_CLICKS = 15;
    /**
     * How many buttons that open a menu, a tab or a list a page has clicked at most; each name once for the whole site,
     * whose menu is on every page.
     */
    static final int MAX_OPENERS = 4;
    /** A page whose links and navigation lead to fewer pages than that has its other buttons pressed, for the pages they may lead to. */
    static final int FEW_PAGES = 3;
    /** How many pages of one family — {@code /orders/12}, {@code /orders/13}… — are visited: they show one page with other data. */
    static final int PER_FAMILY = 3;
    static final Duration MAX_TIME = Duration.ofMinutes(3);
    static final int MAX_LINKS = 20;
    /** How many more a page keeps, up to that, when they lead to pages no link kept yet leads to. */
    static final int MOST_LINKS = 40;
    /** How many pages in a row may fail to open before the site is taken as gone. */
    static final int MOST_FAILURES = 3;
    /** How many of a page's links that lead to the same page are kept: six products' links say one thing. */
    static final int NAMES_PER_PAGE = 3;
    /** How many of the pages not read the map's note names. */
    private static final int MISSING_NAMED = 3;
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
    /**
     * A form's button that opens another form rather than sending this one, though named like an action: "Add an
     * address", "Edit the delivery".
     */
    static final Pattern OPENS_A_FORM = Pattern.compile("(?iu)(add|edit|ajouter|modifier)(?!\\p{L})");
    /** How a button that opens something ends, though named like an action: "Create…". */
    private static final Pattern ASKS_MORE = Pattern.compile("(…|\\.\\.\\.)\\s*$");
    private static final Pattern LANGUAGE_IN_ADDRESS = Pattern.compile("(?i)[?&](lang|language|locale|hl)=");
    /** How each language calls itself, in lower case, those of a few letters aside: they may be anything. */
    private static final Set<String> LANGUAGES = Arrays.stream(Locale.getAvailableLocales())
            .map(locale -> locale.getDisplayLanguage(locale).toLowerCase(Locale.ROOT)).filter(name -> name.length() >= 4 || name.matches("(?U).*[^\\p{ASCII}].*"))
            .collect(Collectors.toUnmodifiableSet());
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

        /** Leaves a site that takes no login for now ({@link LoginLimit}) alone that long; false when asked to stop meanwhile. */
        boolean leaveAlone(int seconds);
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
    /** The pages waiting that are one more of a kind already queued: read once the others were read and tried. */
    private final Queue<Visit> copies = new ArrayDeque<>();
    /** The pages a link kept leads to. */
    private final Set<String> linked = new HashSet<>();
    /** The kinds of pages queued so far. */
    private final Set<String> kinds = new HashSet<>();
    /** The pages mapped or waiting to be: each is visited once. */
    private final Set<String> seen = new HashSet<>();
    /** How many pages of each family are mapped or waiting to be. */
    private final Map<String, Integer> families = new HashMap<>();
    /** The names of the buttons opened so far, on any page. */
    private final Set<String> opened = new HashSet<>();
    /** The links a script follows that led to no page: a site's menu, on every page, is tried once. */
    private final Set<String> ledNowhere = new HashSet<>();
    /** Where each button that is a way to a page led, by its role and name: a bar on every page is tried once; empty for nowhere. */
    private final Map<String, String> waysLed = new HashMap<>();
    /** The pages read, whose menus, scripts' links and forms are still to be tried. */
    private final Queue<Visit> toTry = new ArrayDeque<>();
    /** The pages tried that hold buttons not said to be navigation: pressed last, with the time the rest left. */
    private final Queue<Visit> toPress = new ArrayDeque<>();
    private Instant deadline;
    /** The form of the login page, by which that page is known again; null when it has none. */
    private OutlineForm loginForm;
    /** How many times the site was left alone until it takes a login again. */
    private int waits;
    /** Whether the browser sends nothing but reads: only then are forms' buttons pressed. */
    private boolean onlyReads;
    /** The forms' buttons pressed so far, on any page, by the form's name and fields: a search in every page's header is pressed once. */
    private final Set<String> pressed = new HashSet<>();
    /** The pages a link leads to that were not read: one that did not open, or lies deeper than the analysis goes. */
    private final Set<String> notRead = new LinkedHashSet<>();
    /** The pages that are not there: a link to one leaves nothing out of the map. */
    private final Set<String> gone = new HashSet<>();
    /** The buttons that open something, left closed on a page that has many; another page may open them. */
    private final Set<String> leftClosed = new HashSet<>();
    /** Whether a link a script follows, or a menu, could not be tried on a page read: where it leads is not known. */
    private boolean triedInPart;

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
        String analysedAt = WHEN.format(clock.instant().atZone(clock.getZone()));
        open(site);
        PageOutline first = browser.outline();
        boolean loggedIn = false;
        if (browser.asksForLogin()) {
            loginForm = passwordForm(first);
            // the login page as it is before logging in; not visited again once logged in
            String key = key(first.url());
            if (key != null) {
                pages.put(key, reading.page(key, first, List.of(), List.of(), false));
                seen.add(key);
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
            String landed = key(first.url());
            if (landed != null && landed.equals(key)) {
                pages.remove(landed);
                seen.remove(landed);
            }
        }
        // the time is the map's: what the site had JTests wait before the login is not taken from it
        deadline = clock.instant().plus(MAX_TIME);
        try {
            browser.onlyReadOnceOpened();
            onlyReads = true;
        } catch (BrowserException cannot) {
            // a browser that cannot keep to reads maps the links alone
        }
        enqueue(first.url(), key(first.url()), 0);
        // the page the login answered with, without leading to an address of its own: opened again, it may be the login form, or nothing
        Visit landing = loggedIn ? queue.peek() : null;
        int failures = 0;
        // every page its links reach is read first, then what each shows is tried: a map stopped by its time knows the site's breadth
        while (!queue.isEmpty() || !toTry.isEmpty() || !copies.isEmpty() || !toPress.isEmpty()) {
            if (progress.stopAsked()) return outcome(analysedAt, "Stopped: the pages found until then are mapped.");
            if (clock.instant().isAfter(deadline)) return outcome(analysedAt, "The analysis took " + MAX_TIME.toMinutes() + " minutes: it stops there.");
            boolean full = pages.size() >= MAX_PAGES;
            if (full && toTry.isEmpty()) break;
            if (queue.isEmpty() && toTry.isEmpty() && !full && !copies.isEmpty()) queue.add(copies.poll());
            boolean trying = full || queue.isEmpty();
            boolean pressing = trying && toTry.isEmpty();
            Visit visit = pressing ? toPress.poll() : trying ? toTry.poll() : queue.poll();
            if (pressing && !leadsToFew(visit.key())) continue;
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
                    if (trying) triedInPart = true;
                    else notRead.add(visit.key());
                    continue;
                }
                if (!asShown && pages.isEmpty()) throw notOpened;
                if (!asShown) return outcome(analysedAt, "The site stopped answering: the pages found until then are mapped.");
            }
            if (notThere(outline)) {
                gone.add(visit.key());
                continue;
            }
            if (loggedIn && !asShown && isTheLogin(outline)) return outcome(analysedAt, "The site logged JTests out at " + visit.key() + ": the map stops there.");
            String key = key(outline.url());
            if (trying) {
                // the page tried is the one read: a site may answer another by now
                if (!visit.key().equals(key)) triedInPart = true;
                else if (pressing) pressButtons(outline, key, visit.depth());
                else tryOut(outline, key, visit.depth());
                continue;
            }
            if (key == null || pages.containsKey(key)) continue;
            seen.add(key);
            progress.at(key, pages.size() + 1);
            Found found = new Found();
            for (OutlineLink link : outline.links()) if (followsAnAddress(link.href())) take(link, null, outline, key, visit.depth(), found);
            pages.put(key, reading.page(key, outline, List.of(), found.links, false));
            // what it holds cannot be tried on a page that does not open again
            if (hasToTry(outline, visit.depth())) {
                if (asShown) triedInPart = true;
                else toTry.add(new Visit(outline.url(), key, visit.depth()));
            }
        }
        if (toPress.stream().anyMatch(visit -> leadsToFew(visit.key()))) triedInPart = true;
        return outcome(analysedAt, queue.isEmpty() && copies.isEmpty() ? leftOut(loggedIn) : MAX_PAGES + " pages mapped: the map stops there.");
    }

    /**
     * What the map lacks though every page queued was read; empty when nothing is known to be missing. Only a map that
     * lacks nothing may say of an address that it is no page of the site.
     */
    private String leftOut(boolean loggedIn) {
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
        if (triedInPart || !opened.containsAll(leftClosed)) return "Some of its menus or links could not be tried: the site may have other pages.";
        return "";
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

    /** Whether a page shows more than its links' addresses say: links a script follows, buttons that open something, forms. */
    private boolean hasToTry(PageOutline outline, int depth) {
        return !openers(outline).isEmpty() || !outline.ways().isEmpty() || outline.links().stream().anyMatch(link -> link.visible() && !followsAnAddress(link.href()))
                || onlyReads && depth < MAX_DEPTH && outline.forms().stream().anyMatch(FormValues::fillable);
    }

    /** What a page read shows once its menus are opened, its scripts' links clicked and its forms' buttons pressed, added to it. */
    private void tryOut(PageOutline outline, String key, int depth) throws BrowserException {
        List<String> revealed = new ArrayList<>();
        List<SiteMap.Link> links = exploreLinks(outline, key, depth, revealed);
        SiteMap.Page page = reading.page(key, outline, revealed, links, false);
        pages.put(key, page);
        if (onlyReads && depth < MAX_DEPTH && outline.forms().stream().anyMatch(FormValues::fillable)) {
            pages.put(key, pressForms(page, outline, depth));
        }
        if (outline.ways().stream().anyMatch(way -> !way.navigates())) toPress.add(new Visit(outline.url(), key, depth));
    }

    /** Whether a page is linked to hardly any other: its site may be browsed by buttons it does not say are its navigation. */
    private boolean leadsToFew(String key) {
        return pages.get(key).links().stream().map(SiteMap.Link::to).distinct().count() < FEW_PAGES;
    }

    /** The page's buttons its site does not say are its navigation pressed, those that lead to another page added to its links. */
    private void pressButtons(PageOutline outline, String key, int depth) throws BrowserException {
        Found found = new Found();
        found.links.addAll(pages.get(key).links());
        takeWays(outline.ways().stream().filter(way -> !way.navigates()).toList(), null, outline, key, depth, found);
        pages.put(key, pages.get(key).withLinks(found.links));
    }

    /**
     * Where the page's links lead, the pages they reach queued; then the links its menus, tabs and lists show, each
     * opened in turn. A link a script follows is clicked — its menu opened first —, then the page opened again; so is
     * the page once a menu was opened. The buttons and fields an opened one shows join {@code revealed}.
     */
    private List<SiteMap.Link> exploreLinks(PageOutline outline, String key, int depth, List<String> revealed) throws BrowserException {
        Found found = new Found();
        for (OutlineLink link : outline.links()) {
            if (!take(link, null, outline, key, depth, found)) {
                triedInPart = true;
                return found.links;
            }
        }
        if (!takeWays(outline.ways().stream().filter(OutlineWay::navigates).toList(), null, outline, key, depth, found)) return found.links;
        List<OutlineOpener> openers = openers(outline);
        openers.stream().skip(MAX_OPENERS).map(OutlineOpener::name).forEach(leftClosed::add);
        for (OutlineOpener opener : openers.subList(0, Math.min(MAX_OPENERS, openers.size()))) {
            if (progress.stopAsked() || clock.instant().isAfter(deadline)) {
                triedInPart = true;
                break;
            }
            opened.add(opener.name());
            PageOutline open;
            try {
                open = browser.expand(opener);
            } catch (BrowserException notOpened) {
                open = null;
            }
            // closed again: the page as it was, its links where they were
            boolean back = backTo(outline.url(), List.of());
            if (!back || open == null) triedInPart = true;
            if (!back) return found.links;
            if (open == null) continue;
            // a button that led to another page — a restaurant's Menu —: that page, queued, not this one's menu
            String led = key(open.url());
            if (!key.equals(led)) {
                enqueue(open.url(), led, depth + 1);
                continue;
            }
            revealed.addAll(added(outline.controls(), open.controls()));
            for (OutlineLink link : open.links()) {
                if (link.visible() && outline.links().stream().noneMatch(before -> before.visible() && sameLink(before, link))) {
                    if (!take(link, opener, outline, key, depth, found)) {
                        triedInPart = true;
                        return found.links;
                    }
                }
            }
            List<OutlineWay> entries = open.ways().stream().filter(OutlineWay::navigates)
                    .filter(way -> outline.ways().stream().noneMatch(before -> sameWay(before, way))).toList();
            if (!takeWays(entries, opener, outline, key, depth, found)) return found.links;
        }
        return found.links;
    }

    /**
     * The buttons that lead to another page kept as the page's links are, each pressed — its menu opened first —, then
     * the page opened again; one tried on another page is not pressed again, and leads where it led there. Never one
     * named like an action, and nothing it sends reaches the site; false when the page could not be opened again.
     */
    private boolean takeWays(List<OutlineWay> ways, OutlineOpener opener, PageOutline outline, String key, int depth, Found found) throws BrowserException {
        if (!onlyReads) return true;
        for (OutlineWay way : ways) {
            String name = reading.text(way.name());
            // several of one name act each on its own item: where one leads does not say where the others do
            boolean several = ways.stream().filter(other -> sameWay(other, way)).count() > 1;
            if (name.isEmpty() || several && !way.navigates() || risky(name, "") || ACTS.matcher(name).lookingAt()) continue;
            String to = waysLed.get(way.role() + " " + way.name());
            if (to == null) {
                if (found.clicks >= MAX_CLICKS || depth >= MAX_DEPTH || progress.stopAsked() || clock.instant().isAfter(deadline)) {
                    triedInPart = true;
                    return true;
                }
                found.clicks++;
                String address;
                try {
                    if (opener != null) browser.expand(opener);
                    address = browser.follow(way);
                } catch (BrowserException notFollowed) {
                    address = outline.url();
                }
                to = key(address);
                if (to == null || to.equals(key)) to = "";
                waysLed.put(way.role() + " " + way.name(), to);
                if (!to.isEmpty()) enqueue(address, to, depth + 1);
                if (!backTo(outline.url(), List.of())) {
                    triedInPart = true;
                    return false;
                }
            }
            if (to.isEmpty() || to.equals(key)) continue;
            SiteMap.Link kept = new SiteMap.Link(name, to, way.role()).inTheMenu(opener == null ? "" : reading.text(opener.name()));
            if (!found.links.contains(kept) && hasRoom(found, to)) keep(found, kept);
        }
        return true;
    }

    private static boolean sameWay(OutlineWay one, OutlineWay other) { return one.role().equals(other.role()) && one.name().equals(other.name()); }

    /** A link of the page kept, and the page it leads to queued — clicked first when a script follows it, after its menu is opened; false when the page could not be opened again. */
    private boolean take(OutlineLink link, OutlineOpener opener, PageOutline outline, String key, int depth, Found found) {
        String name = reading.text(link.name());
        if (risky(name, link.href())) return true;
        String address;
        if (followsAnAddress(link.href())) {
            address = link.address();
        } else {
            if (!link.visible() || ACTS.matcher(name).lookingAt() || ledNowhere.contains(name)) return true;
            if (found.clicks >= MAX_CLICKS || depth >= MAX_DEPTH || progress.stopAsked() || clock.instant().isAfter(deadline)) {
                triedInPart = true;
                return true;
            }
            found.clicks++;
            try {
                if (opener != null) browser.expand(opener);
                address = browser.follow(link);
            } catch (BrowserException notFollowed) {
                triedInPart = true;
                address = outline.url();
            }
            // back on the page as it was, its links where they were
            if (!backTo(outline.url(), List.of())) return false;
        }
        String to = key(address);
        if (!followsAnAddress(link.href()) && (to == null || to.equals(key))) ledNowhere.add(name);
        if (to == null || to.equals(key)) return true;
        enqueue(address, to, depth + 1);
        SiteMap.Link kept = new SiteMap.Link(name, to).inTheMenu(opener == null ? "" : reading.text(opener.name()));
        int known = found.links.indexOf(kept);
        if (known < 0 && opener != null) known = hidden(found.links, kept);
        // read first as a link the page holds, out of view: the menu that shows it is known now, and its name as it shows it
        if (known >= 0 && opener != null && found.links.get(known).menu().isEmpty()
                && outline.links().stream().noneMatch(one -> one.visible() && reading.text(one.name()).equals(name))) {
            found.links.set(known, kept);
        }
        if (name.isEmpty() || known >= 0 || !hasRoom(found, to)) return true;
        if (found.namesPerPage.merge(to, 1, Integer::sum) <= NAMES_PER_PAGE) keep(found, kept);
        return true;
    }

    /** Whether a page's links have room for one to that page: the site's menu, on every page, never takes the place of what this page alone leads to. */
    private boolean hasRoom(Found found, String to) {
        return found.links.size() < MAX_LINKS || found.links.size() < MOST_LINKS && !linked.contains(to);
    }

    private void keep(Found found, SiteMap.Link link) {
        found.links.add(link);
        linked.add(link.to());
    }

    /** Where that link is among those, its capitals aside: a style sheet writes them once it is in view only; -1 when it is not. */
    private static int hidden(List<SiteMap.Link> links, SiteMap.Link shown) {
        for (int i = 0; i < links.size(); i++) {
            if (links.get(i).to().equals(shown.to()) && links.get(i).name().equalsIgnoreCase(shown.name())) return i;
        }
        return -1;
    }

    /** A button of a form pressed, its fields filled first: one step of the way to a sub-form, played again to come back to it. */
    private record Press(OutlineForm form, String button) {}

    /** What pressing a page's forms' buttons found: its forms with the sub-forms they showed, the pages they led to. */
    private static final class Pressing {
        final String key, address;
        final List<SiteMap.Form> forms;
        final List<SiteMap.Link> links;
        int presses;

        Pressing(SiteMap.Page page, String address) {
            this.key = page.key();
            this.address = address;
            this.forms = new ArrayList<>(page.forms());
            this.links = new ArrayList<>(page.links());
        }

        void shown(SiteMap.Form form) {
            if (forms.stream().noneMatch(form::same)) forms.add(form);
        }

        void stopped(SiteMap.Form form, String write) {
            for (int i = 0; i < forms.size(); i++) {
                if (forms.get(i).same(form)) {
                    forms.set(i, forms.get(i).withWriteStopped(write));
                    return;
                }
            }
            forms.add(form.withWriteStopped(write));
        }
    }

    /** The page with what its forms' buttons showed: sub-forms, and links to the pages they led to. */
    private SiteMap.Page pressForms(SiteMap.Page page, PageOutline outline, int depth) throws BrowserException {
        Pressing found = new Pressing(page, outline.url());
        explore(found, outline, outline.forms(), depth, List.of());
        return page.withForms(found.forms).withLinks(found.links);
    }

    /**
     * Each button of the forms in view pressed in turn, their fields filled: a sub-form it shows is pressed in turn,
     * one level deeper; a page it leads to is mapped as it shows then; a write it sends, stopped, is told on its form.
     * After each, the page is opened again and the presses that led there played again.
     */
    private void explore(Pressing found, PageOutline state, List<OutlineForm> toPress, int depth, List<Press> chain) throws BrowserException {
        if (depth >= MAX_DEPTH) return;
        for (OutlineForm form : toPress) {
            if (!FormValues.fillable(form)) continue;
            SiteMap.Form read = reading.form(form);
            for (String button : form.buttons()) {
                if (!pressable(reading.text(nameOf(button)))) continue;
                if (!pressed.add(read.name() + read.fields() + button)) continue;
                if (found.presses >= MAX_PRESSES || progress.stopAsked() || clock.instant().isAfter(deadline)) return;
                found.presses++;
                // what the page sent on its own until now is not this button's
                browser.takeRefusedWrites();
                PageOutline after;
                try {
                    after = browser.press(form, FormValues.of(form, LocalDate.now(clock)), button);
                } catch (BrowserException notPressed) {
                    after = null;
                }
                List<String> writes = browser.takeRefusedWrites();
                if (!writes.isEmpty()) {
                    for (String write : writes) found.stopped(read, reading.control(button) + " → " + reading.text(write));
                } else if (after != null) {
                    String to = key(after.url());
                    if (to != null && !to.equals(found.key)) {
                        ledTo(found, after, to, button, depth + 1);
                    } else if (to != null) {
                        List<OutlineForm> shown = after.forms().stream().filter(one -> state.forms().stream().noneMatch(before -> sameForm(before, one)))
                                .toList();
                        for (OutlineForm sub : shown) found.shown(reading.form(sub).openedBy(reading.control(button)));
                        List<Press> deeper = new ArrayList<>(chain);
                        deeper.add(new Press(form, button));
                        if (!shown.isEmpty()) explore(found, after, shown, depth + 1, deeper);
                    }
                }
                if (!backTo(found.address, chain)) return;
            }
        }
    }

    /** A page a form's button led to, mapped as it showed then, linked by that button; the pages its own links lead to queued. */
    private void ledTo(Pressing found, PageOutline after, String to, String button, int depth) {
        SiteMap.Link link = new SiteMap.Link(reading.text(nameOf(button)), to, "button");
        if (!found.links.contains(link)) found.links.add(link);
        if (pages.containsKey(to) || seen.contains(to)) return;
        if (pages.size() >= MAX_PAGES) {
            notRead.add(to);
            return;
        }
        seen.add(to);
        List<SiteMap.Link> links = new ArrayList<>();
        for (OutlineLink one : after.links()) {
            String name = reading.text(one.name());
            if (!one.visible() || !followsAnAddress(one.href()) || risky(name, one.href())) continue;
            String next = key(one.address());
            if (next == null || next.equals(to)) continue;
            enqueue(one.address(), next, depth + 1);
            SiteMap.Link kept = new SiteMap.Link(name, next);
            if (!name.isEmpty() && !links.contains(kept) && links.size() < MAX_LINKS) links.add(kept);
        }
        pages.put(to, reading.page(to, after, List.of(), links, false));
    }

    /** The page opened again, and the presses that led to the state explored played again; false when one cannot be. */
    private boolean backTo(String address, List<Press> chain) {
        try {
            browser.visit(URI.create(address));
            for (Press press : chain) browser.press(press.form(), FormValues.of(press.form(), LocalDate.now(clock)), press.button());
            browser.takeRefusedWrites();
            return true;
        } catch (BrowserException | IllegalArgumentException lost) {
            return false;
        }
    }

    /** Whether a button of a form is pressed: not one that sends it, nor a way out or a deletion; "Add", "Edit" are. */
    static boolean pressable(String name) {
        String stripped = name.strip();
        if (stripped.isEmpty() || risky(stripped, "")) return false;
        return !ACTS.matcher(stripped).lookingAt() || OPENS_A_FORM.matcher(stripped).lookingAt();
    }

    /** {@code Next} of {@code button "Next"}. */
    private static String nameOf(String control) {
        int quote = control.indexOf('"');
        return quote < 0 ? control : control.substring(quote + 1, control.endsWith("\"") && control.length() > quote + 1 ? control.length() - 1 : control.length());
    }

    private static boolean sameForm(OutlineForm one, OutlineForm other) {
        return one.name().equals(other.name()) && one.fields().equals(other.fields());
    }

    /** The page's buttons that open something, those to open — {@value #MAX_OPENERS} at most —: not one opened already on another page, nor one named like an action. */
    private List<OutlineOpener> openers(PageOutline outline) {
        return outline.openers().stream().filter(opener -> {
            String name = reading.text(opener.name());
            return !name.isEmpty() && !opened.contains(opener.name()) && !risky(name, "") && (!ACTS.matcher(name).lookingAt() || ASKS_MORE.matcher(opener.name()).find());
        }).toList();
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
        return PageKey.of(origin, address, login);
    }

    /** The page queued, unless it is queued already, deeper than the analysis goes, or {@value #PER_FAMILY} of its family are. */
    private void enqueue(String address, String key, int depth) {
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

    /** Whether that is how a language calls itself, alone or with its country: "Français", "Português do Brasil". */
    static boolean isALanguage(String name) {
        String called = name.strip().toLowerCase(Locale.ROOT);
        return LANGUAGES.contains(called) || LANGUAGES.contains(called.split("[\\s(]", 2)[0]) || called.startsWith("bahasa ");
    }

    /**
     * Whether a link is never followed: a way out, one that deletes, empties or undoes something, or one that changes
     * the site's language — which a site may keep for the account, by a mere read.
     */
    public static boolean risky(String name, String href) {
        String address = href == null ? "" : href;
        if (WAY_OUT.matcher(name).find() || WAY_OUT.matcher(address).find()) return true;
        return UNDOES.matcher(name.strip()).lookingAt() || UNDOES_IN_ADDRESS.matcher(address).find()
                || LANGUAGE_IN_ADDRESS.matcher(address).find() || isALanguage(name);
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

    /** The map of the pages found, without the links to a page that is not there; one that was not reached in time keeps its links, which name it. */
    private Outcome outcome(String analysedAt, String note, boolean needsLogin) {
        List<SiteMap.Page> mapped = pages.values().stream()
                .map(page -> page.withLinks(page.links().stream().filter(link -> !gone.contains(link.to())).toList()))
                .toList();
        return new Outcome(new SiteMap(origin.toString(), analysedAt, note, mapped, ""), note, needsLogin);
    }
}
