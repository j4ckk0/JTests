package org.jtools.jtests.core.prompt;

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
}
