package org.jtools.jtests.browser;


/*-
 * #%L
 * JTests browser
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpServer;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.sitemap.SiteMap;
import org.jtools.jtests.core.sitemap.SiteMapper;
import org.junit.jupiter.api.Test;

/** The page behind a login that the site shows as the form's answer, without leading to an address of its own, is mapped with its links. */
class LandingPageInBrowserTest {

    /** What the site answers at the address the login was sent to, once it is opened by its address. */
    private enum OpenedAgain { THE_PAGE, THE_LOGIN_FORM, NOTHING }

    private static final String FORM = "<h1>Log in</h1><form method='post' action='/login'><input name='username'><input type='password' name='password'><button>Log in</button></form>";
    private static final String HOME = "<h1>Welcome</h1><a href='/orders'>Orders</a>";

    private static SiteMapper.Outcome mapped(OpenedAgain again, AtomicInteger logins) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            exchange.getRequestBody().readAllBytes();
            boolean sent = exchange.getRequestMethod().equals("POST");
            boolean in = sent || String.valueOf(exchange.getRequestHeaders().getFirst("Cookie")).contains("in=yes");
            if (sent) logins.incrementAndGet();
            String page = switch (exchange.getRequestURI().getPath()) {
                case "/login" -> sent || in && again == OpenedAgain.THE_PAGE ? HOME : again == OpenedAgain.NOTHING && in ? "<h1>404 Not found</h1>" : FORM;
                case "/orders" -> in ? "<h1>Your orders</h1>" : FORM;
                default -> FORM;
            };
            byte[] body = ("<!doctype html><title>Shop</title>" + page).getBytes(StandardCharsets.UTF_8);
            if (sent) exchange.getResponseHeaders().set("Set-Cookie", "in=yes; Path=/");
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(page.contains("404") ? 404 : 200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try (Browser browser = PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true).launchToMap()) {
            return SiteMapper.map(browser, URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/login"), new Credentials("ada", "lovelace"),
                    Clock.systemUTC(), new SiteMapper.Progress() {
                        @Override
                        public void at(String key, int pagesFound) {}

                        @Override
                        public boolean stopAsked() { return false; }

                        @Override
                        public boolean leaveAlone(int seconds) { return false; }
                    });
        } finally {
            server.stop(0);
        }
    }

    private static void mapsItAndWhereItLeads(OpenedAgain again) throws Exception {
        AtomicInteger logins = new AtomicInteger();
        SiteMapper.Outcome outcome = mapped(again, logins);
        assertEquals("", outcome.note());
        assertFalse(outcome.needsLogin());
        assertEquals(List.of("/login", "/orders"), outcome.map().keys());
        SiteMap.Page home = outcome.map().page("/login").orElseThrow();
        assertEquals(List.of("Welcome"), home.headings());
        assertEquals(List.of(new SiteMap.Link("Orders", "/orders")), home.links());
        assertEquals(1, logins.get(), "the login is not sent again to see the page again");
    }

    @Test
    void whenItsAddressShowsItAgain() throws Exception { mapsItAndWhereItLeads(OpenedAgain.THE_PAGE); }

    @Test
    void whenItsAddressShowsTheLoginForm() throws Exception { mapsItAndWhereItLeads(OpenedAgain.THE_LOGIN_FORM); }

    @Test
    void whenItsAddressShowsNothing() throws Exception { mapsItAndWhereItLeads(OpenedAgain.NOTHING); }
}
