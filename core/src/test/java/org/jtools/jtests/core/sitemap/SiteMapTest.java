package org.jtools.jtests.core.sitemap;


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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.LanguageModel.ModelException;
import org.jtools.jtests.core.port.ModelRequest;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.Target;
import org.jtools.jtests.core.workbench.Site;
import org.jtools.jtests.core.workbench.Workspace;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The site map: its page keys, its file, the analysis that finds the pages without changing anything on the site. */
class SiteMapTest {

    private static final URI ORIGIN = URI.create("https://shop.example");
    private static final Credentials LOGIN = new Credentials("alice.tester", "s3cret-Pa55");
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-09T10:00:00Z"), ZoneOffset.UTC);

    /**
     * A shop behind a login: its home links to the orders by an address, to the settings by a script (href "#"), and
     * offers a way out, a reset, an action, another site, a file, a page that is not there and two links that show the
     * user's name. It records what it visits and clicks.
     */
    static final class FakeShop implements Browser {
        final List<String> visited = new ArrayList<>();
        final List<String> clicked = new ArrayList<>();
        String path = "/";
        /** The address's query, as a browser keeps it. */
        String query = "";
        boolean loggedIn;

        private static final Map<String, List<OutlineLink>> LINKS = Map.of(
                "/home", List.of(
                        new OutlineLink(0, "Orders", "/orders", "https://shop.example/orders", true),
                        new OutlineLink(1, "Settings", "#", "https://shop.example/home#", true),
                        new OutlineLink(2, "Log out", "/logout", "https://shop.example/logout", true),
                        new OutlineLink(3, "Reset App State", "#", "https://shop.example/home#", true),
                        new OutlineLink(4, "Our blog", "https://blog.other.example/", "https://blog.other.example/", true),
                        new OutlineLink(5, "Price list", "/prices.pdf", "https://shop.example/prices.pdf", true),
                        new OutlineLink(6, "Old page", "/gone", "https://shop.example/gone", true),
                        new OutlineLink(7, "Profile of alice.tester", "/profile", "https://shop.example/profile", true),
                        new OutlineLink(8, "Add to favourites", "#", "https://shop.example/home#", true),
                        new OutlineLink(9, "My page", "/users/alice.tester", "https://shop.example/users/alice.tester", true)),
                "/orders", List.of(
                        new OutlineLink(0, "Home", "/home", "https://shop.example/home", true),
                        new OutlineLink(1, "Tea", "/orders/item?id=1", "https://shop.example/orders/item?id=1", true),
                        new OutlineLink(2, "Coffee", "/orders/item?id=2", "https://shop.example/orders/item?id=2", true)));

        @Override
        public Login open(URI url, Credentials credentials) { path = url.getPath(); return new Login(true, List.of(), ""); }

        @Override
        public void openForLoginByHand(URI url, Credentials credentials) {}

        @Override
        public PageSnapshot snapshot() { return new PageSnapshot("https://shop.example" + path, "", ""); }

        @Override
        public boolean asksForLogin() { return !loggedIn; }

        @Override
        public Login logIn(Credentials credentials) {
            loggedIn = credentials.username().equals("alice.tester");
            if (loggedIn) path = "/home";
            return new Login(loggedIn, List.of(), "");
        }

        @Override
        public PageDom dom() { return new PageDom("", List.of()); }

        @Override
        public byte[] screenshot() { return new byte[0]; }

        @Override
        public int count(Target target) { return 1; }

        @Override
        public void highlight(BrowserStep step, int number) {}

        @Override
        public void clearHighlight() {}

        @Override
        public void perform(BrowserStep step) {}

        @Override
        public void close() {}

        @Override
        public PageOutline visit(URI url) {
            visited.add(url.getPath());
            path = url.getPath();
            query = url.getRawQuery() == null ? "" : "?" + url.getRawQuery();
            // the orders answered 404 and shown all the same, as a site made of one script's page does
            return outline(path.equals("/gone") || path.equals("/orders") ? 404 : 200);
        }

        @Override
        public PageOutline outline() { return outline(0); }

        @Override
        public String follow(OutlineLink link) {
            clicked.add(link.name());
            if (link.name().equals("Settings")) path = "/settings";
            return "https://shop.example" + path;
        }

        private PageOutline outline(int status) {
            if (!loggedIn) return new PageOutline("https://shop.example/", status, "Sign in", List.of("Sign in"),
                    List.of("textbox \"Username\"", "textbox \"Password\"", "button \"Sign in\""), List.of());
            if (path.equals("/gone")) return new PageOutline("https://shop.example/gone", status, "Not found", List.of("Page not found"), List.of(),
                    List.of(new OutlineLink(0, "Home", "/home", "https://shop.example/home", true)));
            String heading = switch (path) {
                case "/home" -> "Welcome, alice.tester";
                case "/orders" -> "Your orders";
                case "/settings" -> "Settings";
                default -> path;
            };
            return new PageOutline("https://shop.example" + path + query, status, "Shop", List.of(heading),
                    List.of("button \"Add to cart\"", "button \"Add to cart\"", "textbox \"Search\""), LINKS.getOrDefault(path, List.of()));
        }
    }

    @Test
    void keysAPageByItsPathWhateverItsQuery() {
        assertEquals("/cart.html", PageKey.of(ORIGIN, "https://shop.example/cart.html#top"));
        assertEquals("/cart", PageKey.of(ORIGIN, "/cart/"));
        assertEquals("/", PageKey.of(ORIGIN, "https://shop.example"));
        assertEquals("/item?…", PageKey.of(ORIGIN, "/item?id=4"));
        assertEquals("/item", PageKey.of(URI.create("https://www.shop.example"), "https://shop.example/item"), "www. or not, the same site");
        assertNull(PageKey.of(ORIGIN, "https://other.example/cart"), "another site");
        assertNull(PageKey.of(ORIGIN, "/prices.pdf"), "a file");
        assertNull(PageKey.of(ORIGIN, "mailto:shop@example.com"));
    }

    @Test
    void mapsThePagesByTheirLinksAndChangesNothingOnTheSite() throws Exception {
        FakeShop shop = new FakeShop();
        SiteMapper.Outcome outcome = SiteMapper.map(shop, URI.create("https://shop.example/"), LOGIN, CLOCK, quiet());
        SiteMap map = outcome.map();

        assertEquals(List.of("/", "/home", "/orders", "/settings", "/profile", "/orders/item?…"), map.keys());
        assertEquals("", outcome.note());
        assertEquals("2026-12-09 10:00", map.analysedAt());
        SiteMap.Page home = map.page("/home").orElseThrow();
        assertEquals(List.of(new SiteMap.Link("Orders", "/orders"), new SiteMap.Link("Settings", "/settings"),
                new SiteMap.Link("Profile of {{username}}", "/profile")), home.links(), "a script's link clicked; the login scrubbed");
        assertEquals(List.of("button \"Add to cart\" ×2", "textbox \"Search\""), home.controls());
        assertEquals(List.of(new SiteMap.Link("Home", "/home"), new SiteMap.Link("Tea", "/orders/item?…"), new SiteMap.Link("Coffee", "/orders/item?…")),
                map.page("/orders").orElseThrow().links());

        assertFalse(shop.visited.contains("/logout"), "never the way out");
        assertEquals(List.of("Settings"), shop.clicked, "never the reset, nor an action: only the links to a page a script opens");
        assertFalse(shop.visited.contains("/users/alice.tester"), "a page whose address shows the login is left out");
        assertTrue(map.complete());
        String written = SiteMapMarkdown.write(map);
        assertFalse(written.contains("alice.tester") || written.contains("s3cret"), written);
    }

    @Test
    void neverFollowsAWayOutNorWhatUndoesSomething() {
        assertTrue(SiteMapper.risky("Log out", "#"));
        assertTrue(SiteMapper.risky("My account", "/account/logout"));
        assertTrue(SiteMapper.risky("Reset App State", "#"));
        assertTrue(SiteMapper.risky("Empty cart", "#"));
        assertTrue(SiteMapper.risky("Order 12", "/orders/12/delete"));
        assertFalse(SiteMapper.risky("Cart, empty", ""), "a cart that is empty is still the cart");
        assertFalse(SiteMapper.risky("Orders", "/orders"));
        assertFalse(SiteMapper.risky("Clearance sale", "/clearance"), "a word that starts like one is not one in the address");
    }

    @Test
    void mapsTheLoginPageAloneWithoutTheLogin() throws Exception {
        SiteMapper.Outcome outcome = SiteMapper.map(new FakeShop(), URI.create("https://shop.example/"), Credentials.none(), CLOCK, quiet());
        assertEquals(List.of("/"), outcome.map().keys());
        assertTrue(outcome.note().startsWith("The site asks for a login"), outcome.note());
        assertTrue(outcome.needsLogin(), "the login, given, maps the pages behind it");
        assertFalse(outcome.map().complete(), "a map without the login knows only some pages");
        SiteMap read = SiteMapMarkdown.read(SiteMapMarkdown.write(outcome.map()));
        assertEquals(outcome.note(), read.stoppedShort(), "why it is partial, kept in its file");
        assertFalse(read.complete());
    }

    @Test
    void tellsAnAnalysisThatStoppedAtTheLoginPageFromAnyOther(@TempDir Path folder) throws Exception {
        SiteMapper.Outcome refused = SiteMapper.map(new FakeShop(), URI.create("https://shop.example/"), new Credentials("bob", "wrong"), CLOCK, quiet());
        assertTrue(refused.note().startsWith("The login did not work"), refused.note());
        assertTrue(refused.needsLogin(), "a login that did not work is asked for again");
        assertFalse(SiteMapper.map(new FakeShop(), URI.create("https://shop.example/"), LOGIN, CLOCK, quiet()).needsLogin());

        // after a restart, only the map's file tells how its analysis ended: its note, in the words the mapper wrote
        Workspace workspace = new Workspace(folder);
        SiteMaps maps = new SiteMaps(workspace, visible -> new FakeShop(), () -> { throw new org.jtools.jtests.core.JTestsException("none"); }, CLOCK);
        assertFalse(maps.analysis("shop").needsLogin(), "no map, no analysis");
        workspace.writeSiteMap("shop", SiteMapMarkdown.write(refused.map()));
        assertEquals(refused.note(), maps.analysis("shop").note());
        assertTrue(maps.analysis("shop").needsLogin());
        workspace.writeSiteMap("shop", SiteMapMarkdown.write(new SiteMap("https://shop.example", "2026-12-09 10:00",
                "The site asks for a login: give it, then analyse the site again.", List.of(), "")));
        assertTrue(maps.analysis("shop").needsLogin(), "an older map's shorter words");
        workspace.writeSiteMap("shop", SiteMapMarkdown.write(new SiteMap("https://shop.example", "2026-12-09 10:00",
                "The site logged JTests out at /bye: the map stops there.", List.of(), "")));
        assertFalse(maps.analysis("shop").needsLogin(), "logged out on the way: the login worked");

        // this session's analysis tells it from then on
        maps.analyse(new Site("shop", "Shop", "https://shop.example/"), Credentials.none());
        for (int i = 0; i < 200 && maps.analysis("shop").running(); i++) Thread.sleep(10);
        assertTrue(maps.analysis("shop").needsLogin(), maps.analysis("shop").note());
    }

    @Test
    void readsItsFileBackAndLeavesOutWhatIsNotAMap() {
        SiteMap map = new SiteMap("https://shop.example", "2026-12-09 10:00", "", List.of(
                new SiteMap.Page("/cart", "Shop", List.of("Your cart"), List.of("button \"Checkout\""), List.of(new SiteMap.Link("Home", "/home"))),
                new SiteMap.Page("/item?…", "Shop", List.of(), List.of(), List.of())), "The products page is called Inventory.");
        String written = SiteMapMarkdown.write(map);
        assertEquals(map, SiteMapMarkdown.read(written));

        String edited = written.replace("### /cart", "### not a page").replace("- Links: \"Home\" → /home", "- Links: \"Home\" → https://evil.example/");
        SiteMap read = SiteMapMarkdown.read(edited);
        assertEquals(List.of("/item?…"), read.keys(), "a section that is no page is left out");
        assertEquals(SiteMap.NONE, SiteMapMarkdown.read("# Something else\n"));
        assertTrue(map.complete());
        SiteMap unsaid = SiteMapMarkdown.read(written.replace("Every page its links lead to is here.\n", ""));
        assertFalse(unsaid.complete(), "a file that does not say the map is complete is a partial map");
        assertEquals(SiteMapMarkdown.NOT_SAID, unsaid.stoppedShort());
    }

    @Test
    void keepsTheNotesWhenTheSiteIsAnalysedAgain(@TempDir Path folder) throws Exception {
        Workspace workspace = new Workspace(folder);
        SiteMaps maps = new SiteMaps(workspace, visible -> new FakeShop(), () -> { throw new org.jtools.jtests.core.JTestsException("none"); }, CLOCK);
        Site site = new Site("shop", "Shop", "https://shop.example/");
        maps.saveNotes(site, "Never press Reset.");
        assertEquals("Never press Reset.", maps.read("shop").notes());
        assertTrue(maps.read("shop").isEmpty(), "notes before any analysis: a map of no page");

        maps.analyse(site, LOGIN);
        for (int i = 0; i < 200 && maps.analysis("shop").running(); i++) Thread.sleep(10);
        SiteMap map = maps.read("shop");
        assertEquals(6, map.pages().size());
        assertEquals("Never press Reset.", map.notes());
        assertEquals(map, maps.forPrompt(site));
        assertEquals(SiteMap.NONE, maps.forPrompt(new Site("shop", "Shop", "https://moved.example/")), "a map of another address is not used");
        assertFalse(workspace.siteMap("shop").contains("alice.tester"));
        assertEquals("No language model chosen: the pages have no purpose nor other names.", maps.analysis("shop").note());
    }

    @Test
    void hasTheModelSayWhatEachPageIsForAndWhatPeopleCallIt(@TempDir Path folder) throws Exception {
        Workspace workspace = new Workspace(folder);
        List<String> asked = new java.util.concurrent.CopyOnWriteArrayList<>();
        LanguageModel model = new LanguageModel() {
            @Override
            public String answer(ModelRequest request) {
                asked.add(request.question());
                return """
                        Here it is:
                        {"site": "A shop of alice.tester's: orders, settings and a profile.",
                         "pages": [
                           {"page": "/orders", "purpose": "See the orders made.", "names": ["Orders", "repository", "purchases", "/orders", "alice.tester's list"]},
                           {"page": "https://shop.example/settings", "purpose": "Change the settings.", "names": ["preferences"]},
                           {"page": "/secret", "purpose": "A page the model made up.", "names": ["secret"]},
                           {"page": "/home", "purpose": 42}
                         ]}""";
            }

            @Override
            public String describe() { return "fake model"; }
        };
        SiteMaps maps = new SiteMaps(workspace, visible -> new FakeShop(), () -> model, CLOCK);
        Site site = new Site("shop", "Shop", "https://shop.example/");
        maps.analyse(site, LOGIN);
        for (int i = 0; i < 200 && maps.analysis("shop").running(); i++) Thread.sleep(10);

        assertEquals(1, asked.size(), "one question for the whole site");
        assertTrue(asked.getFirst().contains("- /orders — title \"Shop\" — headings: Your orders"), asked.getFirst());
        assertFalse(asked.getFirst().contains("alice.tester"), "the question holds no login");
        SiteMap map = maps.read("shop");
        assertEquals("A shop of {{username}}'s: orders, settings and a profile.", map.summary());
        assertEquals("fake model", map.describedBy());
        SiteMap.Page orders = map.page("/orders").orElseThrow();
        assertEquals("See the orders made.", orders.purpose());
        assertEquals(List.of("orders", "repository", "purchases"), orders.names(), "no address, no login");
        assertEquals(List.of("preferences"), map.page("/settings").orElseThrow().names(), "a page written in full is that page");
        assertEquals("", map.page("/home").orElseThrow().purpose(), "what is not as asked is left out");
        assertFalse(map.knows("/secret"), "never a page the model made up");
        assertEquals("", maps.analysis("shop").note());

        String section = org.jtools.jtests.core.prompt.SiteMapPrompt.section(map, "go to the repository page", "https://shop.example/home");
        assertTrue(section.contains("The site: A shop of {{username}}'s"), section);
        assertTrue(section.contains("Pages that match the step:\n- /orders — See the orders made."), "a name the site never shows finds its page: " + section);
    }

    @Test
    void keepsTheNotesWholeInALargeMapsPart() {
        List<SiteMap.Page> pages = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            pages.add(new SiteMap.Page("/page" + i, "Shop", List.of("Page " + i + " of the shop"), List.of("button \"Add to cart\" ×6", "button \"Open Menu\""),
                    List.of(new SiteMap.Link("Cart", "/page0")), "A page of the shop, number " + i + ", with its products and its cart.",
                    List.of("page " + i, "products " + i)));
        }
        SiteMap large = new SiteMap("https://shop.example", "2026-12-09 10:00", "", pages, "The repository page is /page7.", "A shop.", "fake");
        String section = org.jtools.jtests.core.prompt.SiteMapPrompt.section(large, "open the products page", "https://shop.example/page3");
        assertTrue(section.endsWith("The person's notes on this site:\nThe repository page is /page7.\n"), section);
        assertTrue(section.length() <= 2400, "short, for a small model: " + section.length());
    }

    @Test
    void stopsNamingThePagesAtOnce(@TempDir Path folder) throws Exception {
        java.util.concurrent.CountDownLatch asked = new java.util.concurrent.CountDownLatch(1);
        LanguageModel thinking = new LanguageModel() {
            @Override
            public String answer(ModelRequest request) throws ModelException {
                asked.countDown();
                try {
                    Thread.sleep(60_000);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new ModelException("Interrupted while fake was answering.");
                }
                throw new AssertionError("the answer is given up");
            }

            @Override
            public String describe() { return "fake"; }
        };
        Workspace workspace = new Workspace(folder);
        SiteMaps maps = new SiteMaps(workspace, visible -> new FakeShop(), () -> thinking, CLOCK);
        maps.analyse(new Site("shop", "Shop", "https://shop.example/"), LOGIN);
        assertTrue(asked.await(5, java.util.concurrent.TimeUnit.SECONDS));
        assertTrue(maps.analysis("shop").naming());
        maps.stop("shop");
        for (int i = 0; i < 100 && maps.analysis("shop").running(); i++) Thread.sleep(10);
        assertFalse(maps.analysis("shop").running(), "stopped without waiting for the answer");
        assertEquals("Stopped before the model said what the pages are for.", maps.analysis("shop").note());
        assertEquals(6, maps.read("shop").pages().size(), "the pages found are kept");
    }

    @Test
    void keepsTheMapWhenTheModelDoesNotAnswerAsAsked() {
        List<SiteMap.Page> asked = List.of(new SiteMap.Page("/cart", "Shop", List.of(), List.of(), List.of()));
        assertNull(PageNamesPrompt.read("I cannot help with that.", asked, ORIGIN, LOGIN));
        assertNull(PageNamesPrompt.read("{not json}", asked, ORIGIN, LOGIN));
    }

    private static SiteMapper.Progress quiet() {
        return new SiteMapper.Progress() {
            @Override
            public void at(String key, int pagesFound) {}

            @Override
            public boolean stopAsked() { return false; }
        };
    }
}
