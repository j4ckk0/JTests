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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpServer;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.StoppableWork;
import org.jtools.jtests.core.build.BuildSession;
import org.jtools.jtests.core.build.BuildState;
import org.jtools.jtests.core.build.Connection;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.port.Browsers;
import org.jtools.jtests.core.sitemap.SiteMaps;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.jtools.jtests.core.variant.VariantPlayer;
import org.jtools.jtests.core.variant.VariantPlayer.Outcome;
import org.jtools.jtests.core.variant.VariantPlayer.Verdict;
import org.jtools.jtests.core.workbench.Site;
import org.jtools.jtests.core.workbench.Workspace;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A demo, the monkey test, a site's analysis and Build on a site that takes only so many logins at a time: they wait when the site says so, and only then. */
class LoginLimitInBrowserTest {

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
    private static final Credentials ADA = new Credentials("ada", "lovelace");

    private HttpServer server;
    private boolean byScript, busyElsewhere;
    /** The logins refused, from which to which, with which status, and the wait then asked for. */
    private int refusedFrom = 1, refusedTo, status = 429;
    /** How many times the site's first page is itself refused. */
    private final AtomicInteger openingsRefused = new AtomicInteger();
    private volatile String retryAfter = "1";
    private final AtomicInteger logins = new AtomicInteger();
    private final List<String> waits = new CopyOnWriteArrayList<>();
    private BuildSession session;

    @BeforeEach
    void theSite() throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            exchange.getRequestBody().readAllBytes();
            String path = exchange.getRequestURI().getPath();
            boolean in = path.equals("/in"), home = path.equals("/home"), busy = path.equals("/busy");
            int login = in ? logins.incrementAndGet() : 0;
            boolean refused = in && login >= refusedFrom && login <= refusedTo;
            boolean closed = path.equals("/") && openingsRefused.getAndUpdate(left -> Math.max(0, left - 1)) > 0;
            int answer = busy || closed ? 429 : refused ? status : 200;
            if (answer == 429) exchange.getResponseHeaders().set("Retry-After", retryAfter);
            String page = refused || closed ? "<h1>Refused</h1>" : in || home ? "<h1>Welcome</h1><a href='/home'>Orders</a>"
                    : FORM + (busyElsewhere ? BUSY_ELSEWHERE : "") + (byScript ? BY_SCRIPT : "");
            byte[] body = ("<!doctype html>" + page).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(answer, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        if (session != null) session.close();
        server.stop(0);
    }

    private TestPlan welcome() {
        return TestPlan.ofActions("Welcome", "Be welcome", URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/"), LOGIN, false, null,
                List.of(new BrowserStep(StepAction.EXPECT_VISIBLE, Target.role("heading", "Welcome"), null, "Be welcome")));
    }

    private static Browsers browsers() throws Exception { return PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true); }

    private VariantPlayer monkey() throws Exception {
        return new VariantPlayer(browsers(), ADA, said -> { if (!said.isEmpty()) waits.add(said.english()); });
    }

    private BuildState beginDemo() throws Exception {
        session = new BuildSession(browsers(), () -> { throw new AssertionError("no model in a demo"); });
        session.loadTest("shop", welcome());
        return session.startDemo(ADA);
    }

    /** The demo played to its end, each wait it says noted. */
    private BuildState.DemoState demo() throws Exception {
        beginDemo();
        session.playDemo(Duration.ZERO);
        Said last = null;
        for (int i = 0; i < 2000 && session.state().demo().playing(); i++) {
            Said now = session.state().demo().waiting();
            if (now != null && now != last) waits.add(now.english());
            last = now;
            Thread.sleep(20);
        }
        return session.state().demo();
    }

    private void waitUntilItWaits() throws Exception {
        for (int i = 0; i < 1000 && session.state().demo().waiting() == null; i++) Thread.sleep(20);
        assertTrue(session.state().demo().waiting() != null, "it waits: " + session.state().demo());
    }

    @Test
    void theMonkeyTestWaitsAsLongAsTheSiteAsksThenLogsInAgain() throws Exception {
        byScript = true;
        refusedTo = 2;
        VariantPlayer.Base base = monkey().playBase(welcome(), new StoppableWork("stopped"));
        assertEquals(3, logins.get());
        assertEquals(2, waits.size(), waits.toString());
        assertTrue(waits.getFirst().contains("waiting 1 s"), waits.toString());
        // the same base as on a day the site refuses nothing: a login refused for now is no error of its pages
        logins.set(refusedTo);
        VariantPlayer.Base unhindered = monkey().playBase(welcome(), new StoppableWork("stopped"));
        base.reactions().forEach((step, page) -> assertEquals(unhindered.reactions().get(step).failedRequests(), page.failedRequests(), "step " + step));
    }

    @Test
    void theMonkeyTestTakesARefusalThatIsTheWholePageForNoLogin() throws Exception {
        refusedTo = 1;
        monkey().playBase(welcome(), new StoppableWork("stopped"));
        assertEquals(2, logins.get());
        assertEquals(1, waits.size());
    }

    @Test
    void theMonkeyTestSendsAWrongPasswordOnce() throws Exception {
        byScript = true;
        busyElsewhere = true;
        refusedTo = 9;
        status = 403;
        assertThrows(JTestsException.class, () -> monkey().playBase(welcome(), new StoppableWork("stopped")));
        assertEquals(1, logins.get(), "sent again, it could lock the account: what the site refused was not the login");
        assertEquals(List.of(), waits);
    }

    @Test
    void theMonkeyTestSaysWhyWhenTheSiteAsksForTooLongAndKeepsWhatItPlayed() throws Exception {
        refusedTo = 9;
        retryAfter = "900";
        JTestsException refused = assertThrows(JTestsException.class, () -> monkey().playBase(welcome(), new StoppableWork("stopped")));
        assertTrue(refused.getMessage().contains("asks to wait 900 s"), refused.getMessage());
        assertEquals(1, logins.get());

        // the test itself passes, then the site takes no more logins: the variant says nothing of the site
        logins.set(0);
        refusedFrom = 2;
        VariantPlayer player = monkey();
        List<Outcome> outcomes = player.playVariants(welcome(), new StoppableWork("stopped"), (done, of) -> {});
        assertTrue(player.loginLimited());
        assertEquals(2, logins.get(), "no login is sent for the variants after it");
        assertEquals(1, outcomes.size());
        assertEquals(Verdict.UNSURE, outcomes.getFirst().verdict());
        assertFalse(outcomes.getFirst().found(), "never a finding");
    }

    @Test
    void aStopEndsTheMonkeyTestsWaitAtOnce() throws Exception {
        refusedTo = 9;
        retryAfter = "100";
        StoppableWork job = new StoppableWork("stopped");
        VariantPlayer player = new VariantPlayer(browsers(), ADA, said -> { if (!said.isEmpty()) Thread.ofVirtual().start(() -> {
            sleep(200);
            job.stop();
        }); });
        long begun = System.nanoTime();
        assertThrows(StoppableWork.Stopped.class, () -> player.playBase(welcome(), job));
        assertTrue(Duration.ofNanos(System.nanoTime() - begun).toSeconds() < 30);
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    void aDemoWaitsAsLongAsTheSiteAsksThenLogsInAgain() throws Exception {
        byScript = true;
        refusedTo = 2;
        BuildState.DemoState played = demo();
        assertNull(played.failure(), String.valueOf(played.failure()));
        assertTrue(played.over());
        assertEquals(3, logins.get());
        assertEquals(2, waits.size(), waits.toString());
    }

    @Test
    void aDemoWaitsWhenTheSitesFirstPageIsItselfRefused() throws Exception {
        openingsRefused.set(2);
        BuildState.DemoState played = demo();
        assertNull(played.failure(), String.valueOf(played.failure()));
        assertTrue(played.over());
        assertEquals(1, logins.get());
        assertEquals(1, waits.size(), "the page the demo opens on, then its first step: " + waits);
    }

    @Test
    void aDemoSendsAWrongPasswordOnce() throws Exception {
        byScript = true;
        busyElsewhere = true;
        refusedTo = 9;
        status = 403;
        assertTrue(demo().failure() != null);
        assertEquals(1, logins.get());
        assertEquals(List.of(), waits);
    }

    @Test
    void aDemoSaysWhyWhenTheSiteAsksForTooLong() throws Exception {
        refusedTo = 9;
        retryAfter = "900";
        BuildState.DemoState played = demo();
        assertTrue(played.failure().english().contains("asks to wait 900 s"), played.failure().english());
        assertEquals(1, logins.get());
    }

    @Test
    void aDemosWaitIsPausedAndStoppedAtOnceAndNextSendsNothingBeforeItIsOver() throws Exception {
        refusedTo = 1;
        retryAfter = "100";
        beginDemo();
        assertEquals(2, session.demoNext().demo().currentNumber());
        BuildState refused = session.demoNext();
        assertEquals(2, refused.demo().currentNumber(), "the login is still to do");
        assertTrue(refused.demo().playing() && refused.demo().waiting() != null, "it will log in again by itself");
        long begun = System.nanoTime();
        BuildState paused = session.pauseDemo();
        assertTrue(!paused.demo().playing() && paused.demo().waiting() == null);
        assertTrue(session.demoNext().demo().waiting() != null, "too early: it waits on");
        assertEquals(1, logins.get(), "nothing sent before the wait is over");
        assertNull(session.stopDemo().demo());
        assertTrue(Duration.ofNanos(System.nanoTime() - begun).toSeconds() < 5);
    }

    @Test
    void aDemoGoneThroughStepByStepLogsInAgainByItselfThenWaitsForNext() throws Exception {
        refusedTo = 1;
        beginDemo();
        session.demoNext();
        session.demoNext();
        waitUntilItWaits();
        for (int i = 0; i < 1000 && session.state().demo().playing(); i++) Thread.sleep(20);
        BuildState.DemoState after = session.state().demo();
        assertEquals(3, after.currentNumber(), "logged in, the test's first step is shown: " + after);
        assertFalse(after.over());
        assertEquals(2, logins.get());
    }

    /** The site analysed to its end, each wait it says noted. */
    private SiteMaps analysed(Path folder) throws Exception {
        SiteMaps maps = new SiteMaps(new Workspace(folder), browsers(), () -> { throw new JTestsException("no model"); }, Clock.systemUTC());
        maps.analyse(new Site("shop", "Shop", welcome().url().toString()), ADA);
        Said last = Said.NOTHING;
        for (int i = 0; i < 3000 && maps.analysis("shop").running(); i++) {
            Said now = maps.analysis("shop").waiting();
            if (!now.isEmpty() && now != last) waits.add(now.english());
            last = now;
            Thread.sleep(20);
        }
        return maps;
    }

    @Test
    void anAnalysisWaitsForTheSitesFirstPageThenForItsLogin(@TempDir Path folder) throws Exception {
        byScript = true;
        openingsRefused.set(1);
        refusedTo = 1;
        SiteMaps maps = analysed(folder);
        assertEquals(2, logins.get());
        assertEquals(2, waits.size(), waits.toString());
        assertTrue(maps.read("shop").keys().contains("/home"), maps.lastNote("shop") + maps.read("shop").keys());
        assertFalse(maps.markdown("shop").contains("Refused"), "the page that refuses is no page of the site");
    }

    @Test
    void anAnalysisSendsAWrongPasswordOnce(@TempDir Path folder) throws Exception {
        byScript = true;
        busyElsewhere = true;
        refusedTo = 9;
        status = 403;
        assertTrue(analysed(folder).analysis("shop").needsLogin());
        assertEquals(1, logins.get());
        assertEquals(List.of(), waits);
    }

    /** Build opening the site for a new test, on a thread of its own, as the chat has it. */
    private CompletableFuture<BuildState> build(StoppableWork job) throws Exception {
        session = new BuildSession(browsers(), () -> { throw new AssertionError("no model to open a site"); });
        return CompletableFuture.supplyAsync(() -> job.waitFor(() -> session.newTest("shop", welcome().url().toString(), "Welcome", "Be welcome", ADA)));
    }

    private List<String> saidToWait() {
        return session.state().chat().stream().map(line -> line.said().english()).filter(said -> said.contains("waiting")).toList();
    }

    private void waitUntilBuildSaysItWaits() throws Exception {
        for (int i = 0; i < 1500 && saidToWait().isEmpty(); i++) Thread.sleep(20);
        assertFalse(saidToWait().isEmpty(), "said while it waits, not once it is over");
    }

    @Test
    void buildWaitsAsLongAsTheSiteAsksThenLogsInAgain() throws Exception {
        openingsRefused.set(1);
        refusedTo = 1;
        BuildState built = build(new StoppableWork("stopped")).join();
        assertEquals(Connection.LOGGED_IN, built.connection());
        assertEquals(2, logins.get());
        assertEquals(2, saidToWait().size(), "the site's first page, then its login: " + saidToWait());
        assertEquals(3, built.login().steps().size(), "the login of the test, once: " + built.login());
    }

    @Test
    void buildSendsAWrongPasswordOnceAndLeavesTheLoginToTheUser() throws Exception {
        byScript = true;
        busyElsewhere = true;
        refusedTo = 9;
        status = 403;
        assertEquals(Connection.LOGIN_BY_HAND, build(new StoppableWork("stopped")).join().connection());
        assertEquals(1, logins.get());
        assertEquals(List.of(), saidToWait());
    }

    @Test
    void buildSaysWhyWhenTheSiteAsksForTooLong() throws Exception {
        refusedTo = 9;
        retryAfter = "900";
        CompletableFuture<BuildState> building = build(new StoppableWork("stopped"));
        CompletionException refused = assertThrows(CompletionException.class, building::join);
        assertEquals("login.limited", ((JTestsException) refused.getCause()).said().key(), "said in the page's language");
        assertEquals(1, logins.get());
    }

    @Test
    void aStopOrTheBrowserClosedEndsBuildsWaitAtOnce() throws Exception {
        refusedTo = 9;
        retryAfter = "100";
        StoppableWork job = new StoppableWork("stopped");
        CompletableFuture<BuildState> building = build(job);
        waitUntilBuildSaysItWaits();
        long begun = System.nanoTime();
        job.stop();
        assertTrue(assertThrows(CompletionException.class, building::join).getCause() instanceof StoppableWork.Stopped);
        session.close();

        CompletableFuture<BuildState> again = build(new StoppableWork("stopped"));
        waitUntilBuildSaysItWaits();
        assertEquals(Connection.DISCONNECTED, session.disconnect().connection());
        assertThrows(CompletionException.class, again::join);
        assertTrue(Duration.ofNanos(System.nanoTime() - begun).toSeconds() < 40);
        assertEquals(2, logins.get());
    }
}
