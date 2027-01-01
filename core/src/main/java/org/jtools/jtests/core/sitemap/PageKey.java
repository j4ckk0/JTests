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

import java.net.URI;
import java.util.regex.Pattern;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.WebAddress;
import org.jtools.jtests.core.step.BrowserStep;

/**
 * A page's key in a site map: its path — no trailing slash —, then the route a single-page application keeps after
 * {@code #/} or {@code #!/}, then "?…" when the address has a query. A part that is an id — a UUID, a number of five
 * digits or more, a long code of letters and digits — is written "…": {@code /orders/8f14e45f-ceea-…} is the page
 * {@code /orders/…}, as {@code /inventory-item.html?id=4} is the page {@code /inventory-item.html?…}, whatever its id.
 * One rule for the pages the map finds and for the addresses checked against it, so that both find the same page.
 */
public final class PageKey {

    /** Addresses of files rather than pages: never a page of the map. */
    private static final Pattern FILE = Pattern.compile(
            "(?i).*\\.(pdf|zip|gz|png|jpe?g|gif|svg|webp|ico|css|js|json|xml|csv|txt|docx?|xlsx?|pptx?|mp[34]|avi|mov|woff2?|ttf)$");
    /** A key as the map's file writes it. */
    static final Pattern WRITTEN = Pattern.compile("/[^\\s?#\"]*(#!?/[^\\s?#\"]*)?(\\?…)?");
    /** A part of an address that is an id, not a page's name. */
    private static final Pattern ID = Pattern.compile("(?i)[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}|[0-9]{5,}|(?=(?:[a-z_-]*[0-9]){4})[a-z0-9_-]{12,}");
    /** A short number, as a page's last part: an order, a step of a form — told apart, but of one family. */
    private static final Pattern NUMBER = Pattern.compile("[0-9]{1,4}");

    /**
     * A long part of letters, capitals and digits mixed: an id a person never reads, kept in the key, for it is not
     * told from a name for sure.
     */
    private static final Pattern CODE = Pattern.compile("(?=.*[0-9])(?=.*[a-z])(?=.*[A-Z])[A-Za-z0-9_-]{16,}");

    private PageKey() {}

    /**
     * The key of that address, a relative one taken from the site's origin; null when it is another site's, or not a
     * web page. The username's placeholder stays in it.
     */
    public static String of(URI origin, String address) {
        if (origin == null || address == null || address.isBlank()) return null;
        URI url;
        try {
            url = WebAddress.parsed(address.strip(), URI.create(origin + "/")::resolve);
        } catch (IllegalArgumentException notAnAddress) {
            return null;
        }
        if (!"http".equals(url.getScheme()) && !"https".equals(url.getScheme())) return null;
        if (!WebAddress.sameSite(url, origin) || onAnotherPort(url, origin)) return null;
        if (url.getRawPath() != null && FILE.matcher(url.getRawPath()).matches()) return null;
        boolean query = url.getRawQuery() != null && !url.getRawQuery().isEmpty();
        String route = "";
        String fragment = url.getRawFragment();
        if (fragment != null && (fragment.startsWith("/") || fragment.startsWith("!/"))) {
            int ask = fragment.indexOf('?');
            if (ask >= 0) {
                query |= ask < fragment.length() - 1;
                fragment = fragment.substring(0, ask);
            }
            boolean bang = fragment.startsWith("!");
            String routePath = path(fragment.substring(bang ? 1 : 0));
            // the application's first route is its page itself
            if (!routePath.equals("/")) route = (bang ? "#!" : "#") + routePath;
        }
        String key = path(url.getRawPath()) + route;
        if (!WRITTEN.matcher(key).matches()) return null;
        key = WebAddress.withPlaceholder(key);
        return query ? key + "?…" : key;
    }

    /**
     * Whether an address is of another application on the site's host: http://127.0.0.1:3000 links to http://127.0.0.1:8080.
     * A site that goes from http to https changes its port, and stays itself.
     */
    private static boolean onAnotherPort(URI url, URI origin) {
        return url.getScheme().equalsIgnoreCase(origin.getScheme()) && port(url) != port(origin);
    }

    private static int port(URI url) {
        return url.getPort() >= 0 ? url.getPort() : "https".equalsIgnoreCase(url.getScheme()) ? 443 : 80;
    }

    /**
     * The key of an address as the browser has it: its username told by its placeholder, as every page a site keeps
     * under its user's name is; null when it holds the password.
     */
    public static String of(URI origin, String address, Credentials login) {
        String told = login.scrub(address);
        return told == null || told.contains(BrowserStep.PASSWORD) ? null : of(origin, told);
    }

    /**
     * The family of a page whose last part is a short number — {@code /orders/12} and {@code /orders/7} are of one, as
     * are the days of a calendar, {@code /calendar/2027/01/31} and {@code /calendar/2026/12/01} —; null for any other.
     */
    public static String family(String key) {
        boolean query = key.endsWith("?…");
        String bare = query ? key.substring(0, key.length() - 2) : key;
        int slash = bare.lastIndexOf('/');
        if (slash < 0 || !NUMBER.matcher(bare.substring(slash + 1)).matches()) return null;
        String before = bare.substring(0, slash), numbers = "/#";
        for (int last = before.lastIndexOf('/'); last >= 0 && NUMBER.matcher(before.substring(last + 1)).matches(); last = before.lastIndexOf('/')) {
            before = before.substring(0, last);
            numbers += "/#";
        }
        return before + numbers + (query ? "?…" : "");
    }

    /**
     * What a page is one of: the same page asked otherwise ({@code /map?…} and {@code /map}), other data
     * ({@code /notes/nFFUmwrpcc5tAH8YMf8hVw} and another note's). Two pages of a kind show much the same; their keys differ.
     * Those that differ by a short number are a {@link #family}, of which a few are read.
     */
    static String kind(String key) {
        String bare = key.endsWith("?…") ? key.substring(0, key.length() - 2) : key;
        String[] parts = bare.split("/", -1);
        for (int i = 0; i < parts.length; i++) {
            if (parts[i].equals("…") || CODE.matcher(parts[i]).matches()) parts[i] = "#";
        }
        return String.join("/", parts);
    }

    /** A path without its trailing slash, its ids written "…". */
    private static String path(String raw) {
        String path = raw == null || raw.isEmpty() ? "/" : raw;
        if (path.length() > 1 && path.endsWith("/")) path = path.substring(0, path.length() - 1);
        String[] parts = path.split("/", -1);
        for (int i = 0; i < parts.length; i++) if (ID.matcher(parts[i]).matches()) parts[i] = "…";
        return String.join("/", parts);
    }
}
