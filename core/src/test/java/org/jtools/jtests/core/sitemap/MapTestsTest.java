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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.jtools.jtests.core.sitemap.MapTests.Follow;
import org.jtools.jtests.core.sitemap.MapTests.Suggestion;
import org.junit.jupiter.api.Test;

/** The tests a site's map suggests: their moves, what they check, and what is never suggested. */
class MapTestsTest {

    private static SiteMap.Page page(String key, String heading, List<SiteMap.Form> forms, SiteMap.Link... links) {
        return new SiteMap.Page(key, "Shop", heading.isEmpty() ? List.of() : List.of(heading), List.of(), forms, List.of(links), "", List.of(), false);
    }

    private static SiteMap.Form form(String sentBy, String... fields) { return new SiteMap.Form("", List.of(fields), sentBy); }

    private static List<Suggestion> of(SiteMap.Page... pages) {
        return MapTests.of(new SiteMap("https://shop.example", "2026-12-26 10:00", "", List.of(pages), ""));
    }

    @Test
    void opensEachPageByTheShortestWay() {
        List<Suggestion> tests = of(page("/", "Welcome", List.of(), new SiteMap.Link("Products", "/products"), new SiteMap.Link("Log out", "/bye"), new SiteMap.Link("ERROR", "/oups")),
                page("/products", "Our products", List.of(), new SiteMap.Link("Leeks", "/leeks")), page("/leeks", "Leeks", List.of()),
                page("/bye", "Bye", List.of()), page("/oups", "Oups", List.of()));
        assertEquals(List.of("Click the link \"Products\" and check that the page shows the heading \"Our products\"",
                "Click the link \"Products\"; click the link \"Leeks\" and check that the page shows the heading \"Leeks\""), tests.stream().map(Suggestion::request).toList());
    }

    @Test
    void fillsAFormAndLeavesARequiredFieldEmpty() {
        SiteMap.Form form = form("button \"Add Owner\"", "textbox \"Name\" (required)", "textbox \"Telephone\"", "checkbox \"News\"").withWriteStopped("button \"Add Owner\" → POST /owners");
        List<Suggestion> tests = of(page("/", "Owners", List.of(form)));
        assertEquals(List.of("FORM writes: Type \"Test-Name-{{run}}\" in the field \"Name\"; type \"0600000000\" in the field \"Telephone\"; "
                        + "click the button \"Add Owner\" and check that the page shows \"Test-Name-{{run}}\"",
                "REQUIRED: Type \"0600000000\" in the field \"Telephone\"; click the button \"Add Owner\" and check that "
                        + "the page still shows the field \"Name\""),
                tests.stream().map(one -> one.kind() + (one.writes() ? " writes" : "") + ": " + one.request()).toList());
        assertEquals(List.of("Add Owner", "Add Owner without Name"), tests.stream().map(Suggestion::title).toList());
    }

    @Test
    void makesTheFirstChoiceOfEachGroupOfRadioButtons() {
        SiteMap.Form form = form("button \"Create\"", "textbox \"Name\"", "radio \"Small\"", "radio \"Large\"", "checkbox \"News\"", "radio \"Yes\"", "radio \"No\"",
                "textbox \"Note\"", "radio \"Yes\"", "radio \"Later\"");
        assertEquals(List.of("tick \"Small\"", "tick \"No\"", "tick \"Later\""), of(page("/", "Jobs", List.of(form))).getFirst().moves().stream()
                .map(MapTests.Move::said).filter(said -> said.startsWith("tick")).toList(), "two are called Yes: neither is found by its name");
    }

    @Test
    void aSearchChecksThePageItLeadsTo() {
        List<Suggestion> tests = of(page("/", "Find", List.of(form("button \"Search\"", "textbox \"Name\"")), new SiteMap.Link("Search", "/results?…", "button")),
                page("/results?…", "Results", List.of(form("button \"Search\"", "textbox \"Name\""))));
        assertEquals(List.of("Type \"Test-Name\" in the field \"Name\"; click the button \"Search\" and check that the page shows the heading \"Results\""), tests.stream().map(Suggestion::request).toList());
        assertEquals(false, tests.getFirst().writes());
    }

    @Test
    void neverACheckThatHeldBeforeTheClick() {
        SiteMap.Page next = new SiteMap.Page("/vets?…", "Shop", List.of("Vets"), List.of("button \"First\""), List.of());
        SiteMap.Page same = page("/vets?…", "Vets", List.of());
        SiteMap.Page vets = page("/", "Vets", List.of(), new SiteMap.Link("Next", "/vets?…"));
        assertTrue(of(page("/", "Find Owners", List.of(), new SiteMap.Link("Add", "/new")), page("/new", "Owner", List.of())).isEmpty(), "in the heading before");
        assertTrue(of(vets, same).isEmpty());
        assertEquals("Click the link \"Next\" and check that the page shows the button \"First\"", of(vets, next).getFirst().request());
    }

    @Test
    void holdsWhatElseTellsThePageBestFirst() {
        SiteMap.Page news = new SiteMap.Page("/news", "News", List.of("Welcome", "Help", "Latest"), List.of("button \"Older\" ×2", "button \"Newer\"", "button \"Buy\""), List.of());
        SiteMap.Page first = new SiteMap.Page("/", "Shop", List.of("Welcome"), List.of("button \"Buy\""), List.of(), List.of(new SiteMap.Link("News", "/news"), new SiteMap.Link("Help", "/help")), "", List.of(), false);
        Follow follow = (Follow) of(first, news, page("/help", "Help", List.of())).getFirst().moves().getLast();
        assertEquals("the page shows the heading \"Latest\"", follow.shown().said(), "a heading of its own");
        assertEquals(List.of("the page shows the heading \"Help\"", "the page's title is \"News\"", "the page shows the button \"Older\"", "the page shows the button \"Newer\""),
                follow.others().stream().map(MapTests.Shown::said).toList(), "nothing the page before shows");
    }

    /** What the test of the page at that address, of that title, checks: another page's title is "Orders - Shop". */
    private static String checked(String key, String title, List<String> headings, String... controls) {
        SiteMap.Page first = new SiteMap.Page("/", "Home", List.of("Welcome"), List.of(), List.of(), List.of(new SiteMap.Link("There", key), new SiteMap.Link("Orders", "/all")), "", List.of(), false);
        SiteMap.Page there = new SiteMap.Page(key, title, headings, List.of(controls), List.of());
        SiteMap.Page orders = new SiteMap.Page("/all", "Orders - Shop", List.of("Orders"), List.of(), List.of());
        return of(first, there, orders).getFirst().request().replaceFirst(".* and check that ", "");
    }

    @Test
    void checksWhatLastsBeforeWhatMayChange() {
        List<String> passing = List.of("Monday 27 July", "Good evening, {{username}}");
        assertEquals("the page shows the heading \"This week\"", checked("/week", "Week", List.of("Monday 27 July", "This week")));
        assertEquals("the page's title is \"Week\"", checked("/week", "Week", passing));
        assertEquals("the page shows the button \"Next\"", checked("/week", "27 July", passing, "button \"3 new\"", "button \"Next\""));
        assertEquals("the page shows the heading \"Monday 27 July\"", checked("/week", "27 July", passing), "nothing else tells it");
        assertEquals("the page shows the button \"Next\"", checked("/week", "Shop", List.of(), "button \"Next\""), "the site's name, as while it loads");
        assertEquals("the page's title is \"Shop\"", checked("/week", "Shop", List.of()));
    }

    @Test
    void checksATitleThatOneOtherPageHasWithMore() {
        SiteMap.Page first = new SiteMap.Page("/", "Home - Shop", List.of("Welcome"), List.of(), List.of(), List.of(new SiteMap.Link("Orders", "/orders"), new SiteMap.Link("Old", "/old")), "", List.of(), false);
        assertEquals("the page's title is \"Orders - Shop\"", of(first, new SiteMap.Page("/orders", "Orders - Shop", List.of(), List.of("button \"Next\""), List.of()),
                new SiteMap.Page("/old", "Old Orders - Shop", List.of("Old"), List.of(), List.of()), page("/help", "Help", List.of())).getFirst().request().replaceFirst(".* and check that ", ""));
    }

    @Test
    void keepsTheNumberAndTheNameThatAreThePagesOwn() {
        assertEquals("the page shows the heading \"Order 42\"", checked("/orders/42", "An order", List.of("Order 42")));
        assertEquals("the page's title is \"An order\"", checked("/orders/42", "An order", List.of("Order 42 of 50")));
        assertEquals("the page shows the heading \"Order 123456\"", checked("/orders/…", "An order", List.of("Order 123456")));
        assertEquals("the page's title is \"An order\"", checked("/order?…", "An order", List.of("Order 123456")), "a query may hold anything");
        assertEquals("the page shows the heading \"{{username}}\"", checked("/users/{{username}}", "A user", List.of("{{username}}")));
        assertEquals("the page shows the heading \"OAuth2 keys\"", checked("/keys", "Keys", List.of("OAuth2 keys")));
    }

    @Test
    void startsOnThePageBehindTheLogin() {
        SiteMap.Page login = new SiteMap.Page("/login", "Shop", List.of("Sign in"), List.of("textbox \"Password\""), List.of());
        List<Suggestion> tests = of(login, page("/", "Welcome", List.of(), new SiteMap.Link("Orders", "/orders")), page("/orders", "Your orders", List.of()));
        assertEquals("/", tests.getFirst().start());
    }

    @Test
    void neverAPasswordNorADeletion() {
        assertTrue(of(page("/", "Home", List.of(form("button \"Delete account\"", "textbox \"Name\"")), new SiteMap.Link("Password", "/password")),
                page("/password", "Password", List.of(form("button \"Save\"", "textbox \"New\" (password)")))).isEmpty());
        assertTrue(MapTests.of(SiteMap.NONE).isEmpty());
        assertTrue(of(page("/", "Issue", List.of(form("button \"Close Issue\"", "textbox \"Comment\"")))).isEmpty(), "it would close the issue");
        assertTrue(of(page("/", "Contact", List.of(form("button \"Send\"", "textbox \"Comment\"", "textbox \"CAPTCHA code\"")))).isEmpty(), "only a person can");
        assertTrue(of(page("/", "Items", List.of(form("button \"Search\"", "textbox \"Name\"")))).isEmpty(), "nothing tells what it finds");
    }

    @Test
    void aLinkInAMenuIsReachedThroughIt() {
        SiteMap.Link hidden = new SiteMap.Link("Profile", "/profile").inTheMenu("Account…");
        List<Suggestion> tests = of(page("/", "Welcome", List.of(), new SiteMap.Link("Orders", "/orders")),
                page("/orders", "Orders", List.of(), hidden, new SiteMap.Link("Order 1", "/orders/1"), new SiteMap.Link("Order 2", "/orders/2")),
                page("/profile", "Your profile", List.of()), page("/orders/1", "First order", List.of()), page("/orders/2", "Second order", List.of()));
        assertEquals(List.of("Open Orders", "Open Profile", "Open Order 1"), tests.stream().map(Suggestion::title).toList(), "one order of the two");
        assertEquals("Account…", ((Follow) tests.get(1).moves().getLast()).menu());
        assertEquals("/", tests.get(1).start());
    }
}
