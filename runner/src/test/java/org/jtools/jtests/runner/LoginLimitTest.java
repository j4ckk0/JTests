package org.jtools.jtests.runner;

/*-
 * #%L
 * JTests runner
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

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.jtools.jtests.browser.PlaywrightInstallation;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.port.TestExecutor.TestOutcome;
import org.jtools.jtests.core.script.JUnitTestWriter;
import org.jtools.jtests.core.script.TestEnvironment;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.sun.net.httpserver.HttpServer;

/** A saved test on a site that takes only so many logins at a time: it waits when the site says so, and only then. */
class LoginLimitTest {

    /** A login form sent by a script, which keeps the form when it is refused; or by the browser, the answer its page. */
    private static final String FORM = """
            <form method='post' action='/in'><input id='u' name='username'><input id='p' type='password' name='password'><button>Log in</button></form>""";
    private static final String BY_SCRIPT = """
            <script>document.querySelector('form').onsubmit = async sent => {
              sent.preventDefault();
              if ((await fetch('/in', { method: 'POST', body: document.querySelector('#p').value })).ok) location.href = '/home';
            }</script>""";
    /** A site that takes no more of its other requests: a count sent as the page opens, a picture asked for with the login. */
    private static final String BUSY_ELSEWHERE = """
            <script>const count = new XMLHttpRequest(); count.open('POST', '/busy', false); count.send();
            document.querySelector('form').addEventListener('submit', () => fetch('/busy'));</script>""";
    private static final List<BrowserStep> LOGIN = List.of(
            new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#u"), BrowserStep.USERNAME, "Type your username."),
            new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#p"), BrowserStep.PASSWORD, "Type your password."),
            new BrowserStep(StepAction.CLICK, Target.of(Target.Kind.CSS, "button"), null, "Send the login form."));

    private HttpServer server;
    private boolean byScript, busyElsewhere;
    /** How many logins are refused first, with which status, and the wait then asked for. */
    private int refusals, status = 429;
    private String retryAfter = "1";
    private final AtomicInteger logins = new AtomicInteger();

    @BeforeEach
    void theSite() throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            exchange.getRequestBody().readAllBytes();
            boolean in = exchange.getRequestURI().getPath().equals("/in");
            boolean refused = in && logins.incrementAndGet() <= refusals;
            boolean busy = exchange.getRequestURI().getPath().equals("/busy");
            if (busy || refused && status == 429) exchange.getResponseHeaders().set("Retry-After", retryAfter);
            String page = refused ? "<h1>Refused</h1>" : in || exchange.getRequestURI().getPath().equals("/home") ? "<h1>Welcome</h1>" : FORM + (busyElsewhere ? BUSY_ELSEWHERE : "") + (byScript ? BY_SCRIPT : "");
            byte[] body = ("<!doctype html>" + page).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(busy ? 429 : refused ? status : 200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() { server.stop(0); }

    private JUnitTestExecutorTest.Told run(Path folder) throws Exception {
        URI site = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/");
        Path sources = Files.createDirectories(folder.resolve("java")), classes = folder.resolve("classes");
        Files.writeString(sources.resolve("Welcome.java"), JUnitTestWriter.write(TestPlan.ofActions("Welcome", "Be welcome", site, LOGIN, false, null,
                List.of(new BrowserStep(StepAction.EXPECT_VISIBLE, Target.role("heading", "Welcome"), null, "Be welcome")))));
        Map<String, String> environment = new HashMap<>(PlaywrightInstallation.find().environment());
        environment.put(TestEnvironment.USERNAME, "ada");
        environment.put(TestEnvironment.PASSWORD, "lovelace");
        JUnitTestExecutorTest.Told told = new JUnitTestExecutorTest.Told();
        JUnitTestExecutor executor = new JUnitTestExecutor();
        executor.compile(sources, List.of("Welcome"), classes);
        executor.start(classes, List.of("Welcome"), environment, told).await();
        return told;
    }

    private static List<TestOutcome> outcomes(JUnitTestExecutorTest.Told told) {
        return told.results.stream().map(result -> result.outcome()).toList();
    }

    private static long waits(JUnitTestExecutorTest.Told told) {
        return told.output.stream().filter(line -> line.contains("waiting 1 s, then logging in again")).count();
    }

    @Test
    void waitsAsLongAsTheSiteAsksThenLogsInAgain(@TempDir Path folder) throws Exception {
        byScript = true;
        refusals = 2;
        JUnitTestExecutorTest.Told told = run(folder);
        assertEquals(List.of(TestOutcome.PASSED, TestOutcome.PASSED, TestOutcome.PASSED), outcomes(told), told.results + "\n" + told.output);
        assertEquals(2, waits(told), "said in the output: " + told.output);
        assertEquals(3, logins.get());
    }

    @Test
    void aRefusalThatIsTheWholePageIsNoLogin(@TempDir Path folder) throws Exception {
        refusals = 1;
        JUnitTestExecutorTest.Told told = run(folder);
        assertEquals(List.of(TestOutcome.PASSED, TestOutcome.PASSED, TestOutcome.PASSED), outcomes(told), told.results + "\n" + told.output);
        assertEquals(1, waits(told));
    }

    @Test
    void aWrongPasswordIsSentOnce(@TempDir Path folder) throws Exception {
        byScript = true;
        refusals = 9;
        status = 403;
        JUnitTestExecutorTest.Told told = run(folder);
        assertEquals(List.of(TestOutcome.PASSED, TestOutcome.FAILED, TestOutcome.ABORTED), outcomes(told));
        assertEquals(1, logins.get(), "sent again, it could lock the account");
    }

    @Test
    void aWrongPasswordIsSentOnceEvenWhenTheSiteRefusesItsOtherRequests(@TempDir Path folder) throws Exception {
        byScript = true;
        busyElsewhere = true;
        refusals = 9;
        status = 403;
        JUnitTestExecutorTest.Told told = run(folder);
        assertEquals(List.of(TestOutcome.PASSED, TestOutcome.FAILED, TestOutcome.ABORTED), outcomes(told));
        assertEquals(1, logins.get(), "the refusals were not the login's: " + told.output);
    }

    @Test
    void saysWhyWhenTheSiteAsksForTooLong(@TempDir Path folder) throws Exception {
        refusals = 9;
        retryAfter = "900";
        JUnitTestExecutorTest.Told told = run(folder);
        assertEquals(TestOutcome.FAILED, told.results.get(1).outcome());
        assertTrue(told.results.get(1).message().contains("429, too many requests, and asks to wait 900 s"), told.results.get(1).message());
        assertEquals(1, logins.get());
    }
}
