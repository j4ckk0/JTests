package org.jtools.jtests.core.build;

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
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

import org.jtools.jtests.core.sitemap.PageKey;

/**
 * The pages a Build session has seen, each by its address, to tell where a navigation landed: on a page of its own,
 * on the copy of a page seen at another address, or on a page not found. A small model at times makes an address up —
 * /contact-us for "contact us" on a site whose contact page is /contact — and many sites answer an address they do
 * not have with their home page, or a page saying so, rather than an error: the step then passes, and tests nothing
 * the person meant. Pages are told apart by their outline: those kept are taken before a step, on a page done
 * drawing; the one a navigation landed on, just after it. A site that sends an address it does not have to its home
 * page is not caught: the address reached is then the home's own.
 */
final class PagesSeen {

    /** At most so many pages kept: a session goes through a few dozen. */
    private static final int MOST = 200;
    /** What a page not found says of itself, in its title or a heading, in English or in French. */
    private static final Pattern NOT_FOUND = Pattern.compile(
            "(?i).*(not found|\\b404\\b|does not exist|doesn't exist|introuvable|n'existe pas|inexistante).*");
    /** A heading line of an ARIA snapshot. */
    private static final Pattern HEADING = Pattern.compile("(?m)^\\s*- heading \"([^\"]*)\"");

    private final URI origin;
    private final Map<String, String> outlines = new LinkedHashMap<>();

    PagesSeen(URI origin) { this.origin = origin; }

    URI origin() { return origin; }

    /** The page at that address, as its ARIA snapshot shows it: another address showing the same is then a copy. */
    synchronized void saw(String address, String outline) {
        String key = PageKey.of(origin, address);
        if (key == null || outline == null || outline.isBlank()) return;
        if (outlines.size() >= MOST && !outlines.containsKey(key)) return;
        outlines.put(key, outline);
    }

    /**
     * What is wrong with the page a navigation landed on, as the chat says it: its address, then "which shows the same
     * page as /home" or "which shows a page not found"; empty when nothing is, or when it is the site's root or the
     * test's first page, which so many sites show at two addresses. The page is not kept: it may not be done drawing.
     */
    synchronized String landing(String address, String title, String outline, String firstPage) {
        String key = PageKey.of(origin, address);
        if (key == null || outline == null) return "";
        String doubt = "";
        if (notFound(title, outline)) {
            doubt = "which shows a page not found";
        } else if (!key.equals("/") && !key.equals(PageKey.of(origin, firstPage))) {
            String copied = outlines.entrySet().stream().filter(seen -> !seen.getKey().equals(key) && seen.getValue().equals(outline))
                    .map(Map.Entry::getKey).findFirst().orElse("");
            if (!copied.isEmpty()) doubt = "which shows the same page as " + copied;
        }
        return doubt.isEmpty() ? "" : key + ", " + doubt;
    }

    /** Whether the page's title or one of its headings says it was not found. */
    private static boolean notFound(String title, String outline) {
        if (title != null && NOT_FOUND.matcher(title).matches()) return true;
        var heading = HEADING.matcher(outline);
        while (heading.find()) {
            if (NOT_FOUND.matcher(heading.group(1)).matches()) return true;
        }
        return false;
    }
}
