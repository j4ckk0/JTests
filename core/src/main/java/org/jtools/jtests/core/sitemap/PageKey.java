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
import java.util.regex.Pattern;

import org.jtools.jtests.core.WebAddress;

/**
 * A page's key in a site map: its path — no fragment, no trailing slash —, "?…" after it when the address has a
 * query: {@code /inventory-item.html?id=4} is the page {@code /inventory-item.html?…}, whatever its id. One rule for
 * the pages the map finds and for the addresses checked against it, so that both find the same page.
 */
public final class PageKey {

    /** Addresses of files rather than pages: never a page of the map. */
    private static final Pattern FILE = Pattern.compile(
            "(?i).*\\.(pdf|zip|gz|png|jpe?g|gif|svg|webp|ico|css|js|json|xml|csv|txt|docx?|xlsx?|pptx?|mp[34]|avi|mov|woff2?|ttf)$");
    /** A key as the map's file writes it. */
    static final Pattern WRITTEN = Pattern.compile("/[^\\s?#\"]*(\\?…)?");

    private PageKey() {}

    /**
     * The key of that address, a relative one taken from the site's origin; null when it is another site's, or not a
     * web page.
     */
    public static String of(URI origin, String address) {
        if (origin == null || address == null || address.isBlank()) return null;
        URI url;
        try {
            url = URI.create(origin + "/").resolve(address.strip());
        } catch (IllegalArgumentException notAnAddress) {
            return null;
        }
        if (!"http".equals(url.getScheme()) && !"https".equals(url.getScheme())) return null;
        if (!WebAddress.sameSite(url, origin)) return null;
        String path = url.getRawPath() == null || url.getRawPath().isEmpty() ? "/" : url.getRawPath();
        if (path.length() > 1 && path.endsWith("/")) path = path.substring(0, path.length() - 1);
        if (FILE.matcher(path).matches() || !WRITTEN.matcher(path).matches()) return null;
        return url.getRawQuery() == null || url.getRawQuery().isEmpty() ? path : path + "?…";
    }
}
