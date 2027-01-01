package org.jtools.jtests.browser;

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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.sun.net.httpserver.HttpServer;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.sitemap.SiteMap;
import org.jtools.jtests.core.sitemap.SiteMapper;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.Test;

/** The map's moves on a site that keeps a request open, sends on a live channel, and asks before a page is left. */
class SiteExplorerTest {

    private static final String PAGE = """
            <!DOCTYPE html><title>News</title><h1>News</h1><textarea aria-label="Comment"></textarea><p id="late"></p>
            <script>
              fetch('/channel');
              fetch('/socket.io/?EIO=4&transport=polling');
              setTimeout(() => fetch('/late').then((r) => r.text()).then((text) => { late.innerHTML = '<h2>' + text + '</h2>'; }), 50);
              document.querySelector('textarea').addEventListener('input', () => addEventListener('beforeunload', (e) => e.preventDefault()));
            </script>
            """;

    @Test
    void waitsOnceForARequestThatNeverEndsAndLeavesAPageThatAsks() throws Exception {
        CountDownLatch end = new CountDownLatch(1);
        List<String> polled = new java.util.concurrent.CopyOnWriteArrayList<>();
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        ExecutorService threads = Executors.newCachedThreadPool();
        server.setExecutor(threads);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            try {
                if (path.equals("/channel")) end.await();
                if (path.equals("/late")) Thread.sleep(700);
            } catch (InterruptedException stopped) {
                return;
            }
            if (path.equals("/socket.io/")) polled.add(path);
            byte[] body = (path.equals("/late") ? "Loaded late" : PAGE).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try (Browser browser = PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true).launchToMap()) {
            URI site = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/news");
            browser.open(site, Credentials.none());
            browser.onlyRead();
            browser.visit(site);
            polled.clear();
            long from = System.nanoTime();
            assertEquals(List.of("News", "Loaded late"), browser.visit(site).headings(), "what a slow request brings is waited for");
            long ms = (System.nanoTime() - from) / 1_000_000;
            assertTrue(ms < 2_900, "the request known to stay open is not waited for again: " + ms + " ms");
            assertTrue(polled.isEmpty(), "a live channel's messages go nowhere");

            browser.perform(new BrowserStep(StepAction.FILL, Target.role("textbox", "Comment"), "Test", "Type a comment"));
            assertFalse(browser.visit(URI.create(site + "/2")).headings().isEmpty(), "a page that asks before it is left is left");
            assertTrue(browser.address().endsWith("/news/2"));
        } finally {
            end.countDown();
            server.stop(0);
            threads.shutdownNow();
        }
    }

    @Test
    void letsThePageOpenedAgainWriteAndTalkOnItsLiveChannel() throws Exception {
        List<String> posted = new java.util.concurrent.CopyOnWriteArrayList<>();
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        try (java.net.ServerSocket live = new java.net.ServerSocket(0, 5, InetAddress.getLoopbackAddress())) {
            Thread.ofVirtual().start(() -> greets(live));
            String page = "<!DOCTYPE html><title>Live</title><h1>Live</h1><script>fetch('/seen', { method: 'POST' });"
                    + "new WebSocket('ws://127.0.0.1:" + live.getLocalPort() + "/').onmessage = (m) => { document.querySelector('h1').textContent = m.data; };</script>";
            server.createContext("/", exchange -> {
                if (exchange.getRequestMethod().equals("POST")) posted.add(exchange.getRequestURI().getPath());
                byte[] body = page.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            server.start();
            try (Browser browser = PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true).launchToMap()) {
                URI site = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/live");
                browser.open(URI.create(site + "/before"), Credentials.none());
                browser.onlyRead();
                posted.clear();
                assertEquals(List.of("Live"), browser.visit(site).headings());
                assertTrue(posted.isEmpty(), "nothing is sent");
                browser.letWrite();
                assertEquals(List.of("Hello"), browser.visit(site).headings(), "the live channel answers");
                assertEquals(List.of("/seen"), posted);
            }
        } finally {
            server.stop(0);
        }
    }

    @Test
    void aPageOpensAsItDoesForAnyoneThenNothingClickedOnItWrites() throws Exception {
        List<String> posted = new java.util.concurrent.CopyOnWriteArrayList<>();
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        try (java.net.ServerSocket live = new java.net.ServerSocket(0, 5, InetAddress.getLoopbackAddress())) {
            List<Integer> said = new java.util.concurrent.CopyOnWriteArrayList<>();
            Thread.ofVirtual().start(() -> greets(live, said));
            String page = "<!DOCTYPE html><title>Live</title><h1>Live</h1><button aria-haspopup='menu' onclick=\"fetch('/clicked', { method: 'POST' }); channel.send('clicked')\">"
                    + "Menu</button><script>fetch('/list', { method: 'POST' }); const channel = new WebSocket('ws://127.0.0.1:" + live.getLocalPort() + "/');"
                    + "channel.onmessage = (m) => { document.querySelector('h1').textContent = m.data; channel.send('opened'); };</script>";
            String sends = "<!DOCTYPE html><title>Sends</title><h1>Sends</h1><form method='post' action='/sent'></form><script>document.forms[0].submit()</script>";
            server.createContext("/", exchange -> {
                String path = exchange.getRequestURI().getPath();
                if (exchange.getRequestMethod().equals("POST")) posted.add(path);
                byte[] body = (path.equals("/sends") ? sends : page).getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            server.start();
            try (Browser browser = PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true).launchToMap()) {
                URI site = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/live");
                browser.open(URI.create("about:blank"), Credentials.none());
                browser.onlyReadOnceOpened();
                Browser.PageOutline opened = browser.visit(site);
                assertEquals(List.of("Hello"), opened.headings(), "its live channel answers as it opens");
                assertEquals(List.of("/list"), posted, "its data is asked for");
                assertEquals(1, said.size(), "and what it says on its channel then is heard");
                browser.expand(opened.openers().getFirst());
                assertEquals(List.of("/list"), posted, "a click sends nothing");
                assertEquals(1, said.size(), "on the live channel neither");
                assertEquals(List.of("POST /clicked"), browser.takeRefusedWrites(), "it is told");
                try {
                    browser.visit(URI.create(site.resolve("/sends").toString()));
                } catch (Browser.BrowserException stopped) {
                    // the page is left for the refusal
                }
                assertFalse(posted.contains("/sent"), "a form the page sends on its own is stopped");
            }
        } finally {
            server.stop(0);
        }
    }

    /** A site of one script's page, whose bar, list and menu are buttons: not one link. */
    private static final String BUTTONS_ONLY = """
            <!DOCTYPE html><title>Fleet</title><main></main>
            <div id="bar"><button data-to="/">Vehicles</button><button data-to="/reports">Reports</button><button data-to="/settings">Settings</button>
              <button aria-haspopup="menu" onclick="menu.hidden = false">Account</button></div>
            <ul id="menu" role="menu" hidden><li role="menuitem" data-to="/profile">Profile</li><li role="menuitem" data-to="/out">Log out</li></ul>
            <script>
              const main = document.querySelector('main');
              const show = () => {
                const at = location.pathname;
                fetch('/shown?at=' + at);
                main.innerHTML = '<h1>Page ' + at + '</h1>' + (at === '/' ? '<button onclick="send(1)">Zoom in</button><button onclick="send(2)">Delete all</button>'
                    + '<button onclick="send(3)">Send a command</button><div><button data-to="/vehicle/1">Details</button></div><div><button data-to="/vehicle/2">Details</button></div>'
                  : at.startsWith('/reports') ? '<nav><div role="button" data-to="/reports/trips">Trips</div><div role="button" data-to="/reports/stops">Stops</div></nav>' : '');
              };
              const send = (n) => fetch('/sent/' + n, { method: 'POST' });
              document.addEventListener('click', (e) => { const to = e.target.dataset.to; if (to) { history.pushState({}, '', to); show(); } });
              show();
            </script>
            """;

    @Test
    void findsThePagesOfASiteBrowsedByButtonsAlone() throws Exception {
        List<String> asked = new java.util.concurrent.CopyOnWriteArrayList<>();
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            asked.add(exchange.getRequestMethod() + " " + exchange.getRequestURI());
            byte[] body = BUTTONS_ONLY.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try (Browser browser = PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true).launchToMap()) {
            SiteMap map = SiteMapper.map(browser, URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/"), Credentials.none(),
                    java.time.Clock.systemDefaultZone(), new SiteMapper.Progress() {
                        @Override
                        public void at(String key, int pagesFound) {}

                        @Override
                        public boolean stopAsked() { return false; }

                        @Override
                        public boolean leaveAlone(int seconds) { return false; }
                    }).map();
            assertEquals(java.util.Set.of("/", "/reports", "/reports/trips", "/reports/stops", "/settings", "/profile"), java.util.Set.copyOf(map.keys()));
            List<SiteMap.Link> links = map.page("/").orElseThrow().links();
            assertTrue(links.contains(new SiteMap.Link("Reports", "/reports", "button")), links.toString());
            assertEquals("Account", links.stream().filter(link -> link.to().equals("/profile")).findFirst().orElseThrow().menu());
            assertTrue(map.page("/settings").orElseThrow().links().contains(new SiteMap.Link("Reports", "/reports", "button")), "the bar is on every page");
            assertTrue(asked.stream().noneMatch(one -> one.startsWith("POST") || one.contains("/out") || one.contains("/vehicle/")), asked.toString());
        } finally {
            server.stop(0);
        }
    }

    private static void greets(java.net.ServerSocket live) { greets(live, new java.util.concurrent.CopyOnWriteArrayList<>()); }

    /** A WebSocket server that says "Hello" to each page that connects, and keeps the first byte of each message in {@code said}. */
    private static void greets(java.net.ServerSocket live, List<Integer> said) {
        List<java.net.Socket> open = new java.util.ArrayList<>();
        try {
            while (true) {
                java.net.Socket socket = live.accept();
                open.add(socket);
                java.io.BufferedReader asked = new java.io.BufferedReader(new java.io.InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
                String key = "";
                for (String line = asked.readLine(); line != null && !line.isEmpty(); line = asked.readLine()) {
                    if (line.toLowerCase(java.util.Locale.ROOT).startsWith("sec-websocket-key:")) key = line.substring(line.indexOf(':') + 1).strip();
                }
                byte[] accepted = java.security.MessageDigest.getInstance("SHA-1").digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(StandardCharsets.US_ASCII));
                java.io.OutputStream answer = socket.getOutputStream();
                answer.write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: "
                        + java.util.Base64.getEncoder().encodeToString(accepted) + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                answer.write(new byte[] {(byte) 0x81, 5, 'H', 'e', 'l', 'l', 'o'});
                answer.flush();
                java.io.InputStream heard = socket.getInputStream();
                Thread.ofVirtual().start(() -> {
                    try {
                        // a text message: its kind, its length, its mask and its letters
                        for (int kind = heard.read(); kind >= 0; kind = heard.read()) {
                            heard.readNBytes(4 + (heard.read() & 0x7f));
                            if (kind == 0x81) said.add(kind);
                        }
                    } catch (java.io.IOException ended) {
                        // the page is gone
                    }
                });
            }
        } catch (java.io.IOException | java.security.NoSuchAlgorithmException ended) {
            // the test is over
        }
    }
}
