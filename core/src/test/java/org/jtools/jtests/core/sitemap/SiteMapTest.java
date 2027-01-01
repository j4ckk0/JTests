package org.jtools.jtests.core.sitemap;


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
import org.jtools.jtests.core.port.Browser.OutlineField;
import org.jtools.jtests.core.port.Browser.OutlineForm;
import org.jtools.jtests.core.port.Browser.OutlineLink;
import org.jtools.jtests.core.port.Browser.OutlineOpener;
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
     * A shop behind a login form: its home links to the orders by an address, to the settings by a script (href "#"),
     * and offers a way out, a reset, an action, another site, a file, a page that is not there and two links that show
     * the user's name; its menu, once opened, shows a link to the reports a script follows. The orders link to five
     * orders, the settings to a route of the page ({@code #/advanced}); the profile's "Lunch menu" leads to another
     * page. It records what it visits, opens and clicks.
     */
    static class FakeShop implements Browser {
        final List<String> visited = new ArrayList<>();
        final List<String> clicked = new ArrayList<>();
        final List<String> opened = new ArrayList<>();
        String path = "/";
        /** The address's query and route, as a browser keeps them. */
        String query = "", fragment = "";
        boolean loggedIn;
        private static final List<OutlineOpener> OPENERS = List.of(new OutlineOpener(0, "Menu"), new OutlineOpener(1, "Delete account"));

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
                        new OutlineLink(2, "Coffee", "/orders/item?id=2", "https://shop.example/orders/item?id=2", true),
                        new OutlineLink(3, "Order 1", "/orders/1", "https://shop.example/orders/1", true),
                        new OutlineLink(4, "Order 2", "/orders/2", "https://shop.example/orders/2", true),
                        new OutlineLink(5, "Order 3", "/orders/3", "https://shop.example/orders/3", true),
                        new OutlineLink(6, "Order 4", "/orders/4", "https://shop.example/orders/4", true),
                        new OutlineLink(7, "Order 5", "/orders/5", "https://shop.example/orders/5", true)),
                "/settings", List.of(
                        new OutlineLink(0, "Advanced", "#/advanced", "https://shop.example/settings#/advanced", true)),
                "/lunch", List.of(
                        new OutlineLink(0, "Today", "/today", "https://shop.example/today", true)));

        @Override
        public Login open(URI url, Credentials credentials) { path = url.getPath(); return new Login(true, List.of(), ""); }

        @Override
        public void openForLoginByHand(URI url, Credentials credentials) {}

        @Override
        public PageSnapshot snapshot() { return new PageSnapshot(address(), "", ""); }

        @Override
        public String address() { return "https://shop.example" + path + query + (fragment.isEmpty() ? "" : "#" + fragment); }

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
            fragment = url.getRawFragment() == null ? "" : url.getRawFragment();
            // the orders answered 404 and shown all the same, as a site made of one script's page does
            return outline(path.equals("/gone") || path.equals("/orders") ? 404 : 200);
        }

        @Override
        public PageOutline outline() { return outline(0); }

        @Override
        public String follow(OutlineLink link) {
            clicked.add(link.name());
            if (link.name().equals("Settings")) path = "/settings";
            if (link.name().equals("Reports")) path = "/reports";
            return "https://shop.example" + path;
        }

        /** The menu opened: a link to the reports, which a script follows, and a button to export them. */
        @Override
        public PageOutline expand(OutlineOpener opener) {
            opened.add(opener.name());
            if (opener.name().equals("Lunch menu")) {
                path = "/lunch";
                return outline(0);
            }
            PageOutline page = outline(0);
            List<OutlineLink> links = new ArrayList<>(page.links());
            links.add(new OutlineLink(links.size(), "Reports", "#", "https://shop.example" + path + "#", true));
            List<String> controls = new ArrayList<>(page.controls());
            controls.add("button \"Export\"");
            return new PageOutline(page.url(), 0, page.title(), page.headings(), controls, page.forms(), links, page.openers());
        }

        private PageOutline outline(int status) {
            if (!loggedIn) return new PageOutline("https://shop.example/", status, "Sign in", List.of("Sign in"),
                    List.of("textbox \"Username\"", "textbox \"Password\"", "button \"Sign in\""),
                    List.of(new OutlineForm("", List.of(new OutlineField("textbox \"Username\"", "", true), new OutlineField("textbox \"Password\"", "password", true)),
                            "button \"Sign in\"")), List.of(), List.of());
            if (path.equals("/gone")) return new PageOutline("https://shop.example/gone", status, "Not found", List.of("Page not found"), List.of(),
                    List.of(new OutlineLink(0, "Home", "/home", "https://shop.example/home", true)));
            String heading = switch (path) {
                case "/home" -> "Welcome, alice.tester";
                case "/orders" -> "Your orders";
                case "/settings" -> "Settings";
                default -> path;
            };
            return new PageOutline(address(), status, "Shop", List.of(heading + (fragment.isEmpty() ? "" : " " + fragment)),
                    List.of("button \"Add to cart\"", "button \"Add to cart\"", "textbox \"Search\""), List.of(), LINKS.getOrDefault(path, List.of()),
                    path.equals("/home") || path.equals("/orders") ? OPENERS
                            : path.equals("/profile") ? List.of(new OutlineOpener(0, "Lunch menu")) : List.of());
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
        assertEquals("/cart", PageKey.of(ORIGIN, "https://shop.example:443/cart"), "https' own port, written or not");
        assertEquals("/cart", PageKey.of(URI.create("http://shop.example:8080"), "https://shop.example:8443/cart"), "a site gone to https");
        assertNull(PageKey.of(URI.create("http://127.0.0.1:3000"), "http://127.0.0.1:8080/cart"), "another application on the same host");
        assertNull(PageKey.of(ORIGIN, "mailto:shop@example.com"));
    }

    /**
     * A site of forms, no login: a search in every page's header, whose Go leads to the results; behind the home's link,
     * a report's form whose Add a section shows a sub-form, whose Add a chart shows another, whose Add a note shows a
     * third, whose Add a tag would show a fourth; its Preview posts. It keeps to reads only when asked; {@code failAfter}
     * presses, every other one fails, as a page that changed would.
     */
    static final class FormsShop implements Browser {
        final List<String> presses = new ArrayList<>();
        final List<String> writes = new ArrayList<>();
        final int failAfter;
        String path = "/home";
        final List<String> shown = new ArrayList<>();
        boolean onlyReads;

        FormsShop(int failAfter) { this.failAfter = failAfter; }

        private static final OutlineForm SEARCH = new OutlineForm("Search", List.of(new OutlineField("textbox \"Query\"", "search", false)), "button \"Go\"", 0,
                List.of("button \"Go\""));
        private static final Map<String, OutlineForm> SUB_FORMS = Map.of(
                "section", new OutlineForm("Section", List.of(new OutlineField("textbox \"Heading\"", "", true)), "button \"Save\"", 2,
                        List.of("button \"Add a chart\"", "button \"Save\"")),
                "chart", new OutlineForm("Chart", List.of(new OutlineField("combobox \"Kind\"", "", false)), "button \"Save\"", 3,
                        List.of("button \"Add a note\"", "button \"Save\"")),
                "note", new OutlineForm("Note", List.of(new OutlineField("textbox \"Text\"", "", false)), "button \"Save\"", 4,
                        List.of("button \"Add a tag\"", "button \"Save\"")),
                "tag", new OutlineForm("Tag", List.of(new OutlineField("textbox \"Tag\"", "", false)), "button \"Save\"", 5, List.of("button \"Save\"")));

        @Override
        public Login open(URI url, Credentials credentials) { path = url.getPath(); return new Login(true, List.of(), ""); }

        @Override
        public void openForLoginByHand(URI url, Credentials credentials) {}

        @Override
        public PageSnapshot snapshot() { return new PageSnapshot("https://forms.example" + path, "", ""); }

        @Override
        public boolean asksForLogin() { return false; }

        @Override
        public Login logIn(Credentials credentials) { return new Login(true, List.of(), ""); }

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
        public void onlyRead() { onlyReads = true; }

        @Override
        public List<String> takeRefusedWrites() {
            List<String> told = List.copyOf(writes);
            writes.clear();
            return told;
        }

        @Override
        public PageOutline visit(URI url) {
            path = url.getPath();
            shown.clear();
            return outline();
        }

        @Override
        public PageOutline outline() {
            List<OutlineForm> forms = new ArrayList<>(List.of(SEARCH));
            List<OutlineLink> links = List.of();
            if (path.equals("/home")) links = List.of(new OutlineLink(0, "New report", "/new", "https://forms.example/new", true));
            if (path.equals("/new")) {
                forms.add(new OutlineForm("Report", List.of(new OutlineField("textbox \"Title\"", "", true)), "button \"Publish\"", 1,
                        List.of("button \"Add a section\"", "button \"Preview\"", "button \"Publish\"")));
                for (String sub : shown) forms.add(SUB_FORMS.get(sub));
            }
            return new PageOutline("https://forms.example" + path, 200, "Forms", List.of(path), List.of(), forms, links, List.of());
        }

        @Override
        public PageOutline press(OutlineForm form, List<String> values, String button) throws BrowserException {
            if (!onlyReads) throw new BrowserException("pressed while it could write");
            presses.add(path + ": " + button);
            if (presses.size() > failAfter) throw new BrowserException("The form or its button " + button + " is gone.");
            switch (button) {
                case "button \"Go\"" -> {
                    path = "/results";
                    shown.clear();
                }
                case "button \"Add a section\"" -> shown.add("section");
                case "button \"Add a chart\"" -> shown.add("chart");
                case "button \"Add a note\"" -> shown.add("note");
                case "button \"Add a tag\"" -> shown.add("tag");
                case "button \"Preview\"" -> writes.add("POST /preview");
                default -> throw new BrowserException("never pressed: " + button);
            }
            return outline();
        }
    }

    @Test
    void pressesTheFormsButtonsFourLevelsDeepEachOnceForTheSiteNeverOneThatSends() throws Exception {
        FormsShop shop = new FormsShop(Integer.MAX_VALUE);
        SiteMap map = SiteMapper.map(shop, URI.create("https://forms.example/home"), Credentials.none(), CLOCK, quiet()).map();

        assertEquals(List.of("/home", "/new", "/results"), map.keys(), "the page the search's Go led to, mapped as it showed");
        assertEquals(List.of("/home: button \"Go\"", "/new: button \"Add a section\"", "/new: button \"Add a chart\"", "/new: button \"Add a note\"",
                        "/new: button \"Add a section\"", "/new: button \"Add a chart\"", "/new: button \"Add a section\"", "/new: button \"Preview\""),
                shop.presses, "the search once for the site; each sub-form's button pressed where it showed, then the way back played again; "
                        + "the note's Add a tag, a fifth level, never; Publish and Save never");
        SiteMap.Page report = map.page("/new").orElseThrow();
        assertEquals(List.of("Search", "Report", "Section", "Chart", "Note"), report.forms().stream().map(SiteMap.Form::name).toList());
        assertEquals("button \"Add a note\"", report.forms().get(4).openedBy());
        assertEquals(List.of("button \"Preview\" → POST /preview"), report.forms().get(1).writesStopped());
        assertTrue(map.page("/home").orElseThrow().links().contains(new SiteMap.Link("Go", "/results", "button")));
    }

    @Test
    void keepsWhatASubFormShowedWhenItCannotBeShownAgain() throws Exception {
        // the search, Add a section and Add a chart pressed; every press after fails, as on a page that changed
        FormsShop shop = new FormsShop(3);
        SiteMapper.Outcome outcome = SiteMapper.map(shop, URI.create("https://forms.example/home"), Credentials.none(), CLOCK, quiet());

        assertEquals("", outcome.note(), "the analysis goes on");
        assertEquals(List.of("Search", "Report", "Section", "Chart"), outcome.map().page("/new").orElseThrow().forms().stream().map(SiteMap.Form::name).toList(),
                "what was shown before is kept");
        assertEquals(List.of("/home: button \"Go\"", "/new: button \"Add a section\"", "/new: button \"Add a chart\"", "/new: button \"Add a note\"",
                "/new: button \"Add a section\"", "/new: button \"Add a section\"", "/new: button \"Preview\""), shop.presses,
                "the chart's way back and the section's each stopped at their first press; the page's own next button tried, the page opened again");
    }

    @Test
    void mapsThePagesByTheirLinksAndChangesNothingOnTheSite() throws Exception {
        FakeShop shop = new FakeShop();
        SiteMapper.Outcome outcome = SiteMapper.map(shop, URI.create("https://shop.example/"), LOGIN, CLOCK, quiet());
        SiteMap map = outcome.map();

        assertEquals(List.of("/", "/home", "/orders", "/profile", "/users/{{username}}", "/orders/item?…", "/orders/1", "/orders/2", "/orders/3",
                "/settings", "/reports", "/settings#/advanced", "/lunch", "/today"), map.keys(),
                "the pages the links' addresses give first, then what is clicked: the menu's link, the route of a page, three orders of five, the page a button named Menu led to");
        assertEquals(List.of(), map.page("/profile").orElseThrow().links(), "that page's links are not the profile's");
        assertEquals("", outcome.note());
        assertEquals("2026-12-09 10:00", map.analysedAt());
        SiteMap.Page home = map.page("/home").orElseThrow();
        assertEquals(List.of(new SiteMap.Link("Orders", "/orders"), new SiteMap.Link("Settings", "/settings"),
                new SiteMap.Link("Profile of {{username}}", "/profile"), new SiteMap.Link("My page", "/users/{{username}}"),
                new SiteMap.Link("Reports", "/reports")), home.links(),
                "a script's link clicked, the menu's too; the login scrubbed");
        assertEquals(List.of("button \"Add to cart\" ×2", "textbox \"Search\"", "button \"Export\""), home.controls(), "what the menu shows");
        assertEquals(List.of(new SiteMap.Link("Home", "/home"), new SiteMap.Link("Tea", "/orders/item?…"), new SiteMap.Link("Coffee", "/orders/item?…"),
                new SiteMap.Link("Order 1", "/orders/1"), new SiteMap.Link("Order 2", "/orders/2"), new SiteMap.Link("Order 3", "/orders/3"),
                new SiteMap.Link("Order 4", "/orders/4"), new SiteMap.Link("Order 5", "/orders/5")),
                map.page("/orders").orElseThrow().links(), "the orders not visited are named by their links; the page that is not there is not");
        SiteMap.Page signIn = map.page("/").orElseThrow();
        assertEquals(List.of(new SiteMap.Form("", List.of("textbox \"Username\" (required)", "textbox \"Password\" (password, required)"), "button \"Sign in\"")),
                signIn.forms());
        assertEquals(List.of(), signIn.controls(), "a form's fields and button are told with it");

        assertFalse(shop.visited.contains("/logout"), "never the way out");
        assertEquals(List.of("Settings", "Reports"), shop.clicked, "never the reset, nor an action: only the links to a page a script opens");
        assertEquals(List.of("Menu", "Menu", "Lunch menu"), shop.opened,
                "the menu opened on one page, and again to follow its link; never Delete account");
        assertTrue(shop.visited.contains("/users/alice.tester"), "a page under the user's name is mapped, the name told by its placeholder");
        assertTrue(map.complete());
        String written = SiteMapMarkdown.write(map);
        assertFalse(written.contains("alice.tester") || written.contains("s3cret"), written);
    }

    @Test
    void leavesOutAPageThatDoesNotOpenAndStopsWhenSeveralDoNot() throws Exception {
        for (int from : new int[] {2, 3}) {
            int[] visits = {0};
            FakeShop shop = new FakeShop() {
                @Override
                public PageOutline visit(URI url) {
                    visits[0]++;
                    if (from == 2 ? visits[0] == 2 : visits[0] >= 3) return failed();
                    return super.visit(url);
                }

                private PageOutline failed() { throw sneaky(new BrowserException("Timeout")); }
            };
            SiteMapper.Outcome outcome = SiteMapper.map(shop, URI.create("https://shop.example/"), LOGIN, CLOCK, quiet());
            if (from == 2) {
                assertEquals("Pages its links lead to were not read: /orders.", outcome.note(), "one page left out, the others mapped");
                assertFalse(outcome.map().complete(), "an address it does not know may be the page left out");
                assertTrue(!outcome.map().knows("/orders") && outcome.map().knows("/profile") && outcome.map().knows("/lunch"), outcome.map().keys().toString());
            } else {
                assertEquals("The site stopped answering: the pages found until then are mapped.", outcome.note());
                assertEquals(List.of("/", "/home", "/orders"), outcome.map().keys());
            }
        }
    }

    /** A page of the shop with those links and those buttons that open something, the others as they are. */
    private static FakeShop shopWhose(String page, List<OutlineLink> links, List<OutlineOpener> openers) {
        return new FakeShop() {
            @Override
            public PageOutline visit(URI url) { return changed(super.visit(url)); }

            @Override
            public PageOutline outline() { return changed(super.outline()); }

            private PageOutline changed(PageOutline read) {
                if (!loggedIn || !path.equals(page)) return read;
                return new PageOutline(read.url(), read.status(), read.title(), read.headings(), read.controls(), read.forms(), links, openers);
            }
        };
    }

    private static SiteMapper.Outcome mapped(Browser shop) throws Exception {
        return SiteMapper.map(shop, URI.create("https://shop.example/"), LOGIN, CLOCK, quiet());
    }

    @Test
    void isNotCompleteWhenItSawNothingBeyondThePageAfterTheLogin() throws Exception {
        SiteMapper.Outcome outcome = mapped(shopWhose("/home", List.of(), List.of()));
        assertEquals(List.of("/", "/home"), outcome.map().keys());
        assertFalse(outcome.map().complete(), "a page read before its scripts drew it shows no link");
        assertTrue(outcome.note().startsWith("No page was found beyond"), outcome.note());
        assertFalse(SiteMapper.stoppedAtTheLogin(outcome.note()), "the login went through");
    }

    @Test
    void aPageOfSettingsWithAPasswordFieldIsNotTheLoginPageAgain() throws Exception {
        for (boolean loginAgain : new boolean[] {false, true}) {
            FakeShop shop = new FakeShop() {
                @Override
                public boolean asksForLogin() { return super.asksForLogin() || path.equals("/orders"); }

                @Override
                public PageOutline visit(URI url) {
                    PageOutline read = super.visit(url);
                    if (!path.equals("/orders")) return read;
                    OutlineField password = new OutlineField("textbox \"Password\"", "password", true);
                    List<OutlineField> fields = loginAgain ? List.of(new OutlineField("textbox \"Username\"", "", true), password)
                            : List.of(new OutlineField("textbox \"Mail server\"", "", false), password);
                    return new PageOutline(read.url(), read.status(), read.title(), read.headings(), read.controls(),
                            List.of(new OutlineForm("", fields, "button \"Save\"")), read.links(), read.openers());
                }
            };
            SiteMapper.Outcome outcome = mapped(shop);
            assertEquals(loginAgain, outcome.note().startsWith("The site logged JTests out at /orders"), outcome.note());
            assertEquals(!loginAgain, outcome.map().knows("/orders/1"), "the pages behind it");
        }
    }

    @Test
    void theDaysOfACalendarAreOfOneFamily() {
        assertEquals("/calendar/#/#/#?…", PageKey.family("/calendar/2027/01/31?…"));
        assertEquals("/projects/3/tasks/#", PageKey.family("/projects/3/tasks/7"), "each project's own tasks");
        assertEquals("/orders/#", PageKey.family("/orders/12"));
        assertNull(PageKey.family("/calendar/2027/week"));
    }

    @Test
    void isNotCompleteWhenItLeftLinksOrMenusUntried() throws Exception {
        List<OutlineLink> scripted = new ArrayList<>(List.of(new OutlineLink(0, "Orders", "/orders", "https://shop.example/orders", true)));
        for (int i = 1; i <= LinkExplorer.MAX_CLICKS + 1; i++) scripted.add(new OutlineLink(i, "Tile " + i, "#", "https://shop.example/home#", true));
        assertFalse(mapped(shopWhose("/home", scripted, List.of())).map().complete(), "more links a script follows than are clicked");

        List<OutlineLink> links = List.of(new OutlineLink(0, "Orders", "/orders", "https://shop.example/orders", true));
        List<OutlineOpener> menus = new ArrayList<>();
        for (int i = 0; i < LinkExplorer.MAX_OPENERS; i++) menus.add(new OutlineOpener(i, "Menu " + i));
        assertTrue(mapped(shopWhose("/home", links, menus)).map().complete(), "each menu opened");
        menus.add(new OutlineOpener(menus.size(), "One more"));
        assertFalse(mapped(shopWhose("/home", links, menus)).map().complete(), "a menu left closed");
    }

    @SuppressWarnings("unchecked")
    private static <E extends Throwable> RuntimeException sneaky(Throwable thrown) throws E { throw (E) thrown; }

    @Test
    void neverFollowsAWayOutNorWhatUndoesSomething() {
        assertTrue(RiskyNames.risky("Log out", "#"));
        assertTrue(RiskyNames.risky("My account", "/account/logout"));
        assertTrue(RiskyNames.risky("Reset App State", "#"));
        assertTrue(RiskyNames.risky("Empty cart", "#"));
        assertTrue(RiskyNames.risky("Order 12", "/orders/12/delete"));
        assertTrue(RiskyNames.risky("Bahasa Indonesia", ""), "a site may keep its language for the account");
        assertTrue(RiskyNames.risky("Português do Brasil", ""));
        assertTrue(RiskyNames.risky("Français", ""));
        assertTrue(RiskyNames.risky("FR", "/home?lang=fr"));
        assertFalse(RiskyNames.risky("Language settings", "/settings/language"));
        assertFalse(RiskyNames.risky("Cart, empty", ""), "a cart that is empty is still the cart");
        assertFalse(RiskyNames.risky("Orders", "/orders"));
        assertFalse(RiskyNames.risky("Clearance sale", "/clearance"), "a word that starts like one is not one in the address");
    }

    @Test
    void pressesTheButtonsOfAFormThatShowMoreNeverThoseThatSendIt() {
        for (String shows : List.of("Next", "Continue", "Add a section", "Edit the delivery", "Ajouter une adresse", "Preview")) {
            assertTrue(RiskyNames.pressable(shows), shows);
        }
        for (String sends : List.of("Save", "Send", "Submit", "Publish", "Confirm the order", "Pay now", "Envoyer", "Valider", "Delete", "Log out", " ")) {
            assertFalse(RiskyNames.pressable(sends), sends);
        }
    }

    @Test
    void fillsAFormWithTheSameValuesByTypeAndNeverOneThatAsksForTheLogin() {
        java.time.LocalDate today = java.time.LocalDate.of(2026, 12, 15);
        OutlineForm order = new OutlineForm("Order", List.of(new OutlineField("textbox \"Name\"", "", true), new OutlineField("textbox \"Email\"", "email", true),
                new OutlineField("textbox \"Quantity\"", "number", false), new OutlineField("textbox \"Delivery\"", "date", false),
                new OutlineField("checkbox \"Gift\"", "", false), new OutlineField("combobox \"Size\"", "", true)), "button \"Next\"");
        assertEquals(List.of("Test", "test@example.com", "1", "2026-12-15", FormValues.CHOSEN, FormValues.CHOSEN), FormValues.of(order, today));
        assertTrue(FormValues.fillable(order));
        assertFalse(FormValues.fillable(new OutlineForm("", List.of(new OutlineField("textbox \"Password\"", "password", true)), "button \"Sign in\"")),
                "a form that asks for a password is never filled: the map never types the login");
        assertFalse(FormValues.fillable(new OutlineForm("", List.of(new OutlineField("textbox \"Invoice\"", "file", false)), "button \"Next\"")));
    }

    @Test
    void readsBackTheFormsAButtonShowedAndTheWritesStoppedAndThoseOfAnEarlierFile() {
        SiteMap.Form report = new SiteMap.Form("Report", List.of("textbox \"Title\" (required)"), "button \"Publish\"", "",
                List.of("button \"Preview\" → POST /reports/preview", "button \"Draft\" → PUT /reports/1"));
        SiteMap.Form section = new SiteMap.Form("Section", List.of("textbox \"Heading\""), "button \"Save\"", "button \"Add a section\"", List.of());
        SiteMap map = new SiteMap("https://shop.example", "2026-12-15 10:00", "", List.of(new SiteMap.Page("/reports/new", "New report", List.of(),
                List.of(), List.of(report, section), List.of(new SiteMap.Link("Choose a template", "/reports/templates", "button")), "", List.of(), false)), "");
        assertEquals(map, SiteMapMarkdown.read(SiteMapMarkdown.write(map)));

        SiteMap earlier = SiteMapMarkdown.read("# Site map — https://shop.example\n\n## Pages\n\n### /orders\n"
                + "- Form \"Order\": textbox \"Product\" (required) — sent by button \"Save\"\n");
        assertEquals(List.of(new SiteMap.Form("Order", List.of("textbox \"Product\" (required)"), "button \"Save\"")),
                earlier.page("/orders").orElseThrow().forms(), "a form as 1.4 wrote it");
    }

    @Test
    void keepsTheMenuALinkIsIn() {
        SiteMap.Link hidden = new SiteMap.Link("Profile", "/profile").inTheMenu("Account…");
        SiteMap map = new SiteMap("https://shop.example", "2026-12-26 10:00", "", List.of(new SiteMap.Page("/", "Shop", List.of(), List.of(),
                List.of(new SiteMap.Link("Orders", "/orders"), hidden))), "");
        List<SiteMap.Link> read = SiteMapMarkdown.read(SiteMapMarkdown.write(map)).page("/").orElseThrow().links();
        assertEquals(List.of("", "Account…"), read.stream().map(SiteMap.Link::menu).toList());
        assertEquals(new SiteMap.Link("Profile", "/profile"), hidden, "the same link, in view on another page");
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

    /** The shop, its first logins refused with 429, too many requests, and the seconds each then asks to wait. */
    private static final class LimitedShop extends FakeShop {
        private final int refusals, seconds;
        int logins;
        private int asked;

        LimitedShop(int refusals, int seconds) {
            this.refusals = refusals;
            this.seconds = seconds;
        }

        @Override
        public Login logIn(Credentials credentials) {
            if (++logins > refusals) return super.logIn(credentials);
            asked = seconds;
            return new Login(false, List.of(), "");
        }

        @Override
        public TooManyRequests tooManyRequests(boolean onceSettled) {
            TooManyRequests told = new TooManyRequests(false, asked);
            asked = 0;
            return told;
        }
    }

    @Test
    void aSiteThatTakesNoLoginForNowIsLeftAloneThenMappedWhole() throws Exception {
        LimitedShop shop = new LimitedShop(2, 100);
        List<Integer> waits = new ArrayList<>();
        Instant[] now = {CLOCK.instant()};
        Clock clock = new Clock() {
            @Override
            public ZoneOffset getZone() { return ZoneOffset.UTC; }

            @Override
            public Clock withZone(java.time.ZoneId zone) { return this; }

            @Override
            public Instant instant() { return now[0]; }
        };
        SiteMapper.Outcome outcome = SiteMapper.map(shop, URI.create("https://shop.example/"), LOGIN, clock, new SiteMapper.Progress() {
            @Override
            public void at(String key, int pagesFound) {}

            @Override
            public boolean stopAsked() { return false; }

            @Override
            public boolean leaveAlone(int seconds) {
                waits.add(seconds);
                now[0] = now[0].plusSeconds(seconds);
                return true;
            }
        });
        assertEquals(List.of(100, 100), waits);
        assertEquals(3, shop.logins);
        SiteMapper.Outcome unhindered = SiteMapper.map(new FakeShop(), URI.create("https://shop.example/"), LOGIN, CLOCK, quiet());
        assertEquals(unhindered.map().keys(), outcome.map().keys(), "the time waited is not taken from the map's");
        assertEquals(unhindered.note(), outcome.note());
    }

    @Test
    void anAnalysisStoppedOrGivenUpForWantOfALoginLeavesTheMapAsItWas(@TempDir Path folder) throws Exception {
        Workspace workspace = new Workspace(folder);
        LimitedShop[] shop = {new LimitedShop(9, 900)};
        SiteMaps maps = new SiteMaps(workspace, visible -> shop[0], () -> { throw new org.jtools.jtests.core.JTestsException("none"); }, CLOCK);
        Site site = new Site("shop", "Shop", "https://shop.example/");
        String before = SiteMapMarkdown.write(SiteMapper.map(new FakeShop(), URI.create("https://shop.example/"), LOGIN, CLOCK, quiet()).map());
        workspace.writeSiteMap("shop", before);

        maps.analyse(site, LOGIN);
        for (int i = 0; i < 200 && maps.analysis("shop").running(); i++) Thread.sleep(10);
        assertTrue(maps.lastNote("shop").contains("asks to wait 900 s"), maps.lastNote("shop"));
        assertFalse(maps.analysis("shop").needsLogin(), "the login given is not at fault");
        assertEquals(1, shop[0].logins);
        assertEquals(before, workspace.siteMap("shop"));

        shop[0] = new LimitedShop(9, 100);
        maps.analyse(site, LOGIN);
        for (int i = 0; i < 200 && maps.analysis("shop").waiting().isEmpty(); i++) Thread.sleep(10);
        assertTrue(maps.analysis("shop").waiting().english().contains("waiting 100 s"), maps.analysis("shop").toString());
        assertTrue(maps.analysis("shop").running());
        maps.stop("shop");
        for (int i = 0; i < 200 && maps.analysis("shop").running(); i++) Thread.sleep(10);
        assertFalse(maps.analysis("shop").running(), "stopped at once");
        assertTrue(maps.lastNote("shop").contains("waiting for the site to take logins again"), maps.lastNote("shop"));
        assertEquals(1, shop[0].logins);
        assertEquals(before, workspace.siteMap("shop"));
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
        assertEquals(14, map.pages().size());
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

        String section = org.jtools.jtests.core.prompt.SiteMapPrompt.section(map, "go to the repository page", "https://shop.example/home", true);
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
        String section = org.jtools.jtests.core.prompt.SiteMapPrompt.section(large, "open the products page", "https://shop.example/page3", true);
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
        assertEquals(14, maps.read("shop").pages().size(), "the pages found are kept");
    }

    @Test
    void keepsTheMapWhenTheModelDoesNotAnswerAsAsked() {
        List<SiteMap.Page> asked = List.of(new SiteMap.Page("/cart", "Shop", List.of(), List.of(), List.of()));
        assertNull(PageNamesPrompt.read("I cannot help with that.", asked, ORIGIN, LOGIN));
        assertNull(PageNamesPrompt.read("{not json}", asked, ORIGIN, LOGIN));
    }

    @Test
    void keysARouteOfThePageAndWritesAnIdAsDots() {
        assertEquals("/#/cart", PageKey.of(ORIGIN, "https://shop.example/#/cart"));
        assertEquals("/app#!/cart", PageKey.of(ORIGIN, "/app#!/cart/"));
        assertEquals("/", PageKey.of(ORIGIN, "/#/"), "the application's first route is its page");
        assertEquals("/app#/item?…", PageKey.of(ORIGIN, "/app#/item?id=3"));
        assertEquals("/orders/…", PageKey.of(ORIGIN, "/orders/8f14e45f-ceea-467a-9575-62f2d7fd8a6c"));
        assertEquals("/orders/…", PageKey.of(ORIGIN, "/orders/123456"));
        assertEquals("/u/…/settings", PageKey.of(ORIGIN, "/u/64f1a2b3c4d5e6f7a8b9c0d1/settings"));
        assertEquals("/orders/12", PageKey.of(ORIGIN, "/orders/12"), "a short number: a page of a family");
        assertEquals("/checkout/2", PageKey.of(ORIGIN, "/checkout/2"), "the steps of a form stay apart");
        assertEquals("/2026/12/winter-sale", PageKey.of(ORIGIN, "/2026/12/winter-sale"));
        assertEquals("/v2/docs", PageKey.of(ORIGIN, "/v2/docs"));
        assertEquals("/products/sauce-labs-backpack", PageKey.of(ORIGIN, "/products/sauce-labs-backpack"));

        SiteMap map = new SiteMap("https://shop.example", "2026-12-09 10:00", "", List.of(
                new SiteMap.Page("/orders/12", "Shop", List.of(), List.of(), List.of())), "");
        assertEquals("/orders/12", map.keyKnown("/orders/7"), "one of its family");
        assertFalse(map.knows("/orders"));
        assertFalse(map.knows("/orders/12/items"));
        assertEquals("/orders/… (reached by its link only)", org.jtools.jtests.core.prompt.SiteMapPrompt.shown("/orders/…"));
    }

    @Test
    void readsItsFormsAndWhatTestsFoundBack() {
        SiteMap map = new SiteMap("https://shop.example", "2026-12-09 10:00", "", List.of(
                new SiteMap.Page("/cart", "Shop", List.of("Your cart"), List.of(), List.of(), List.of(new SiteMap.Link("Home", "/home"),
                        new SiteMap.Link("Checkout", "/checkout", "button")), "", List.of(), false),
                new SiteMap.Page("/checkout", "Shop", List.of("Your information"), List.of("button \"Cancel\""),
                        List.of(new SiteMap.Form("Your information", List.of("textbox \"First Name\" (required)", "textbox \"Zip, or postal code\""),
                                "button \"Continue\"")), List.of(), "", List.of(), true),
                new SiteMap.Page("/home", "Shop", List.of(), List.of(), List.of())), "");
        String written = SiteMapMarkdown.write(map);
        assertTrue(written.contains("- Links: \"Home\" → /home; button \"Checkout\" → /checkout\n"), written);
        assertTrue(written.contains("- Form \"Your information\": textbox \"First Name\" (required), textbox \"Zip, or postal code\" — sent by button \"Continue\"\n"),
                written);
        assertTrue(written.contains("### /checkout\n- Found by a test, not by a link.\n"), written);
        assertEquals(map, SiteMapMarkdown.read(written));
    }

    @Test
    void addsThePagesATestReachesAndKeepsThemWhenTheSiteIsAnalysedAgain(@TempDir Path folder) throws Exception {
        Workspace workspace = new Workspace(folder);
        SiteMaps maps = new SiteMaps(workspace, visible -> new FakeShop(), () -> { throw new org.jtools.jtests.core.JTestsException("none"); }, CLOCK);
        Site site = new Site("shop", "Shop", "https://shop.example/");
        maps.analyse(site, LOGIN);
        for (int i = 0; i < 200 && maps.analysis("shop").running(); i++) Thread.sleep(10);
        assertTrue(maps.knows(site, "https://shop.example/orders/9"), "one of a family the analysis visited");
        assertFalse(maps.knows(site, "https://shop.example/checkout"));

        Browser.PageOutline checkout = new Browser.PageOutline("https://shop.example/checkout", 0, "Shop", List.of("Checkout of alice.tester"),
                List.of("button \"Pay\""), List.of(new Browser.OutlineLink(0, "Back to the orders", "/orders", "https://shop.example/orders", true),
                        new Browser.OutlineLink(1, "Somewhere unknown", "/unknown", "https://shop.example/unknown", true)));
        maps.learn(site, LOGIN, new SiteMaps.Stepped("https://shop.example/orders", "https://shop.example/checkout", "button \"Checkout\"", checkout));
        maps.learn(site, LOGIN, new SiteMaps.Stepped("https://shop.example/checkout", "https://shop.example/", "button \"Log out\"", null));
        maps.learn(site, LOGIN, new SiteMaps.Stepped("https://shop.example/orders", "https://shop.example/users/alice.tester", "link \"Me\"",
                new Browser.PageOutline("https://shop.example/users/alice.tester", 0, "Me", List.of(), List.of(), List.of())));
        maps.learn(site, LOGIN, new SiteMaps.Stepped("https://shop.example/orders", "https://other.example/", "link \"Elsewhere\"",
                new Browser.PageOutline("https://other.example/", 0, "Other", List.of(), List.of(), List.of())));

        SiteMap map = maps.read("shop");
        SiteMap.Page learnt = map.page("/checkout").orElseThrow();
        assertTrue(learnt.foundByATest());
        assertEquals(List.of("Checkout of {{username}}"), learnt.headings(), "scrubbed of the login");
        assertEquals(List.of(new SiteMap.Link("Back to the orders", "/orders")), learnt.links(), "its links to the pages the map knows");
        assertTrue(map.page("/orders").orElseThrow().links().contains(new SiteMap.Link("Checkout", "/checkout", "button")));
        assertFalse(map.page("/checkout").orElseThrow().links().stream().anyMatch(link -> link.name().equals("Log out")), "never a way out");
        assertTrue(map.knows("/users/{{username}}"));
        assertFalse(map.knows("/users/alice.tester") || workspace.siteMap("shop").contains("alice.tester"), "never the login itself");
        assertEquals(15, map.pages().size(), "nothing of another site");
        assertTrue(map.complete(), "a page a test found leaves the map as complete as it was");

        maps.analyse(site, LOGIN);
        for (int i = 0; i < 200 && maps.analysis("shop").running(); i++) Thread.sleep(10);
        SiteMap again = maps.read("shop");
        assertTrue(again.page("/checkout").orElseThrow().foundByATest(), "the analysis follows links only: what tests found is kept");
        assertTrue(again.page("/orders").orElseThrow().links().contains(new SiteMap.Link("Checkout", "/checkout", "button")));
        assertEquals(List.of(new SiteMap.Link("Orders", "/orders"), new SiteMap.Link("Checkout", "/checkout", "button")),
                again.route("/home", "/checkout", 4), "the way there: a link, then the button a test pressed");
    }

    @Test
    void tellsTheWayToThePageAStepNamesAndNothingOfThePageOpen() {
        List<SiteMap.Page> pages = List.of(
                new SiteMap.Page("/home", "Shop", List.of("Welcome"), List.of("button \"Open Menu\"", "button \"Sort\""), List.of(new SiteMap.Link("Cart", "/cart"), new SiteMap.Link("Gift cards", "/gifts"))),
                new SiteMap.Page("/cart", "Shop", List.of("Your cart"), List.of("button \"Open Menu\""), List.of(), List.of(new SiteMap.Link("Checkout", "/checkout", "button")),
                        "", List.of(), false),
                new SiteMap.Page("/checkout", "Shop", List.of("Your information"), List.of("button \"Open Menu\""),
                        List.of(new SiteMap.Form("", List.of("textbox \"First Name\""), "button \"Continue\"")), List.of(), "", List.of(), true));
        SiteMap map = new SiteMap("https://shop.example", "2026-12-09 10:00", "", pages, "");
        String section = org.jtools.jtests.core.prompt.SiteMapPrompt.section(map, "fill in your information", "https://shop.example/home", true);
        assertFalse(section.contains("Open Menu") || section.contains("Sort"), "the question shows the page open itself: " + section);
        assertTrue(section.contains("- /checkout — Shop — Your information — form: textbox \"First Name\" → button \"Continue\" "
                + "(from this page: the link \"Cart\", then button \"Checkout\")"), section);
        assertTrue(section.contains("The pages of the site (each one its links lead to; one behind a button or a form once a test reached it)"), section);
        String larger = org.jtools.jtests.core.prompt.SiteMapPrompt.section(map, "fill in your information", "https://shop.example/home", false);
        assertTrue(larger.contains("On most pages: button \"Open Menu\"\n") && larger.contains("This page: /home — Shop — Welcome — button \"Sort\"\n")
                && larger.contains("Its links: \"Cart\" → /cart; \"Gift cards\" → /gifts\n"), "a larger model makes use of it: " + larger);

        assertEquals(java.util.Map.of("/gifts", List.of("Gift cards")), map.unread());
        assertTrue(org.jtools.jtests.core.prompt.SiteMapPrompt.section(map, "Open the gift cards", "https://shop.example/cart", true).contains("- /gifts — Gift cards"),
                "a page the analysis saw a link to, and had no time to read");
        assertFalse(org.jtools.jtests.core.prompt.SiteMapPrompt.section(map, "Open the gift cards", "https://shop.example/cart", false).contains("- /gifts"),
                "a larger model is misled by it");
        assertEquals(map, SiteMapMarkdown.read(SiteMapMarkdown.write(map)), "the map's file keeps it");
    }

    @Test
    void tellsAFewOfTheDaysACalendarLinksTo() {
        List<SiteMap.Link> days = new ArrayList<>(List.of(new SiteMap.Link("Calendar", "/calendar")));
        for (int day = 1; day <= 31; day++) days.add(new SiteMap.Link("Day " + day, "/calendar/2027/01/" + day));
        SiteMap map = new SiteMap("https://shop.example", "2026-12-30 10:00", "", List.of(new SiteMap.Page("/", "Shop", List.of(), List.of(), days)), "");
        assertEquals(1 + SiteMap.UNREAD_PER_FAMILY, map.unread().size(), map.unread().toString());
        assertEquals(List.of("Calendar"), map.unread().get("/calendar"));
    }

    /** The shop, the pages at /home and /orders given these links. */
    private static FakeShop shopLinking(List<OutlineLink> home, List<OutlineLink> orders) {
        return new FakeShop() {
            @Override
            public PageOutline outline() { return with(super.outline()); }

            @Override
            public PageOutline visit(URI url) { return with(super.visit(url)); }

            private PageOutline with(PageOutline read) {
                List<OutlineLink> links = path.equals("/home") ? home : path.equals("/orders") ? orders : List.of();
                return new PageOutline(read.url(), read.status(), read.title(), read.headings(), read.controls(), read.forms(), links, List.of());
            }
        };
    }

    @Test
    void namesWhatAPageAloneLeadsToAndReadsCopiesLast() throws Exception {
        List<OutlineLink> menu = new ArrayList<>(List.of(new OutlineLink(0, "Orders", "/orders", "https://shop.example/orders", true)));
        for (int i = 1; i < LinkExplorer.MAX_LINKS; i++) menu.add(new OutlineLink(i, "Topic " + (char) ('A' + i), "/t" + (char) ('a' + i), "https://shop.example/t" + (char) ('a' + i), true));
        List<OutlineLink> orders = new ArrayList<>(menu);
        for (String own : List.of("/late", "/late?x=1", "/teams")) {
            orders.add(new OutlineLink(orders.size(), "Own " + own.replaceAll("\\W+", " ").strip(), own, "https://shop.example" + own, true));
        }
        SiteMap map = mapped(shopLinking(menu, orders)).map();
        assertTrue(map.page("/orders").orElseThrow().links().contains(new SiteMap.Link("Own teams", "/teams")), "the menu does not take its place");
        assertTrue(map.keys().indexOf("/teams") < map.keys().indexOf("/late?…") || !map.keys().contains("/late?…"), map.keys().toString());
    }

    @Test
    void tellsThePagesOfAKind() {
        assertEquals("/map", PageKey.kind("/map?…"));
        assertEquals("/notes/#", PageKey.kind("/notes/nFFUmwrpcc5tAH8YMf8hVw"));
        assertEquals("/calendar/2027/01", PageKey.kind("/calendar/2027/01?…"));
        assertEquals("/orders/#/lines", PageKey.kind("/orders/…/lines"));
        assertEquals("/settings/notifications-by-mail", PageKey.kind("/settings/notifications-by-mail"), "a name, however long");
    }

    private static SiteMapper.Progress quiet() {
        return new SiteMapper.Progress() {
            @Override
            public void at(String key, int pagesFound) {}

            @Override
            public boolean stopAsked() { return false; }

            @Override
            public boolean leaveAlone(int seconds) { return false; }
        };
    }

    @Test
    void knowsAPageThatTellsOfAnError() {
        for (String error : List.of("404", "Page not  found", "Page introuvable", "Service unavailable", "Erreur interne", "403 Forbidden")) assertTrue(ErrorPage.isSaidBy(error), error);
        for (String page : List.of("Orders", "Terrors of the deep", "Room 4040")) assertFalse(ErrorPage.isSaidBy(page), page);
    }
}
