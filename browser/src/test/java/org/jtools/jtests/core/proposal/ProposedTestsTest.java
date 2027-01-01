package org.jtools.jtests.core.proposal;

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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

import com.sun.net.httpserver.HttpServer;

import org.jtools.jtests.browser.PlaywrightBrowser;
import org.jtools.jtests.browser.PlaywrightInstallation;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.port.Browsers;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.ModelRequest;
import org.jtools.jtests.core.port.TestExecutor;
import org.jtools.jtests.core.proposal.ProposedTests.Building;
import org.jtools.jtests.core.proposal.ProposedTests.Proposal;
import org.jtools.jtests.core.proposal.ProposedTests.State;
import org.jtools.jtests.core.sitemap.SiteMap;
import org.jtools.jtests.core.sitemap.SiteMapMarkdown;
import org.jtools.jtests.core.sitemap.SiteMaps;
import org.jtools.jtests.core.workbench.Site;
import org.jtools.jtests.core.workbench.Workbench;
import org.jtools.jtests.core.workbench.Workspace;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The tests proposed from a site's map, chosen and built on a small real site that takes only so many logins at a time. */
class ProposedTestsTest {

    private static final String LOGIN = "<h1>Log in</h1><form method='post' action='/in'><input name='username'><input type='password' name='password'><button>Log in</button></form>";
    private static final String HOME = "<title>Shop</title><h1>Welcome</h1><a href='/vets'>Vets</a> <a href='/gone'>Gone</a> <a href='/new'>New owner</a>";
    private static final String FORM = "<h1>New owner</h1><form method='post' action='/new'><label>Name<input name='name' required></label><button>Add owner</button></form>";

    private static final TestExecutor NO_RUNS = new TestExecutor() {
        @Override
        public void compile(Path sources, List<String> classNames, Path classes) {}

        @Override
        public Execution start(Path classes, List<String> classNames, Map<String, String> environment, Listener listener) {
            throw new UnsupportedOperationException("no runs here");
        }
    };

    private HttpServer server;
    /** The logins the site still takes: refused below 1. */
    private final AtomicInteger loginsLeft = new AtomicInteger(100);
    private final AtomicInteger owners = new AtomicInteger(), logins = new AtomicInteger();
    /** The wait a login refused is answered with, 429; none: the login form again, as for a wrong password. */
    private volatile String retryAfter;
    private Workbench workbench;
    private Site shop;
    private ProposedTests proposed;

    @BeforeEach
    void theShop(@TempDir Path folder) throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            String sent = URLDecoder.decode(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8), StandardCharsets.UTF_8);
            boolean post = exchange.getRequestMethod().equals("POST");
            String cookie = String.valueOf(exchange.getRequestHeaders().getFirst("Cookie")), path = exchange.getRequestURI().getPath();
            boolean in = cookie.contains("in=yes");
            if (path.equals("/in")) logins.incrementAndGet();
            if (path.equals("/in") && loginsLeft.getAndDecrement() > 0) {
                exchange.getResponseHeaders().set("Set-Cookie", "in=yes; Path=/");
                in = true;
            }
            if (path.equals("/new") && post) owners.incrementAndGet();
            String page = !in ? LOGIN : switch (path) {
                case "/vets" -> "<title>Vets</title><h1>The vets</h1>";
                case "/gone" -> "<title>Shop</title><h1>Nothing here</h1>";
                case "/new" -> post ? "<h1>Owner added</h1><p>" + sent.replace("name=", "") + "</p>" : FORM;
                default -> HOME;
            };
            byte[] body = ("<!doctype html><meta charset='utf-8'>" + page).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
            exchange.getResponseHeaders().set("Cache-Control", "no-store");
            if (path.equals("/in") && !in && retryAfter != null) {
                exchange.getResponseHeaders().set("Retry-After", retryAfter);
                exchange.sendResponseHeaders(429, -1);
            } else if (path.equals("/in")) {
                exchange.getResponseHeaders().set("Location", "/");
                exchange.sendResponseHeaders(303, -1);
            } else {
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
            exchange.close();
        });
        server.start();
        String origin = "http://127.0.0.1:" + server.getAddress().getPort();
        workbench = new Workbench(new Workspace(folder), NO_RUNS, Map::of);
        shop = workbench.sites().save("", "Shop", origin + "/");
        workbench.sites().setLogin(shop.id(), "ada", "lovelace");
        SiteMap.Form form = new SiteMap.Form("", List.of("textbox \"Name\" (required)"), "button \"Add owner\"");
        workbench.workspace().writeSiteMap(shop.id(), SiteMapMarkdown.write(new SiteMap(origin, "2026-12-26 15:00", "", List.of(
                new SiteMap.Page("/", "Shop", List.of("Welcome"), List.of(), List.of(new SiteMap.Link("Vets", "/vets"), new SiteMap.Link("Gone", "/gone"), new SiteMap.Link("New owner", "/new"))),
                new SiteMap.Page("/vets", "Vets", List.of("The vets"), List.of(), List.of()),
                new SiteMap.Page("/gone", "Shop", List.of("The archive"), List.of(), List.of()),
                new SiteMap.Page("/new", "", List.of("New owner"), List.of(), List.of()).withForms(List.of(form))), "")));
        Browsers browsers = PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true);
        LanguageModel model = new LanguageModel() {
            @Override
            public String answer(ModelRequest request) { return "Vets register the owners of pets."; }

            @Override
            public String describe() { return "scripted"; }
        };
        proposed = new ProposedTests(workbench.workspace(), workbench.sites(), workbench.library(),
                new SiteMaps(workbench.workspace(), browsers, () -> model, Clock.systemDefaultZone()), browsers, () -> model);
    }

    @AfterEach
    void stops() {
        proposed.close();
        server.stop(0);
    }

    private State state() { return proposed.state(shop.id()); }

    private List<String> keys(String... titles) {
        return state().proposals().stream().filter(one -> List.of(titles).contains(one.suggestion().title())).map(Proposal::key).toList();
    }

    private Proposal titled(String title) {
        return state().proposals().stream().filter(one -> one.suggestion().title().equals(title)).findFirst().orElseThrow();
    }

    /** The building over, or as {@code until} says. */
    private Building waitUntil(Predicate<Building> until) throws InterruptedException {
        for (int i = 0; i < 1200 && !until.test(state().building()); i++) Thread.sleep(50);
        assertTrue(until.test(state().building()), state().building().toString());
        return state().building();
    }

    @Test
    void buildsTheOnesChosenInASuiteAndSaysWhyOneIsNot() throws Exception {
        assertEquals(List.of("Add owner", "Add owner without Name", "Open Vets", "Open Gone", "Open New owner"),
                state().proposals().stream().map(one -> one.suggestion().title()).toList(), "what users do first");
        proposed.build(shop.id(), keys("Open Vets", "Open Gone"));
        assertThrows(JTestsException.class, () -> proposed.build(shop.id(), keys("Open New owner")), "one building at a time");
        Building over = waitUntil(building -> !building.running());
        assertEquals("Built: 1 of 2.", over.note().english());
        assertEquals("OpenVets", titled("Open Vets").test());
        assertEquals("mapTests.notShown", titled("Open Gone").why().key());
        assertEquals("ProposedFromTheSite", state().suite());
        assertEquals(List.of("OpenVets"), workbench.library().suites(shop.id()).getFirst().tests());
        assertThrows(JTestsException.class, () -> proposed.build(shop.id(), keys("Open Vets")), "built already");
        workbench.library().deleteSuite(shop.id(), "ProposedFromTheSite");
        workbench.library().deleteTest(shop.id(), "OpenVets");
        assertEquals("", titled("Open Vets").test(), "deleted: proposed again");
    }

    @Test
    void sendsTheWholeFormBeforeOneWithAFieldLeftEmpty() throws Exception {
        proposed.build(shop.id(), keys("Add owner without Name"));
        waitUntil(building -> !building.running());
        assertEquals("AddOwnerWithoutName", titled("Add owner without Name").test(), titled("Add owner without Name").why().english());
        assertEquals("", titled("Add owner").test(), "done, not kept: it was not asked");
        assertEquals(1, owners.get());
    }

    @Test
    void waitsForASiteThatTakesNoMoreLogins() throws Exception {
        retryAfter = "1";
        loginsLeft.set(1);
        proposed.build(shop.id(), keys("Open Vets", "Open New owner"));
        assertTrue(waitUntil(building -> !building.waiting().isEmpty()).waiting().english().contains("waiting 1 s"));
        loginsLeft.set(100);
        Building over = waitUntil(building -> !building.running());
        assertEquals("Built: 2 of 2.", over.note().english());
    }

    @Test
    void stopsAtOnceWhenTheLoginNeverWorks() throws Exception {
        loginsLeft.set(0);
        proposed.build(shop.id(), keys("Open Vets", "Open New owner"));
        Building over = waitUntil(building -> !building.running());
        assertEquals("proposed.noLogin", over.note().key());
        assertEquals("", state().suite());
        assertEquals(1, logins.get());
    }

    @Test
    void neverSendsAgainALoginRefusedForAnotherReason() throws Exception {
        loginsLeft.set(1);
        proposed.build(shop.id(), keys("Open Vets", "Open New owner"));
        Building over = waitUntil(building -> !building.running());
        assertEquals("proposed.noLogin", over.note().key());
        assertEquals(2, logins.get(), "one for each test: sent again, it could lock the account");
        assertEquals("OpenVets", titled("Open Vets").test(), "what was built is kept");
    }

    @Test
    void saysWhyWhenTheSiteAsksForTooLongAndAsksItNoMore() throws Exception {
        retryAfter = "900";
        loginsLeft.set(0);
        proposed.build(shop.id(), keys("Add owner without Name", "Open Vets"));
        Building over = waitUntil(building -> !building.running());
        assertEquals("login.limited", over.note().key());
        assertEquals("login.limited", titled("Add owner without Name").why().key());
        assertEquals(1, logins.get());
    }

    @Test
    void aStopEndsTheWaitAtOnce() throws Exception {
        retryAfter = "100";
        loginsLeft.set(0);
        proposed.build(shop.id(), keys("Open Vets"));
        waitUntil(building -> !building.waiting().isEmpty());
        long begun = System.nanoTime();
        proposed.stop(shop.id());
        assertEquals("proposed.stopped", waitUntil(building -> !building.running()).note().key());
        assertTrue(System.nanoTime() - begun < 10_000_000_000L);
        assertEquals(1, logins.get());
    }

    @Test
    void keepsWhatTheModelSaysTheSiteIsFor() {
        assertEquals("", state().purpose());
        proposed.askPurpose(shop.id());
        assertEquals("Vets register the owners of pets.", state().purpose());
        assertFalse(state().building().running());
    }
}
