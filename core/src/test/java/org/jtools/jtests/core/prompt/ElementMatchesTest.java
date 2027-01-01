package org.jtools.jtests.core.prompt;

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

import java.util.List;

import org.junit.jupiter.api.Test;

/** The elements a request names, put first for the model. */
class ElementMatchesTest {

    private static final String SHOP = """
            - button "Open Menu" css=#react-burger-menu-btn
            - button "Cart, empty" css=a[data-test="shopping-cart-link"]
            - button "View details for Sauce Labs Backpack" css=#item_4_title_link (of "Sauce Labs Backpack")
            - button "Add to cart" css=#add-to-cart-sauce-labs-backpack (of "Sauce Labs Backpack")
            - button "Add to cart" css=#add-to-cart-sauce-labs-bike-light (of "Sauce Labs Bike Light")
            - link "Facebook" css=a[data-test="social-facebook"]""";

    @Test
    void putsTheElementOfTheItemAskedForFirst() {
        List<String> best = ElementMatches.best("1. login; 2. add the backpack to the cart", SHOP);
        assertEquals("- button \"Add to cart\" css=#add-to-cart-sauce-labs-backpack (of \"Sauce Labs Backpack\")", best.getFirst());
        assertEquals(4, best.size(), "the menu and Facebook share no word with the request");
    }

    @Test
    void readsNoWordInASelector() {
        assertEquals(List.of(), ElementMatches.best("open the burger", "- button \"Menu\" css=#burger"));
    }

    private static final String CONTACT = """
            - textbox "Email" css=#email
            - textbox "Message" css=#message
            - button "Send" css=button[type="submit"]""";

    @Test
    void putsTheElementTheVerbNamesFirst() {
        assertEquals("- button \"Send\" css=button[type=\"submit\"]", ElementMatches.best("send the message", CONTACT).getFirst());
    }

    @Test
    void readsAFrenchWordAsItsEnglishOne() {
        assertEquals(List.of("- button \"Send\" css=button[type=\"submit\"]", "- textbox \"Message\" css=#message"),
                ElementMatches.best("envoie le message", CONTACT));
        assertEquals("- link \"Opening hours\" css=#hours", ElementMatches.best("affiche les horaires d'ouverture",
                "- link \"FAQ\" css=#faq\n- link \"Opening hours\" css=#hours").getFirst());
    }

    @Test
    void takesNoVerbOfGoingForAName() {
        assertEquals("- link \"Reports\" css=#reports", ElementMatches.best("open the reports",
                "- link \"Opening hours\" css=#hours\n- link \"Reports\" css=#reports").getFirst());
    }
}
