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
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;

import org.junit.jupiter.api.Test;

/** The lines the browser lists a page's elements in, read once for all. */
class PageElementTest {

    private static final String ELEMENTS = """
            - link "HOME"

            - button "Add to cart" css=#add (of "Bike "City" light")
            - button "Say "hi" \\ bye"
            - textbox "" css=input[name="q"]
            - textbox "Address" css=#address-line""";

    @Test
    void readsEachPartOfALineAndKeepsItsNumber() {
        List<PageElement> read = PageElement.read(ELEMENTS);
        assertEquals(5, read.size());
        assertNull(read.getFirst().css());
        assertNull(read.getFirst().item());
        assertEquals(new PageElement(3, "button", "Add to cart", "#add", "Bike \"City\" light", "button \"Add to cart\" css=#add (of \"Bike \"City\" light\")"), read.get(1),
                "numbered by its line: a blank one counts");
        assertEquals("Say \"hi\" \\ bye", read.get(2).name());
        assertEquals("", read.get(3).name());
        assertEquals(List.of(), PageElement.read(""));
    }

    @Test
    void saysWhatTheListCallsASelector() {
        assertEquals("textbox \"\"", PageElement.called("input[name='q']", ELEMENTS), "quotes alike");
        assertEquals("textbox \"Address\"", PageElement.called("#address", ELEMENTS), "cut short");
        assertEquals("button \"Add to cart\"", PageElement.called("#add", "- link \"Address\" css=#address\n" + ELEMENTS), "the whole one before one begun so");
        assertEquals("", PageElement.called("#gone", ELEMENTS));
    }
}
