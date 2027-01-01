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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpServer;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.build.MapTestBuilder;
import org.jtools.jtests.core.build.MapTestBuilder.Outcome;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.Browsers;
import org.jtools.jtests.core.sitemap.MapTests;
import org.jtools.jtests.core.sitemap.MapTests.Kind;
import org.jtools.jtests.core.sitemap.MapTests.Suggestion;
import org.jtools.jtests.core.sitemap.SiteMap;
import org.jtools.jtests.core.sitemap.SiteMapMarkdown;
import org.jtools.jtests.core.sitemap.SiteMapper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The tests a site's map suggests, done on a real site: those made, and those a careless check would have let through. */
class MapTestBuilderTest {

    private static final String HOME = """
            <title>Shop</title><style>nav a { text-transform: uppercase } #more { display: none }</style>
            <nav><a href="/products">Our products</a> <a href="/guide">Guide</a> <a href="/contact">Contact us</a> <a href="/people">People</a> <a href="/order">Order</a>
              <a href="/last">%%d seconds ago</a> <a href="/job">Job</a> <a href="/news">News</a> <a href="/settings" onclick="return false">Settings</a>
              <a href="/start?now=1" onclick="fetch('/start', { method: 'POST' }); return false">Start</a>
              <div aria-haspopup="menu" onclick="more.style.display = 'block'">More…<div id="more"><a href="/reports">Reports</a></div></div></nav>
            <h1>%s</h1><input name="q" placeholder="Search products">""";
    private static final String PRODUCT_FORM = "<form method='post' action='/products'><label>Name<input name='name' required></label>"
            + "<label>Kind<input name='kind' maxlength='12'></label><button>Add product</button></form>";

    /** A list and a box it needs; and a button that shows another form. */
    private static final String ORDER_FORMS = """
            <form method="post" action="/order"><label>Colour<select name="colour" required><option value="">Choose…</option><option value="r">Red</option></select></label>
              <label>I agree<input type="checkbox" name="agreed" required></label><label>Note<input name="note"></label>
              <button type="button" onclick="address.hidden = false">Add an address</button><button>Order now</button></form>
            <form method="post" action="/order" id="address" hidden><label>Street<input name="street"></label><button>Keep it</button></form>""";

    /** A button that cannot be pressed until a choice is made, which only a person is told. */
    private static final String JOB_FORM = """
            <form method="post" action="/job"><label>Title<input name="title"></label>
              <label><input type="radio" name="kind" value="s" onclick="send.disabled = false">Small job</label>
              <label><input type="radio" name="kind" value="l" onclick="send.disabled = false">Large job</label><button id="send" disabled>Create</button></form>""";

    /** How many pages it served: a link's name tells it, never twice the same. */
    private static final AtomicInteger SERVED = new AtomicInteger();
    /** How many times the link that starts something was let do it. */
    private static final AtomicInteger STARTED = new AtomicInteger();
    /** The names of the products it holds: it takes each once. */
    private static final Set<String> TAKEN = ConcurrentHashMap.newKeySet();
    private static HttpServer server;
    private static URI site;
    private static final Map<String, Outcome> DONE = new ConcurrentHashMap<>();
    private static SiteMap map;

    @BeforeAll
    static void mapsTheSiteAndDoesWhatItSuggests() throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            String sent = URLDecoder.decode(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8), StandardCharsets.UTF_8);
            String said = sent.replace("&", ", ").replace("<", "");
            boolean post = exchange.getRequestMethod().equals("POST");
            if (post && exchange.getRequestURI().getPath().equals("/start")) STARTED.incrementAndGet();
            String page = switch (exchange.getRequestURI().getPath()) {
                case "/" -> HOME.formatted("Welcome");
                case "/products" -> HOME.formatted("Our products") + (post && TAKEN.add(sent.replaceAll("&.*", "")) ? "<p>Added: " + said + "</p>" : PRODUCT_FORM);
                // its heading is the first page's: only the title tells it
                case "/guide" -> HOME.formatted("Welcome").replace("<title>Shop", "<title>The guide");
                // it refuses everything, and says back what was typed
                case "/contact" -> HOME.formatted("Contact") + (post ? "<p>Refused: " + said + "</p>" : "")
                        + "<form method='post'><label>Subject<input name='subject' value='" + said.replace("subject=", "") + "'></label><button>Write to us</button></form>";
                // its heading and title are the first page's, its field that of every page but for what it asks
                case "/people" -> HOME.formatted("Welcome").replace("Search products", "Search people");
                case "/order" -> HOME.formatted("Your order") + (post ? "<p>Taken: " + said + "</p>" : ORDER_FORMS);
                case "/last" -> HOME.formatted("The last order");
                case "/job" -> HOME.formatted("A job") + (post ? "<p>Created: " + said + "</p>" : JOB_FORM);
                // another reader at each load, by a name without a number, which nothing tells from a heading that stays
                case "/news" -> HOME.formatted("Read by " + reader()) + "<h2>What to read</h2>";
                case "/settings" -> HOME.formatted("All the settings");
                case "/start" -> HOME.formatted("It is started");
                case "/reports" -> HOME.formatted("Reports of the month");
                default -> "";
            };
            page = page.replace("%d seconds", SERVED.incrementAndGet() + " seconds");
            byte[] body = ("<!doctype html><html><head><meta charset='utf-8'></head><body>" + page + "</body></html>").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(page.isEmpty() ? 404 : 200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        site = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/");
        Browsers browsers = PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true);
        try (Browser browser = browsers.launchToMap()) {
            map = SiteMapper.map(browser, site, Credentials.none(), Clock.systemDefaultZone(), new SiteMapper.Progress() {
                @Override
                public void at(String key, int pagesFound) {}

                @Override
                public boolean stopAsked() { return false; }

                @Override
                public boolean leaveAlone(int seconds) { return false; }
            }).map();
        }
        // as its file keeps it
        map = SiteMapMarkdown.read(SiteMapMarkdown.write(map));
        MapTestBuilder builder = new MapTestBuilder(browsers, site, Credentials.none(), seconds -> {});
        List<Suggestion> all = MapTests.of(map);
        // the pages side by side, each in its own browser; the forms one after the other, a field left empty after the whole form
        all.parallelStream().filter(one -> one.kind() == Kind.PAGE).forEach(one -> DONE.put(one.title(), builder.build(one, "OpenPage")));
        all.stream().filter(one -> one.kind() != Kind.PAGE).forEach(one -> DONE.put(one.title(), builder.build(one, "SendForm")));
    }

    private static String reader() {
        StringBuilder name = new StringBuilder();
        Integer.toString(SERVED.get()).chars().forEach(digit -> name.append((char) (digit - '0' + 'A')));
        return name + "nne";
    }

    @AfterAll
    static void stops() { server.stop(0); }

    private static List<String> steps(String title) {
        Outcome done = DONE.get(title);
        assertNotNull(done, () -> title + " is not suggested, but " + DONE.keySet());
        assertNotNull(done.plan(), () -> title + ": " + done.why().english());
        return done.plan().steps().stream().map(MapTestBuilderTest::said).toList();
    }

    private static String said(PlanStep step) { return step.action().describe() + " => " + (step.expected() == null ? "" : step.expected().describe()); }

    @Test
    void findsALinkAStyleSheetWritesInCapitals() {
        assertEquals(1, steps("Open OUR PRODUCTS").size());
        assertEquals("expect_visible heading \"Our products\"", DONE.get("Open OUR PRODUCTS").plan().steps().getLast().expected().describe());
    }

    @Test
    void opensTheMenuALinkIsIn() {
        assertEquals("More…", map.page("/").orElseThrow().links().stream().filter(link -> link.to().equals("/reports")).findFirst().orElseThrow().menu());
        List<String> steps = steps("Open REPORTS");
        assertEquals(2, steps.size());
        // the menu is not named by the links it hides
        assertEquals(false, steps.getFirst().split(" => ")[0].contains("Reports"), steps.getFirst());
    }

    @Test
    void checksTheTitleOfAPageNothingElseTells() {
        assertEquals("expect_title The guide", DONE.get("Open GUIDE").plan().steps().getLast().expected().describe());
    }

    @Test
    void checksWhatElseTellsAPageWhoseHeadingChanges() {
        assertTrue(map.page("/news").orElseThrow().headings().getFirst().startsWith("Read "), "the map holds the heading it saw");
        assertEquals("expect_visible heading \"What to read\"", DONE.get("Open NEWS").plan().steps().getLast().expected().describe());
        assertTrue(DONE.get("Open NEWS").plan().request().endsWith("check that the page shows the heading \"What to read\""));
    }

    @Test
    void neverChecksAFieldByWhatThePageBeforeHasToo() {
        assertEquals("expect_visible textbox \"Search people\"", DONE.get("Open PEOPLE").plan().steps().getLast().expected().describe());
    }

    @Test
    void sendsAFormAndLeavesItsRequiredFieldEmpty() {
        List<String> steps = steps("Add product");
        assertEquals(4, steps.size());
        assertEquals("expect_visible css \":text(\"Test-Name-{{run}}\"):not(textarea):not(option):visible\"", steps.getLast().split(" => ")[1], "alone in no element: \"Added: name=Test-Name-…, …\"");
        assertTrue(steps.get(2).startsWith("fill textbox \"Kind\" with Test{{run}}") || steps.get(2).contains("Test{{run}}"), "cut to 12 characters, its number whole: " + steps);
        assertEquals(3, steps("Add product without Name").size());
    }

    @Test
    void createsSomethingNewAtEachRun() throws Exception {
        TestPlan plan = DONE.get("Add product").plan();
        int before = TAKEN.size();
        try (Browser browser = PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true).launch(false)) {
            // the same window opened again is another run, as a demo played twice
            for (int run = 1; run <= 2; run++) {
                browser.open(plan.url(), Credentials.none());
                for (PlanStep step : plan.steps()) {
                    browser.perform(step.action());
                    if (step.expected() != null) browser.perform(step.expected());
                }
                assertEquals(before + run, TAKEN.size());
            }
        }
    }

    @Test
    void checksTheTitleWhenThePageCannotFindTheControlByItsName() throws Exception {
        Outcome done = buildGuideChecking(new MapTests.Control("combobox", "Filter"), new MapTests.Title("The guide"));
        assertNotNull(done.plan(), () -> done.why().english());
        assertEquals("expect_title The guide", done.plan().steps().getLast().expected().describe());
        assertTrue(done.plan().request().endsWith("check that the page's title is \"The guide\""), "it says what it checks: " + done.plan().request());
    }

    @Test
    void neverChecksATitleThePageBeforeHasToo() throws Exception {
        String shop = map.page("/").orElseThrow().title();
        assertEquals("mapTests.notShown", buildGuideChecking(new MapTests.Control("combobox", "Filter"), new MapTests.Title(shop)).why().key());
    }

    @Test
    void choosesInAListAndTicksABoxTheFormNeeds() {
        List<String> steps = steps("Order now");
        assertTrue(steps.stream().anyMatch(step -> step.startsWith("select ") && step.contains("Red => expect_selected")), steps.toString());
        assertTrue(steps.stream().anyMatch(step -> step.startsWith("tick ") && step.contains("=> expect_ticked")), steps.toString());
    }

    @Test
    void showsAFormBehindTheButtonOfAnother() {
        List<String> steps = steps("Keep it");
        assertTrue(steps.stream().anyMatch(step -> step.startsWith("click button \"Add an address\"")), steps.toString());
        assertTrue(steps.getLast().contains("Test-Street"), steps.toString());
    }

    @Test
    void findsALinkWhoseNameChangesByWhereItLeads() {
        Outcome last = DONE.entrySet().stream().filter(one -> one.getKey().endsWith("SECONDS AGO")).findFirst().orElseThrow().getValue();
        assertNotNull(last.plan(), () -> last.why().english());
        assertEquals("a[href=\"/last\"]:visible", last.plan().steps().getLast().action().target().text());
        assertTrue(last.plan().request().startsWith("Click the link to \"/last\""), "it says what it does: " + last.plan().request());
    }

    @Test
    void makesTheChoiceAFormCannotBeSentWithout() {
        List<String> steps = steps("Create");
        assertEquals(1, steps.stream().filter(step -> step.startsWith("tick ")).count(), steps.toString());
        assertTrue(steps.get(2).contains("Small job"), steps.toString());
    }

    @Test
    void neverLetsALinkActOnTheSite() {
        assertEquals("mapTests.actsInstead", DONE.get("Open START").why().key());
        assertEquals(0, STARTED.get());
        assertEquals("mapTests.staysThere", DONE.get("Open SETTINGS").why().key());
    }

    @Test
    void neverLetsALinkOnTheWayToAFormActOnTheSite() throws Exception {
        Suggestion start = suggested("Open START");
        Suggestion form = suggested("Add product");
        List<MapTests.Move> moves = new java.util.ArrayList<>(start.moves());
        moves.addAll(form.moves().stream().filter(move -> !(move instanceof MapTests.Follow)).toList());
        for (Kind kind : List.of(Kind.FORM, Kind.REQUIRED)) {
            Outcome done = new MapTestBuilder(PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true), site, Credentials.none(), seconds -> {})
                    .build(new Suggestion(kind, form.title(), form.start(), form.page(), moves, form.shown(), kind == Kind.FORM), "SendForm");
            assertEquals("mapTests.actsInstead", done.why().key());
            assertEquals(0, STARTED.get());
        }
    }

    private static Suggestion suggested(String title) {
        return MapTests.of(map).stream().filter(one -> one.title().equals(title)).findFirst().orElseThrow();
    }

    @Test
    void refusesATitleThatIsNotTheMaps() throws Exception {
        // the map of a page whose title has changed since
        Outcome done = buildGuideChecking(new MapTests.Title("Another title"));
        assertNull(done.plan());
        assertEquals("mapTests.notShown", done.why().key());
    }

    /** The guide's page opened, that looked for on it. */
    private static Outcome buildGuideChecking(MapTests.Shown first, MapTests.Shown... others) throws Exception {
        Suggestion guide = MapTests.of(map).stream().filter(one -> one.title().equals("Open GUIDE")).findFirst().orElseThrow();
        MapTests.Follow follow = (MapTests.Follow) guide.moves().getLast();
        return new MapTestBuilder(PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true), site, Credentials.none(), seconds -> {}).build(new Suggestion(guide.kind(),
                guide.title(), guide.start(), guide.page(), List.of(new MapTests.Follow(follow.link(), follow.menu(), follow.to(), first, List.of(others))), first, false), "OpenGuide");
    }

    @Test
    void neverTakesARefusalThatRepeatsWhatWasTypedForAnAnswer() {
        Outcome done = DONE.get("Write to us");
        assertNotNull(done);
        assertNull(done.plan());
        assertEquals("mapTests.refused", done.why().key());
    }
}
