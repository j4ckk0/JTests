package org.jtools.jtests.core.step;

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

class ValueReplacementTest {

    @Test
    void replacesAValueAsWholeWordsNeverInsideAStandInForTheLoginAndInTheChecksText() throws Exception {
        assertEquals("10 items", ValueReplacement.words("10 items", "1", "2"), "not the 1 of 10");
        assertEquals("Hello Bob, Bob!", ValueReplacement.words("Hello Alice, Alice!", "Alice", "Bob"));
        assertEquals("{{username}} x", ValueReplacement.words("{{username}} user", "user", "x"), "the stand-in left whole");
        assertEquals("Cost: $5", ValueReplacement.words("Cost: $4", "$4", "$5"), "a value that is no word");
        URI origin = URI.create("https://shop.example");
        BrowserStep saved = ((NextStep.Proposed) StepParser.parse(
                "{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"Order saved: Tea\"},\"value\":\"Tea\",\"caption\":\"Tea is saved\"}",
                origin)).step();
        BrowserStep coffee = ValueReplacement.replaced(saved, "Tea", "Coffee");
        assertEquals("Order saved: Coffee", coffee.target().text(), "the check's text on the page follows the value");
        assertEquals("Coffee", coffee.value());
        assertEquals("Coffee is saved", coffee.caption());
        BrowserStep click = ((NextStep.Proposed) StepParser.parse(
                "{\"action\":\"click\",\"target\":{\"by\":\"text\",\"text\":\"Tea\"},\"caption\":\"Open the tea\"}", origin)).step();
        assertEquals("Tea", ValueReplacement.replaced(click, "Tea", "Coffee").target().text(), "what an action clicks is left as it was");
    }

    private static String typedInstead(String held, String from, String to) {
        return ValueReplacement.replaced(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#d"), held, "Type " + held + "."), from, to).value();
    }

    @Test
    void takesADateInFiguresForTheOneItsFieldHolds() {
        assertEquals("2027-04-21", typedInstead("2027-04-14", "14/04/2027", "21/04/2027"));
        assertEquals("2021-06-05", typedInstead("2021-04-03", "03/04/2021", "05/06/2021"), "the day first, as the date replaced was");
        assertEquals("2021-05-06", typedInstead("2021-03-04", "03/04/2021", "05/06/2021"), "the month first, as the date replaced was");
        assertEquals("2027-04-21T08:30", typedInstead("2027-04-14T08:30", "14/04/2027", "21/04/2027"));
        assertEquals("05/06/2021", typedInstead("2021-04-04", "04/04/2021", "05/06/2021"), "either way: left as it is said, to be asked");
        assertEquals("tomorrow", typedInstead("2027-04-14", "14/04/2027", "tomorrow"), "no date: the field tells");
        assertEquals("2027-04-14", typedInstead("2027-04-14", "15/04/2027", "21/04/2027"), "another date");
        assertEquals("Type 2027-04-21.", ValueReplacement.replaced(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#d"), "2027-04-14",
                "Type 2027-04-14."), "14/04/2027", "21/04/2027").caption());
    }

    @Test
    void replacesAWordWhateverItsCaseInTheCaseTheTextGivesIt() {
        assertEquals("Blue Fleece jacket", ValueReplacement.words("Blue Backpack", "backpack", "fleece jacket"));
        assertEquals("add the fleece jacket", ValueReplacement.words("add the backpack", "backpack", "fleece jacket"), "as typed where the text is");
        assertEquals("add the fleece jacket", ValueReplacement.words("add the backpack", "Backpack", "Fleece jacket"), "the text's lower case taken on");
        assertEquals("FLEECE JACKET", ValueReplacement.words("BACKPACK", "backpack", "fleece jacket"));
        assertEquals("Bob and bob@example.com", ValueReplacement.words("Alice and alice@example.com", "Alice", "Bob"), "an address in lower case stays so");
        assertEquals("backpacks", ValueReplacement.words("backpacks", "backpack", "x"), "whole words only");
    }
}
