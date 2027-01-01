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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.port.Browser.OutlineLink;
import org.jtools.jtests.core.port.Browser.OutlineOpener;
import org.jtools.jtests.core.port.Browser.OutlineWay;
import org.jtools.jtests.core.port.Browser.PageOutline;

/**
 * Where a page's links, menus and buttons lead, for a site's map: each followed as a person would, the page opened again
 * after, and the pages they reach queued. Never one that {@link RiskyNames} names, nor one tried on another page already.
 */
final class LinkExplorer {

    /** How many links a page has clicked at most: those its script follows, which an address does not say. */
    static final int MAX_CLICKS = 15;
    /**
     * How many buttons that open a menu, a tab or a list a page has clicked at most; each name once for the whole site,
     * whose menu is on every page.
     */
    static final int MAX_OPENERS = 4;
    /** A page whose links and navigation lead to fewer pages than that has its other buttons pressed, for the pages they may lead to. */
    static final int FEW_PAGES = 3;
    static final int MAX_LINKS = 20;
    /** How many more a page keeps, up to that, when they lead to pages no link kept yet leads to. */
    static final int MOST_LINKS = 40;
    /** How many of a page's links that lead to the same page are kept: six products' links say one thing. */
    static final int NAMES_PER_PAGE = 3;

    /** A page's links as they are found: those kept, how many lead to each page, how many were clicked. */
    private static final class Found {
        final List<SiteMap.Link> links = new ArrayList<>();
        final Map<String, Integer> namesPerPage = new HashMap<>();
        int clicks;
    }

    private final SiteSurvey survey;
    /** The pages a link kept leads to. */
    private final Set<String> linked = new HashSet<>();
    /** The names of the buttons opened so far, on any page. */
    private final Set<String> opened = new HashSet<>();
    /** The links a script follows that led to no page: a site's menu, on every page, is tried once. */
    private final Set<String> ledNowhere = new HashSet<>();
    /** Where each button that is a way to a page led, by its role and name: a bar on every page is tried once; empty for nowhere. */
    private final Map<String, String> waysLed = new HashMap<>();
    /** The buttons that open something, left closed on a page that has many; another page may open them. */
    private final Set<String> leftClosed = new HashSet<>();

    LinkExplorer(SiteSurvey survey) { this.survey = survey; }

    /** Whether a page has a button that opens something left closed, that no other page opened. */
    boolean leftMenusClosed() { return !opened.containsAll(leftClosed); }

    /** The links of a page whose address says where they lead, the pages they reach queued. */
    List<SiteMap.Link> written(PageOutline outline, String key, int depth) {
        Found found = new Found();
        for (OutlineLink link : outline.links()) if (SiteSurvey.followsAnAddress(link.href())) take(link, null, outline, key, depth, found);
        return found.links;
    }

    /** Whether a page shows more than its links' addresses say: links a script follows, buttons that open something or lead to a page. */
    boolean hasToTry(PageOutline outline) {
        return !openers(outline).isEmpty() || !outline.ways().isEmpty()
                || outline.links().stream().anyMatch(link -> link.visible() && !SiteSurvey.followsAnAddress(link.href()));
    }

    /** Whether a page is linked to hardly any other: its site may be browsed by buttons it does not say are its navigation. */
    boolean leadsToFew(String key) {
        return survey.pages.get(key).links().stream().map(SiteMap.Link::to).distinct().count() < FEW_PAGES;
    }

    /** The page's buttons its site does not say are its navigation pressed, those that lead to another page added to its links. */
    void pressButtons(PageOutline outline, String key, int depth) throws BrowserException {
        Found found = new Found();
        found.links.addAll(survey.pages.get(key).links());
        takeWays(outline.ways().stream().filter(way -> !way.navigates()).toList(), null, outline, key, depth, found);
        survey.pages.put(key, survey.pages.get(key).withLinks(found.links));
    }

    /**
     * Where the page's links lead, the pages they reach queued; then the links its menus, tabs and lists show, each
     * opened in turn. A link a script follows is clicked — its menu opened first —, then the page opened again; so is
     * the page once a menu was opened. The buttons and fields an opened one shows join {@code revealed}.
     */
    List<SiteMap.Link> explore(PageOutline outline, String key, int depth, List<String> revealed) throws BrowserException {
        Found found = new Found();
        for (OutlineLink link : outline.links()) {
            if (!take(link, null, outline, key, depth, found)) {
                survey.triedInPart = true;
                return found.links;
            }
        }
        if (!takeWays(outline.ways().stream().filter(OutlineWay::navigates).toList(), null, outline, key, depth, found)) return found.links;
        List<OutlineOpener> openers = openers(outline);
        openers.stream().skip(MAX_OPENERS).map(OutlineOpener::name).forEach(leftClosed::add);
        for (OutlineOpener opener : openers.subList(0, Math.min(MAX_OPENERS, openers.size()))) {
            if (survey.isOver()) {
                survey.triedInPart = true;
                break;
            }
            opened.add(opener.name());
            PageOutline open;
            try {
                open = survey.browser.expand(opener);
            } catch (BrowserException notOpened) {
                open = null;
            }
            // closed again: the page as it was, its links where they were
            boolean back = survey.backTo(outline.url());
            if (!back || open == null) survey.triedInPart = true;
            if (!back) return found.links;
            if (open == null) continue;
            // a button that led to another page — a restaurant's Menu —: that page, queued, not this one's menu
            String led = survey.key(open.url());
            if (!key.equals(led)) {
                survey.enqueue(open.url(), led, depth + 1);
                continue;
            }
            revealed.addAll(added(outline.controls(), open.controls()));
            for (OutlineLink link : open.links()) {
                if (link.visible() && outline.links().stream().noneMatch(before -> before.visible() && sameLink(before, link))) {
                    if (!take(link, opener, outline, key, depth, found)) {
                        survey.triedInPart = true;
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
        if (!survey.onlyReads) return true;
        for (OutlineWay way : ways) {
            String name = survey.reading.text(way.name());
            // several of one name act each on its own item: where one leads does not say where the others do
            boolean several = ways.stream().filter(other -> sameWay(other, way)).count() > 1;
            if (name.isEmpty() || several && !way.navigates() || RiskyNames.risky(name, "") || RiskyNames.acts(name)) continue;
            String to = waysLed.get(way.role() + " " + way.name());
            if (to == null) {
                if (found.clicks >= MAX_CLICKS || depth >= SiteSurvey.MAX_DEPTH || survey.isOver()) {
                    survey.triedInPart = true;
                    return true;
                }
                found.clicks++;
                String address;
                try {
                    if (opener != null) survey.browser.expand(opener);
                    address = survey.browser.follow(way);
                } catch (BrowserException notFollowed) {
                    address = outline.url();
                }
                to = survey.key(address);
                if (to == null || to.equals(key)) to = "";
                waysLed.put(way.role() + " " + way.name(), to);
                if (!to.isEmpty()) survey.enqueue(address, to, depth + 1);
                if (!survey.backTo(outline.url())) {
                    survey.triedInPart = true;
                    return false;
                }
            }
            if (to.isEmpty() || to.equals(key)) continue;
            SiteMap.Link kept = new SiteMap.Link(name, to, way.role()).inTheMenu(opener == null ? "" : survey.reading.text(opener.name()));
            if (!found.links.contains(kept) && hasRoom(found, to)) keep(found, kept);
        }
        return true;
    }

    private static boolean sameWay(OutlineWay one, OutlineWay other) { return one.role().equals(other.role()) && one.name().equals(other.name()); }

    /**
     * A link of the page kept, and the page it leads to queued — clicked first when a script follows it, after its menu
     * is opened; false when the page could not be opened again.
     */
    private boolean take(OutlineLink link, OutlineOpener opener, PageOutline outline, String key, int depth, Found found) {
        String name = survey.reading.text(link.name());
        if (RiskyNames.risky(name, link.href())) return true;
        String address;
        if (SiteSurvey.followsAnAddress(link.href())) {
            address = link.address();
        } else {
            if (!link.visible() || RiskyNames.acts(name) || ledNowhere.contains(name)) return true;
            if (found.clicks >= MAX_CLICKS || depth >= SiteSurvey.MAX_DEPTH || survey.isOver()) {
                survey.triedInPart = true;
                return true;
            }
            found.clicks++;
            try {
                if (opener != null) survey.browser.expand(opener);
                address = survey.browser.follow(link);
            } catch (BrowserException notFollowed) {
                survey.triedInPart = true;
                address = outline.url();
            }
            // back on the page as it was, its links where they were
            if (!survey.backTo(outline.url())) return false;
        }
        String to = survey.key(address);
        if (!SiteSurvey.followsAnAddress(link.href()) && (to == null || to.equals(key))) ledNowhere.add(name);
        if (to == null || to.equals(key)) return true;
        survey.enqueue(address, to, depth + 1);
        SiteMap.Link kept = new SiteMap.Link(name, to).inTheMenu(opener == null ? "" : survey.reading.text(opener.name()));
        int known = found.links.indexOf(kept);
        if (known < 0 && opener != null) known = hidden(found.links, kept);
        // read first as a link the page holds, out of view: the menu that shows it is known now, and its name as it shows it
        if (known >= 0 && opener != null && found.links.get(known).menu().isEmpty()
                && outline.links().stream().noneMatch(one -> one.visible() && survey.reading.text(one.name()).equals(name))) {
            found.links.set(known, kept);
        }
        if (name.isEmpty() || known >= 0 || !hasRoom(found, to)) return true;
        if (found.namesPerPage.merge(to, 1, Integer::sum) <= NAMES_PER_PAGE) keep(found, kept);
        return true;
    }

    /**
     * Whether a page's links have room for one to that page: the site's menu, on every page, never takes the place of
     * what this page alone leads to.
     */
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

    /**
     * The page's buttons that open something, those to open — {@value #MAX_OPENERS} at most —: not one opened already
     * on another page, nor one named like an action.
     */
    private List<OutlineOpener> openers(PageOutline outline) {
        return outline.openers().stream().filter(opener -> {
            String name = survey.reading.text(opener.name());
            return !name.isEmpty() && !opened.contains(opener.name()) && !RiskyNames.risky(name, "") && (!RiskyNames.acts(name) || RiskyNames.asksMore(opener.name()));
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
}
