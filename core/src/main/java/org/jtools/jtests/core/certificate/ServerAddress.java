package org.jtools.jtests.core.certificate;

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

import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Said;

/** An https server, by its host and port: what a certificate trusted from it is bound to. */
public record ServerAddress(String host, int port) {

    private static final int HTTPS_PORT = 443;

    public ServerAddress {
        host = bare(host);
    }

    /** The server of an https address, as typed in Language model: its path does not matter. */
    public static ServerAddress of(String url) {
        String typed = url == null ? "" : url.strip();
        URI uri;
        try {
            uri = URI.create(typed);
        } catch (IllegalArgumentException notAnAddress) {
            throw new JTestsException(Said.of("certificates.notHttps", typed));
        }
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null) throw new JTestsException(Said.of("certificates.notHttps", typed));
        return new ServerAddress(uri.getHost(), uri.getPort() < 0 ? HTTPS_PORT : uri.getPort());
    }

    /** The server as an address to show: {@code https://host}, its port named when it is not 443. */
    public String origin() {
        return "https://" + (host.contains(":") ? "[" + host + "]" : host) + (port == HTTPS_PORT ? "" : ":" + port);
    }

    /** The key it is kept under: {@code host:port}. */
    String key() {
        return host + ":" + port;
    }

    /** A host as a connection names it: lower case, an IPv6 address without its brackets. */
    static String bare(String host) {
        String lower = host.toLowerCase(Locale.ROOT);
        return lower.startsWith("[") && lower.endsWith("]") ? lower.substring(1, lower.length() - 1) : lower;
    }
}
