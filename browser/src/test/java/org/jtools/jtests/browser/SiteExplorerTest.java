package org.jtools.jtests.browser;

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
}
