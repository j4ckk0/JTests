package org.jtools.jtests.core.prompt;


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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.jtools.jtests.core.sitemap.PageKey;
import org.jtools.jtests.core.sitemap.SiteMap;

/**
 * The part of a site's map a step's question carries: what the site is for; the pages whose words — their names as a
 * model gave them included — match the step best, with the way there from this page; every page the map knows, with
 * what it is for when the map is small; and the user's notes.
 *
 * <p>Two things differ by the model, for the same line helped the one and misled the other when measured. A small model
 * is told too the pages the analysis had no time to read, by the words of the links to them. A larger one is told what
 * most pages show, said once, and the page the browser is on, with where its links lead; a small one takes that for
 * what is asked, the question showing that page whole already.
 */
public final class SiteMapPrompt {

    static final int MAX_CHARS = 2400;
    static final int MAX_NOTES = 600;
    /** How many matching pages are told. */
    static final int MATCHES = 3;
    /** Up to how many pages every page is told with what it is for; a larger map tells their addresses. */
    static final int LISTED_WITH_PURPOSE = 15;
    /** How many links long a way from this page to a matching one is told at most. */
    static final int MAX_WAY = 4;
    /** How many of a page's own buttons and fields, and of a form's fields, a page's line tells. */
    static final int CONTROLS_TOLD = 4;
    static final int FIELDS_TOLD = 5;
    /** How many of the names its links give a page not read are told. */
    static final int NAMES_TOLD = 3;

    private SiteMapPrompt() {}

    /**
     * The map's part for a step that does {@code goal}, the browser at {@code currentUrl}; empty without a map.
     * {@code small}: for a {@linkplain org.jtools.jtests.core.port.LanguageModel#isSmall small model}.
     */
    public static String section(SiteMap map, String goal, String currentUrl, boolean small) {
        if (map == null || map.origin().isEmpty() || map.isEmpty() && map.notes().isEmpty()) return "";
        StringBuilder text = new StringBuilder();
        if (!map.summary().isEmpty()) text.append("The site: ").append(map.summary()).append('\n');
        if (!map.isEmpty()) {
            SiteMap.Shared shared = map.shared();
            String here = map.keyKnown(PageKey.of(URI.create(map.origin()), currentUrl));
            if (!small) text.append(pageOpen(map, shared, here));
            Map<String, String> keyOf = new HashMap<>();
            List<String> others = new ArrayList<>();
            for (SiteMap.Page page : map.pages()) {
                if (page.key().equals(here)) continue;
                String line = described(page, shared);
                others.add(line);
                keyOf.put(line.strip(), page.key());
            }
            if (small) map.unread().forEach((key, names) -> {
                if (key.equals(here)) return;
                String line = shown(key) + " — " + String.join(", ", names.subList(0, Math.min(NAMES_TOLD, names.size())));
                others.add(line);
                keyOf.put(line.strip(), key);
            });
            List<String> best = ElementMatches.best(goal, String.join("\n", others));
            if (!best.isEmpty()) {
                text.append("Pages that match the step:\n");
                for (String line : best.subList(0, Math.min(MATCHES, best.size()))) {
                    text.append("- ").append(line).append(wayThere(map, here, keyOf.getOrDefault(line, ""))).append('\n');
                }
            }
            String every = map.complete() ? "The pages of the site (each one its links lead to; one behind a button or a form once a test reached it)"
                    : "Some pages of the site (the map is partial)";
            boolean described = map.pages().stream().anyMatch(page -> !page.purpose().isEmpty());
            if (described && map.pages().size() <= LISTED_WITH_PURPOSE) {
                text.append(every).append(":\n");
                for (SiteMap.Page page : map.pages()) {
                    text.append("- ").append(shown(page.key())).append(page.purpose().isEmpty() ? "" : " — " + page.purpose()).append('\n');
                }
            } else {
                text.append(every).append(": ").append(String.join(", ", map.keys().stream().map(SiteMapPrompt::shown).toList())).append('\n');
            }
        }
        // the person's notes are never the part cut: what the map found is, from its last lines
        String notes = "";
        if (!map.notes().isEmpty()) {
            notes = "The person's notes on this site:\n" + (map.notes().length() > MAX_NOTES ? map.notes().substring(0, MAX_NOTES) + "…" : map.notes())
                    + "\n";
        }
        int room = MAX_CHARS - notes.length();
        String found = text.toString();
        if (found.length() > room) {
            int lineEnd = found.lastIndexOf('\n', room);
            found = found.substring(0, lineEnd > 0 ? lineEnd + 1 : room) + "…\n";
        }
        return found + notes;
    }

    /**
     * {@code /cart.html — See what is in the cart. — also: basket, shopping cart — Swag Labs — Your Cart — button
     * "Checkout"…}: what tells the page apart, and the words a step may call it by. What most pages show is left out:
     * it is said once.
     */
    static String described(SiteMap.Page page, SiteMap.Shared shared) {
        StringBuilder line = new StringBuilder(shown(page.key()));
        if (!page.purpose().isEmpty()) line.append(" — ").append(page.purpose());
        if (!page.names().isEmpty()) line.append(" — also: ").append(String.join(", ", page.names()));
        if (!page.title().isEmpty()) line.append(" — ").append(page.title());
        if (!page.headings().isEmpty()) line.append(" — ").append(String.join(" / ", page.headings()));
        List<String> own = page.controls().stream().filter(control -> !shared.controls().contains(control)).limit(CONTROLS_TOLD).toList();
        if (!own.isEmpty()) line.append(" — ").append(String.join(", ", own));
        for (SiteMap.Form form : page.forms()) line.append(" — ").append(form.describe(FIELDS_TOLD));
        return line.toString();
    }

    /** What most pages show, then the page open at {@code here} with where its links lead. */
    private static String pageOpen(SiteMap map, SiteMap.Shared shared, String here) {
        StringBuilder text = new StringBuilder();
        if (!shared.isEmpty()) text.append("On most pages: ").append(told(shared)).append('\n');
        Optional<SiteMap.Page> current = here == null ? Optional.empty() : map.page(here);
        current.ifPresent(page -> {
            text.append("This page: ").append(described(page, shared)).append('\n');
            if (!page.links().isEmpty()) {
                text.append("Its links: ").append(String.join("; ", page.links().stream().map(link -> link.describe() + " → " + shown(link.to())).toList()))
                        .append('\n');
            }
        });
        return text.toString();
    }

    private static String told(SiteMap.Shared shared) {
        List<String> all = new ArrayList<>(shared.controls());
        shared.links().forEach(link -> all.add("the link " + link.describe() + " → " + shown(link.to())));
        return String.join(", ", all);
    }

    /**
     * A page's address as the model is told it. One with a part that changes — {@code /inventory-item.html?…},
     * {@code /orders/…}, whatever their id — is told as reached by its link only, without the map's "?…": a model
     * given it makes a query up.
     */
    public static String shown(String key) {
        if (!key.contains("…")) return key;
        return (key.endsWith("?…") ? key.substring(0, key.length() - 2) : key) + " (reached by its link only)";
    }

    /**
     * The way from this page to that one, by the links and buttons the map knows, when it has one:
     * {@code (from this page: the link "Cart", then button "Checkout")}.
     */
    private static String wayThere(SiteMap map, String here, String key) {
        List<SiteMap.Link> way = map.route(here, key, MAX_WAY);
        if (way.isEmpty()) return "";
        return " (from this page: " + String.join(", then ", way.stream().map(link -> link.byAControl() ? link.describe() : "the link " + link.describe())
                .toList()) + ")";
    }
}
