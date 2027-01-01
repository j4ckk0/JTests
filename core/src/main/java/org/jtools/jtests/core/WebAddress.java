package org.jtools.jtests.core;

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
import java.net.URISyntaxException;
import java.util.function.Function;

import org.jtools.jtests.core.step.BrowserStep;

/**
 * The address of a web site to test, and the rule a test's steps follow: they stay on the site's origin, the scheme and
 * authority the site answers on.
 */
public final class WebAddress {

    private WebAddress() {}

    /** An address the user typed: http or https, with a host; refused, in words for the user, otherwise. */
    public static URI parse(String typed) {
        String address = typed == null ? "" : typed.strip();
        if (address.isEmpty()) throw new JTestsException(Said.of("address.missing"));
        try {
            URI uri = new URI(address);
            if (!"http".equals(uri.getScheme()) && !"https".equals(uri.getScheme()) || uri.getHost() == null) {
                throw new JTestsException(Said.of("address.notWeb", address));
            }
            return uri;
        } catch (URISyntaxException malformed) {
            throw new JTestsException(Said.of("address.malformed", address, malformed.getReason()));
        }
    }

    /** Whether an address holds a login, {@code user:password@} before its host. */
    public static boolean holdsLogin(URI address) {
        return address.getRawUserInfo() != null;
    }

    /** The address without the login it holds; the same address when it holds none. */
    public static URI withoutLogin(URI address) {
        if (!holdsLogin(address)) return address;
        String authority = address.getRawAuthority();
        String rest = address.toString().substring(address.getScheme().length() + 3 + authority.length());
        return URI.create(address.getScheme() + "://" + authority.substring(authority.lastIndexOf('@') + 1) + rest);
    }

    /** A URL's origin: its scheme and authority. */
    public static URI originOf(URI url) {
        return URI.create(url.getScheme() + "://" + url.getRawAuthority());
    }

    /** Whether two addresses are of the same site: the same host, a {@code www.} aside — as a site redirected to its www. is. */
    public static boolean sameSite(URI one, URI other) {
        if (one == null || other == null || one.getHost() == null || other.getHost() == null) return false;
        return withoutWww(one.getHost()).equalsIgnoreCase(withoutWww(other.getHost()));
    }

    private static String withoutWww(String host) {
        return host.regionMatches(true, 0, "www.", 0, 4) ? host.substring(4) : host;
    }

    /** Whether a URL is absolute and on that origin. */
    public static boolean isOn(URI url, URI origin) {
        return url.getScheme() != null && url.getRawAuthority() != null && originOf(url).equals(origin);
    }

    /** Stands for {@link BrowserStep#USERNAME} while an address is parsed: its braces are no part of one. */
    private static final String IN_ADDRESS = "jtests-username-here";

    /**
     * An address read by {@code reader} though it holds the username's placeholder, as /{{username}}/orders does: the
     * pages a site keeps under its user's name are shown so, the name itself never told.
     */
    public static <T> T parsed(String address, Function<String, T> reader) {
        return reader.apply(address.replace(BrowserStep.USERNAME, IN_ADDRESS));
    }

    /** What {@link #parsed} gave, as text, its placeholder back. */
    public static String withPlaceholder(String parsed) {
        return parsed == null ? null : parsed.replace(IN_ADDRESS, BrowserStep.USERNAME);
    }

    /**
     * What follows the origin in an address written on it — its path, query and fragment, as written; empty for the
     * origin alone —, or null when it is not on that origin. Read from the text, never parsed: a step's address may
     * hold a placeholder no URI accepts, and it must still be told apart.
     */
    public static String pathOn(String url, URI origin) {
        if (url == null || origin == null) return null;
        String prefix = origin.toString();
        if (!url.startsWith(prefix)) return null;
        String rest = url.substring(prefix.length());
        // the origin ends there: http://shop.example:80 is not the start of http://shop.example:8080
        return rest.isEmpty() || "/?#".indexOf(rest.charAt(0)) >= 0 ? rest : null;
    }
}
