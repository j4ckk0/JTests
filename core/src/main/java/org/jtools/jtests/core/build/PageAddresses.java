package org.jtools.jtests.core.build;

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
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import org.jtools.jtests.core.WebAddress;

/** A page's address beside a request and the page open: whether it is that page, or one the request names or writes. */
final class PageAddresses {

    private PageAddresses() {}

    /** A request that asks the page loaded again. */
    static final Pattern RELOAD = Pattern.compile(
            "(?iu)\\b(?:reload|refresh|recharg\\w*|actualis\\w*|rafra[iî]ch\\w*)\\b");

    /** Words that name no page of their own: "go back to the page", "aller sur la page". */
    private static final Set<String> NO_PAGE = Set.of("page", "pages", "back", "again", "retour", "revenir",
            "aller", "allez", "open", "ouvrir", "html");

    /**
     * Whether a word of the request, of four letters or more, is in the page's path: "the inventory page",
     * /inventory.html. The host is not read: a shop called Sauce sells "Sauce Labs" things on every page.
     */
    static boolean namesThePage(String request, String address) {
        String path;
        try {
            path = WebAddress.parsed(address, URI::create).getRawPath();
        } catch (IllegalArgumentException unreadable) {
            return false;
        }
        if (path == null) return false;
        path = path.toLowerCase(Locale.ROOT);
        for (String word : request.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) {
            if (word.length() >= 4 && !NO_PAGE.contains(word) && path.contains(word)) return true;
        }
        return false;
    }

    /** Whether the request gives that address, whole or by its path alone: "/admin/jobs". The site's front page, "/", is no path given. */
    static boolean writtenIn(String request, String address) {
        String path;
        String site;
        try {
            path = URI.create(address).getRawPath();
            site = String.valueOf(URI.create(address).getRawAuthority());
        } catch (IllegalArgumentException none) {
            return false;
        }
        if (path == null || path.length() < 2) return false;
        String given = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
        // the slash that ends an address is no part of it, nor the full stop that ends a sentence
        String asked = request.replaceAll("/(?=[\\s?#\"”».,]|$)", "");
        return Pattern.compile("(?U)(?:^|[\\s\"“«(]|" + Pattern.quote(site) + ")" + Pattern.quote(given) + "(?![\\p{L}\\p{N}_~%/-])").matcher(asked).find();
    }

    /** Whether an address is the page the browser is on: the same, but for a last slash — a fragment may be a route, #/hours. */
    static boolean samePage(String address, String currentUrl) {
        if (address == null || currentUrl == null || currentUrl.isBlank()) return false;
        try {
            URI here = WebAddress.parsed(currentUrl, URI::create);
            return page(WebAddress.parsed(address.strip(), here::resolve)).equals(page(here));
        } catch (IllegalArgumentException notAnAddress) {
            return false;
        }
    }

    private static String page(URI address) {
        String text = address.toString();
        return text.endsWith("/") ? text.substring(0, text.length() - 1) : text;
    }
}
