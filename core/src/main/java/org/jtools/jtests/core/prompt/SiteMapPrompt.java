package org.jtools.jtests.core.prompt;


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
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.jtools.jtests.core.sitemap.PageKey;
import org.jtools.jtests.core.sitemap.SiteMap;

/**
 * The part of a site's map a step's question carries: what the site is for; the page the browser is on, with where
 * its links lead; the pages whose words — their names as a model gave them included — match the step best, with this
 * page's link to each; every page the map knows, with what it is for when the map is small; and the user's notes.
 * Short, for a small model reads it beside the page itself.
 */
public final class SiteMapPrompt {

    static final int MAX_CHARS = 2400;
    static final int MAX_NOTES = 600;
    /** How many matching pages are told. */
    static final int MATCHES = 3;
    /** Up to how many pages every page is told with what it is for; a larger map tells their addresses. */
    static final int LISTED_WITH_PURPOSE = 15;

    private SiteMapPrompt() {}

    /** The map's part for a step that does {@code goal}, the browser at {@code currentUrl}; empty without a map. */
    public static String section(SiteMap map, String goal, String currentUrl) {
        if (map == null || map.origin().isEmpty() || map.isEmpty() && map.notes().isEmpty()) return "";
        StringBuilder text = new StringBuilder();
        if (!map.summary().isEmpty()) text.append("The site: ").append(map.summary()).append('\n');
        if (!map.isEmpty()) {
            String here = PageKey.of(URI.create(map.origin()), currentUrl);
            Optional<SiteMap.Page> current = map.page(here);
            current.ifPresent(page -> {
                text.append("This page: ").append(described(page)).append('\n');
                if (!page.links().isEmpty()) {
                    text.append("Its links: ").append(String.join("; ", page.links().stream().map(link -> "\"" + link.name() + "\" → " + shown(link.to())).toList()))
                            .append('\n');
                }
            });
            java.util.Map<String, String> keyOf = new java.util.HashMap<>();
            List<String> others = new ArrayList<>();
            for (SiteMap.Page page : map.pages()) {
                if (page.key().equals(here)) continue;
                String line = described(page);
                others.add(line);
                keyOf.put(line.strip(), page.key());
            }
            List<String> best = ElementMatches.best(goal, String.join("\n", others));
            if (!best.isEmpty()) {
                text.append("Pages that match the step:\n");
                for (String line : best.subList(0, Math.min(MATCHES, best.size()))) {
                    text.append("- ").append(line).append(reachedFrom(current, keyOf.getOrDefault(line, ""))).append('\n');
                }
            }
            String every = map.complete() ? "Every page of the site" : "Some pages of the site (the map is partial)";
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
     * "Checkout"…}: what tells the page apart, and the words a step may call it by.
     */
    private static String described(SiteMap.Page page) {
        StringBuilder line = new StringBuilder(shown(page.key()));
        if (!page.purpose().isEmpty()) line.append(" — ").append(page.purpose());
        if (!page.names().isEmpty()) line.append(" — also: ").append(String.join(", ", page.names()));
        if (!page.title().isEmpty()) line.append(" — ").append(page.title());
        if (!page.headings().isEmpty()) line.append(" — ").append(String.join(" / ", page.headings()));
        if (!page.controls().isEmpty()) line.append(" — ").append(String.join(", ", page.controls().subList(0, Math.min(4, page.controls().size()))));
        return line.toString();
    }

    /**
     * A page's address as the model is told it. One that takes a query — {@code /inventory-item.html?…}, whatever its
     * id — is told without the map's mark, as reached by its link: a model given "?…" makes a query up.
     */
    public static String shown(String key) {
        return key.endsWith("?…") ? key.substring(0, key.length() - 2) + " (reached by its link only)" : key;
    }

    /** How this page leads to that one, when one of its links does. */
    private static String reachedFrom(Optional<SiteMap.Page> current, String key) {
        return current.flatMap(page -> page.links().stream().filter(link -> link.to().equals(key)).findFirst())
                .map(link -> " (from this page: the link \"" + link.name() + "\")").orElse("");
    }
}
