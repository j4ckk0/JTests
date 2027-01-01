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
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntFunction;

import com.sun.net.httpserver.HttpServer;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.step.BrowserStep;
import org.junit.jupiter.api.Test;

/** The login's steps, as a saved test does them again: on a page loaded anew, by what they say alone. */
class LoginStepsAgainTest {

    /** Its fields' ids are made up at each load, and the button that shows the password comes before the one that logs in. */
    private static final String PAGE = """
            <!doctype html><title>Log in</title><div id="login">
            <label>User<input id="input-%1$s" type="text" autocomplete="username"></label>
            <label>Password<input id="field-%1$s" type="password"></label>
            <button type="button" onclick="document.title = 'shown'">Show</button>
            <button id="button-%1$s" type="button" onclick="enter()">Log in</button></div>
            <script>
              function enter() {
                const [user, password] = document.querySelectorAll('input');
                if (user.value === 'ada' && password.value === 'lovelace') document.getElementById('login').outerHTML = '<h1>Welcome</h1>';
              }
            </script>""";

    @Test
    void logInOnAPageWhoseIdsChangeAndWhoseFirstButtonIsAnother() throws Exception {
        logsInAgain(load -> "r" + load);
    }

    @Test
    void logInOnAPageWhoseMadeUpIdsHoldNoFigure() throws Exception {
        logsInAgain(load -> "agatjsrh" + (char) ('a' + load % 26));
    }

    /** Logs in, then does its steps again on the page loaded anew, its fields' ids ending as told of that load. */
    private static void logsInAgain(IntFunction<String> ids) throws Exception {
        AtomicInteger load = new AtomicInteger(100);
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            byte[] body = PAGE.formatted(ids.apply(load.incrementAndGet())).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        URI site = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/");
        Credentials login = new Credentials("ada", "lovelace");
        try {
            List<BrowserStep> steps;
            try (Browser browser = PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true).launch(false)) {
                Browser.Login done = browser.open(site, login);
                assertTrue(done.loggedIn(), done.message());
                steps = done.steps();
            }
            assertEquals(3, steps.size());
            assertFalse(steps.toString().contains("lovelace"), "the password is in no step");
            try (Browser browser = PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true).launch(false)) {
                browser.openForLoginByHand(site, login);
                for (BrowserStep step : steps) browser.perform(step);
                assertFalse(browser.asksForLogin(), steps.toString());
                assertEquals("Log in", browser.snapshot().title(), "the first button was not the one pressed");
            }
        } finally {
            server.stop(0);
        }
    }
}
