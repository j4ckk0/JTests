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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Tracing;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Playwright's Trace Viewer on its own origin: a trace shown, only what it was given served, to this host only. */
class TraceViewerServerTest {

    @Test
    void showsATraceOnItsOwnOriginAndServesNothingElse(@TempDir Path folder) throws Exception {
        Path trace = folder.resolve("OrderTea-trace.zip");
        try (Playwright playwright = Playwright.create(new Playwright.CreateOptions().setEnv(PlaywrightInstallation.find().environment()));
             TraceViewerServer viewer = new TraceViewerServer()) {
            Browser browser = playwright.chromium().launch();
            BrowserContext context = browser.newContext();
            Page page = context.newPage();
            context.tracing().start(new Tracing.StartOptions().setScreenshots(true).setSnapshots(true));
            page.setContent("<h1>Orders</h1><button>Save the order</button>");
            page.click("text=Save the order");
            context.tracing().stop(new Tracing.StopOptions().setPath(trace));

            URI shown = viewer.show(trace);
            assertEquals("127.0.0.1", shown.getHost());
            assertEquals(shown, viewer.show(trace), "a trace shown again keeps its address");
            Page viewed = browser.newPage();
            viewed.navigate(shown.toString());
            // the viewer read the trace: its actions are listed
            PlaywrightAssertions.assertThat(viewed.getByText("Save the order").first()).isVisible();

            HttpClient http = HttpClient.newHttpClient();
            String origin = "http://127.0.0.1:" + shown.getPort();
            assertEquals(200, status(http, origin + "/sw.bundle.js", null));
            assertEquals(404, status(http, origin + "/traces/not-given.zip", null), "only the traces it was given");
            assertEquals(404, status(http, origin + "/..%2F..%2Fpom.xml", null), "never a way up");
            assertEquals(404, status(http, origin + "/assets/../../index.html", null));
            assertEquals(403, status(http, origin + "/index.html", "evil.example:" + shown.getPort()), "another host's page: DNS rebinding");
            assertTrue(HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create(origin + "/index.html")).build(),
                    HttpResponse.BodyHandlers.ofString()).headers().firstValue("Content-Type").orElse("").startsWith("text/html"));
            browser.close();
        }
    }

    private static int status(HttpClient http, String address, String host) throws Exception {
        // the JDK's client refuses to set Host itself: a raw request says it
        if (host == null) return http.send(HttpRequest.newBuilder(URI.create(address)).build(), HttpResponse.BodyHandlers.discarding()).statusCode();
        URI uri = URI.create(address);
        try (java.net.Socket socket = new java.net.Socket(uri.getHost(), uri.getPort())) {
            socket.getOutputStream().write(("GET " + uri.getRawPath() + " HTTP/1.1\r\nHost: " + host + "\r\nConnection: close\r\n\r\n").getBytes());
            String line = new String(socket.getInputStream().readNBytes(12));
            return Integer.parseInt(line.substring(9, 12));
        }
    }
}
