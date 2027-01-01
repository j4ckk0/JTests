package org.jtools.jtests.core.build;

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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;

import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.port.Browser.PageSnapshot;
import org.jtools.jtests.core.sitemap.SiteMap;
import org.jtools.jtests.core.step.NextStep;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.InvalidStepException;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.Test;

/** The doubt said beside a click or a fill whose element has none of the words asked: the trial's wrong steps. */
class StepAskerTest {

    private static final String ELEMENTS = """
            textbox "Product" css=#product
            button "Save" css=form button
            textbox "Search" css=input[name="q"]
            textbox "Email" css=#email
            link "Reports" css=#reports""";

    @Test
    void namesTheElementThatHasNoneOfTheWordsAsked() {
        assertEquals("css \"#product\" (textbox \"Product\")",
                WordsOnThePage.unnamed(new BrowserStep(StepAction.CLICK, Target.of(Target.Kind.CSS, "#product"), null, "Log out"), "log out", ELEMENTS));
        assertEquals("button \"Save\"",
                WordsOnThePage.unnamed(new BrowserStep(StepAction.CLICK, Target.role("button", "Save"), null, "Open"), "open my profile", ELEMENTS));
    }

    @Test
    void saysNothingOfAnElementThatHasSomeOfThem() {
        assertEquals("", WordsOnThePage.unnamed(new BrowserStep(StepAction.CLICK, Target.role("button", "Save"), null, "Save"),
                "enregistre la commande", ELEMENTS), "the words tests use most, in French too");
        assertEquals("", WordsOnThePage.unnamed(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, "input[name=\"q\"]"), "tea", "Search"),
                "search for tea", ELEMENTS), "a CSS selector read by the name the page gives its element");
        assertEquals("", WordsOnThePage.unnamed(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#product"), "Tea", "Type"),
                "type Tea as the product", ELEMENTS));
        assertEquals("", WordsOnThePage.unnamed(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, "input[name='q']"), "tea", "Search"),
                "search for tea", ELEMENTS), "a selector found in the list whatever its quotes");
        assertEquals("", WordsOnThePage.unnamed(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#email"), "bob@example.com", "Type"),
                "saisis bob@example.com comme e-mail", ELEMENTS), "e-mail is the Email");
        assertEquals("", WordsOnThePage.unnamed(new BrowserStep(StepAction.CLICK, Target.role("link", "Reports"), null, "Open"),
                "ouvre les rapports", ELEMENTS), "rapports are the Reports");
    }

    @Test
    void saysNothingWhenThereIsNothingToCompare() {
        assertEquals("", WordsOnThePage.unnamed(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.LABEL, "Name"), "Alice", "Type"),
                "type Alice", ELEMENTS), "the words asked are the value");
        assertEquals("", WordsOnThePage.unnamed(new BrowserStep(StepAction.NAVIGATE, null, "https://app.example/home", "Home"), "go home", ELEMENTS),
                "a navigation names no element");
    }

    /** A page whose cart button is labelled "Cart, empty", found by that label, and by its role only while it has content. */
    private static BuildSessionTest.FakeBrowser cart(boolean empty) {
        return new BuildSessionTest.FakeBrowser() {
            @Override
            public int count(Target target) {
                String label = empty ? "Cart, empty" : "Cart, 1 items";
                if (target.kind() == Target.Kind.CSS) return target.text().equals("[aria-label=\"" + label + "\"]") ? 1 : 0;
                // Playwright finds an empty element by its role no longer: it is hidden for ARIA
                return target.kind() == Target.Kind.ROLE && !empty && target.text().equals(label) ? 1 : 0;
            }
        };
    }

    @Test
    void checksAnElementsOwnNameAsItsLabelTheOnlyWayItHoldsWhileTheCartSaysSo() throws Exception {
        BrowserStep ownName = new BrowserStep(StepAction.EXPECT_TEXT, Target.role("button", "Cart, empty"), "cart,  EMPTY", "The cart is empty");
        BrowserStep labelled = AnswerCheck.byItsLabel(ownName, cart(true));
        assertEquals(new BrowserStep(StepAction.EXPECT_VISIBLE, Target.of(Target.Kind.CSS, "[aria-label=\"Cart, empty\"]"), null, "The cart is empty"),
                labelled, "its text is none: its label says the state");
        BrowserStep shown = new BrowserStep(StepAction.EXPECT_VISIBLE, Target.role("button", "Cart, empty"), null, "The cart is empty");
        assertEquals(labelled, AnswerCheck.byItsLabel(shown, cart(true)), "hidden by its role while empty: found by its label");
        assertNull(AnswerCheck.byItsLabel(ownName, cart(false)), "the cart says another state: the check stays, and fails as it should");
        BrowserStep text = new BrowserStep(StepAction.EXPECT_TEXT, Target.role("button", "Cart, 1 items"), "1", "One item");
        assertNull(AnswerCheck.byItsLabel(text, cart(false)), "a text the element shows is checked as it is");
    }

    @Test
    void readsAPageAsTheSameWhenOnlyItsFiguresMove() {
        PageSnapshot page = new PageSnapshot("https://app.example/add", "Add (3)", "- img \"9 checks\"\n- button \"Save\"", "- button \"Save\"");
        assertTrue(StepAsker.differOnlyInFigures(page, new PageSnapshot("https://app.example/add", "Add (4)", "- img \"10 checks\"\n- button \"Save\"", "- button \"Save\"")));
        assertTrue(StepAsker.differOnlyInFigures(page, new PageSnapshot("https://app.example/add", "Add (3)", "- img \"87.5 checks\"\n- button \"Save\"", "- button \"Save\"")));
        assertFalse(StepAsker.differOnlyInFigures(page, new PageSnapshot("https://app.example/add", "Add (3)", "- img \"9 checks\"\n- button \"Saved\"", "- button \"Save\"")));
        assertFalse(StepAsker.differOnlyInFigures(page, new PageSnapshot("https://app.example/add/2", "Add (3)", page.ariaTree(), page.elements())), "another page");
    }

    @Test
    void tellsAnAddressThatLeavesTheBrowserWhereItIs() {
        assertTrue(PageAddresses.samePage("https://shop.example/inventory.html", "https://shop.example/inventory.html/"));
        assertFalse(PageAddresses.samePage("https://shop.example/help#/hours", "https://shop.example/help"), "a fragment may be a route of the page");
        assertTrue(PageAddresses.samePage("/inventory.html", "https://shop.example/inventory.html"), "a path, on the page's origin");
        assertFalse(PageAddresses.samePage("/cart.html", "https://shop.example/inventory.html"));
        assertTrue(PageAddresses.samePage("https://git.example/{{username}}/box", "https://git.example/{{username}}/box/"), "as both are told, scrubbed");
        assertTrue(PageAddresses.namesThePage("open the garden planner", "https://git.example/{{username}}/garden-planner"));
        assertTrue(PageAddresses.namesThePage("go back to the inventory page", "https://shop.example/inventory.html"));
        assertFalse(PageAddresses.namesThePage("go to the lamp page", "https://shop.example/inventory.html"), "nothing of the lamp in it");
        assertFalse(PageAddresses.namesThePage("add the Sauce Labs Backpack", "https://www.saucedemo.com/inventory.html"), "the host is not read");
        assertFalse(PageAddresses.namesThePage("open the page again", "https://shop.example/pages/open.html"), "words that name no page");
    }

    @Test
    void refusesACssSelectorTheBrowserCannotReadAsTheModelsMistake() {
        BuildSessionTest.FakeBrowser unreadable = new BuildSessionTest.FakeBrowser() {
            @Override
            public int count(Target target) throws BrowserException {
                if (target.kind() == Target.Kind.CSS) throw new BrowserException("The browser: Unexpected token \"items\" while parsing css selector");
                return 1;
            }
        };
        BrowserStep step = new BrowserStep(StepAction.EXPECT_VISIBLE, Target.of(Target.Kind.CSS, "Cart, 1 items"), null, "The cart counts 1");
        InvalidStepException refused = assertThrows(InvalidStepException.class, () -> AnswerCheck.counted(step.target(), unreadable));
        assertTrue(refused.getMessage().contains("is no CSS selector the browser can read"), refused.getMessage());
        BuildSessionTest.FakeBrowser closed = new BuildSessionTest.FakeBrowser() {
            @Override
            public int count(Target target) throws BrowserException { throw new BrowserException("The browser is closed: connect again."); }
        };
        assertThrows(BrowserException.class, () -> AnswerCheck.counted(step.target(), closed), "no fault of the model's");
    }

    private static NextStep onTheBasket(NextStep step, String request) throws Exception {
        return new AnswerCheck(null, false, false, 1, SiteMap.NONE, "https://shop.example/", request)
                .checked(step, "", List.of(), "https://shop.example/basket");
    }

    @Test
    void refusesANavigateToThePageTheBrowserIsOnUnlessTheRequestAsksItReloaded() throws Exception {
        NextStep stay = new NextStep.Proposed(new BrowserStep(StepAction.NAVIGATE, null, "https://shop.example/basket", "Open the basket"));
        assertThrows(InvalidStepException.class, () -> onTheBasket(stay, "Add the tea and check the badge"));
        for (String asked : List.of("Reload the page and check the basket still holds the tea", "Rechargez la page et vérifiez le panier",
                "actualiser la page", "Refresh it")) {
            assertEquals(stay, onTheBasket(stay, asked), asked);
        }
    }

    @Test
    void seesAStepThatLeadsToThePageOpen() {
        String tree = """
                - link "Settings":
                  - /url: /settings
                - link "Users":
                  - /url: /settings/users
                - link "Help":
                  - /url: "#help"
                - button "Settings menu"
                """;
        String here = "https://app.example/settings";
        assertTrue(SecondLook.leadsHere(new BrowserStep(StepAction.NAVIGATE, null, here + "/", "Go"), tree, here));
        assertTrue(SecondLook.leadsHere(new BrowserStep(StepAction.CLICK, Target.role("link", "Settings"), null, "Go"), tree, here));
        assertTrue(SecondLook.leadsHere(new BrowserStep(StepAction.CLICK, Target.of(Target.Kind.TEXT, "Settings"), null, "Go"), tree, here));
        assertFalse(SecondLook.leadsHere(new BrowserStep(StepAction.CLICK, Target.role("link", "Users"), null, "Go"), tree, here));
        assertFalse(SecondLook.leadsHere(new BrowserStep(StepAction.CLICK, Target.role("link", "Help"), null, "Go"), tree, here), "a place on the page");
        assertFalse(SecondLook.leadsHere(new BrowserStep(StepAction.CLICK, Target.role("button", "Settings menu"), null, "Open"), tree, here), "a button acts");
        assertFalse(SecondLook.leadsHere(new BrowserStep(StepAction.EXPECT_VISIBLE, Target.role("link", "Settings"), null, "Check"), tree, here), "a check");
    }

    @Test
    void seesAnAddressThePersonWrote() {
        assertTrue(PageAddresses.writtenIn("Go to https://app.example/admin/jobs", "https://app.example/admin/jobs"));
        assertTrue(PageAddresses.writtenIn("open /admin/jobs/ please", "https://app.example/admin/jobs"), "its path alone");
        assertTrue(PageAddresses.writtenIn("Va sur /admin/jobs.", "https://app.example/admin/jobs/"));
        assertFalse(PageAddresses.writtenIn("open /admin/jobs/12", "https://app.example/admin/jobs"), "another page");
        assertFalse(PageAddresses.writtenIn("open the jobs", "https://app.example/jobs"), "a word, no address");
        assertFalse(PageAddresses.writtenIn("open / now", "https://app.example/"), "the front page is known already");
    }
}
