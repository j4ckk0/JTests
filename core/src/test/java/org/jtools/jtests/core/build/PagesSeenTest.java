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

import java.net.URI;

import org.junit.jupiter.api.Test;

/** Where a navigation landed: a page of its own, another address's page, a page not found. */
class PagesSeenTest {

    private static final String HOME = "- heading \"Welcome\" [level=1]\n- link \"Orders\"\n- link \"Help\"";
    private static final String HELP = "- heading \"Help\" [level=1]\n- link \"FAQ\"";
    private static final String FIRST = "https://shop.example/home";

    private static PagesSeen seen() {
        PagesSeen seen = new PagesSeen(URI.create("https://shop.example"));
        seen.saw("https://shop.example/home", HOME);
        seen.saw("https://shop.example/help", HELP);
        return seen;
    }

    @Test
    void saysAnAddressShowsAnotherOnesPage() {
        assertEquals("/contact-us, which shows the same page as /home", seen().landing("https://shop.example/contact-us", "Home", HOME, FIRST).english());
        assertEquals("/help#/contact, which shows the same page as /help", seen().landing("https://shop.example/help#/contact", "Help", HELP, FIRST).english(),
                "a route made up on a page of routes");
    }

    @Test
    void saysAPageWasNotFound() {
        assertEquals("/menu, which shows a page not found", seen().landing("https://shop.example/menu", "404 Not Found", "- heading \"Oops\"", FIRST).english());
        assertEquals("/menu, which shows a page not found", seen().landing("https://shop.example/menu", "Shop", "- heading \"Page introuvable\" [level=1]", FIRST).english());
    }

    @Test
    void saysAnAddressShowsABlankPage() {
        assertEquals("/inventory, which shows a blank page", seen().landing("https://shop.example/inventory", "Shop", "", FIRST).english(),
                "an address the site does not have, shown as nothing under the site's title");
        assertEquals("/inventory, qui affiche une page blanche",
                seen().landing("https://shop.example/inventory", "Shop", "", FIRST).in(java.util.Locale.FRENCH));
    }

    @Test
    void saysNothingOfAPageOfItsOwn() {
        PagesSeen seen = seen();
        assertEquals("", seen.landing("https://shop.example/orders", "Orders", "- heading \"Orders\" [level=1]", FIRST).english());
        assertEquals("", seen.landing("https://shop.example/help#/faq", "Help", HELP + "\n- heading \"Questions\" [level=2]", FIRST).english());
        assertEquals("", seen.landing("https://shop.example/help", "Help", HELP, FIRST).english(), "the page seen before, at its own address");
        assertEquals("", seen.landing("https://shop.example/", "Home", HOME, FIRST).english(), "the site's root, which shows its home");
        assertEquals("", seen.landing("https://shop.example/welcome", "Home", HOME, "https://shop.example/welcome").english(), "the test's first page");
        assertEquals("", seen.landing("https://shop.example/orders/4041", "Order 4041", "- heading \"Order 4041\"", FIRST).english(), "404 only as a word");
    }
}
