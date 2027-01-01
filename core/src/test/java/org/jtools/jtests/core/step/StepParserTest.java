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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.util.List;

import org.junit.jupiter.api.Test;

class StepParserTest {

    private static final URI ORIGIN = URI.create("https://app.example:8443");

    private static NextStep parse(String answer) throws InvalidStepException {
        return StepParser.parse(answer, ORIGIN);
    }

    @Test
    void takesAFieldEmptiedFromAPlanNeverFromAModel() throws Exception {
        String emptied = "{\"action\":\"fill\",\"target\":{\"by\":\"label\",\"name\":\"Reference\"},\"value\":\"\",\"caption\":\"Empty the reference\"}";
        assertThrows(InvalidStepException.class, () -> parse(emptied), "a model's fill types something");
        BrowserStep stored = StepParser.stored((java.util.Map<?, ?>) org.jtools.framework.support.Json.parse(emptied), ORIGIN);
        assertEquals(StepAction.FILL, stored.action());
        assertEquals("", stored.value(), "a variant of a test empties the field");
        assertThrows(InvalidStepException.class, () -> StepParser.stored((java.util.Map<?, ?>) org.jtools.framework.support.Json.parse(
                "{\"action\":\"select\",\"target\":{\"by\":\"label\",\"name\":\"Payee\"},\"value\":\"\",\"caption\":\"Choose nothing\"}"), ORIGIN),
                "only a fill may be empty");
    }

    @Test
    void readsAStepFromTheJsonInTheAnswer() throws Exception {
        NextStep next = parse("Sure!\n```json\n{\"action\":\"click\",\"target\":{\"by\":\"role\",\"role\":\"button\",\"name\":\"Save\"},\"caption\":\"Save it\"}\n```");
        BrowserStep step = assertInstanceOf(NextStep.Proposed.class, next).step();
        assertEquals(StepAction.CLICK, step.action());
        assertEquals(Target.role("button", "Save"), step.target());
        assertEquals("Save it", step.caption());
    }

    @Test
    void readsTheFirstJsonObjectOfAnAnswerAndLeavesWhatFollows() throws Exception {
        String step = "{\"action\":\"click\",\"target\":{\"by\":\"role\",\"role\":\"button\",\"name\":\"Save {now}\"},\"caption\":\"Save \\\"it\\\" }\"}";
        for (String answer : List.of(step + "}", step + "\n{\"action\":\"done\"}", step + " I hope it helps {smile}")) {
            BrowserStep read = ((NextStep.Proposed) parse(answer)).step();
            assertEquals(Target.role("button", "Save {now}"), read.target(), answer);
            assertEquals("Save \"it\" }", read.caption(), answer);
        }
        assertEquals(-1, StepParser.endOfObject("{\"a\":{\"b\":1}", 0), "never closed");
        assertThrows(InvalidStepException.class, () -> parse("{\"action\":\"click\", }"), "a malformed object is still refused");
    }

    private static String navigate(String address) {
        return "{\"action\":\"navigate\",\"value\":\"" + address + "\",\"caption\":\"Go\"}";
    }

    @Test
    void takesAnAddressUnderTheUsersName() throws Exception {
        BrowserStep step = ((NextStep.Proposed) parse(navigate("/{{username}}/garden-planner/settings?by={{username}}"))).step();
        assertEquals("https://app.example:8443/{{username}}/garden-planner/settings?by={{username}}", step.value(), "the browser fills it in");
        assertEquals(step, StepParser.stored((java.util.Map<?, ?>) org.jtools.framework.support.Json.parse(navigate(step.value())), ORIGIN),
                "read back from a plan");
        for (String elsewhere : List.of("https://{{username}}.example/x", "//{{username}}/x", "https://{{username}}@app.example:8443/x",
                "https://app.example:{{username}}/x", "{{username}}://app.example:8443/x", "/{{password}}/x", "/{{user}}/x")) {
            assertThrows(InvalidStepException.class, () -> parse(navigate(elsewhere)), elsewhere);
        }
    }

    @Test
    void readsTheEndOfTheGuide() throws Exception {
        assertEquals(new NextStep.Finished("All done"), parse("{\"action\":\"done\",\"summary\":\"All done\"}"));
    }

    @Test
    void keepsTheCredentialPlaceholdersInAValue() throws Exception {
        BrowserStep step = ((NextStep.Proposed) parse(
                "{\"action\":\"fill\",\"target\":{\"by\":\"label\",\"text\":\"Login\"},\"value\":\"{{username}}\",\"caption\":\"c\"}")).step();
        assertEquals(BrowserStep.USERNAME, step.value());
    }

    @Test
    void resolvesARelativeUrlOnTheApplicationsOrigin() throws Exception {
        BrowserStep step = ((NextStep.Proposed) parse("{\"action\":\"navigate\",\"value\":\"/orders?id=3\",\"caption\":\"c\"}")).step();
        assertEquals("https://app.example:8443/orders?id=3", step.value());
    }

    @Test
    void readsANavigateToALinkAsAClickOnIt() throws Exception {
        BrowserStep step = ((NextStep.Proposed) parse(
                "{\"action\":\"navigate\",\"target\":{\"by\":\"role\",\"role\":\"link\",\"name\":\"Orders\"},\"caption\":\"c\"}")).step();
        assertEquals(StepAction.CLICK, step.action());
        assertEquals(Target.role("link", "Orders"), step.target());
    }

    @Test
    void readsAnExpectTextWithoutItsTextAsTheElementShown() throws Exception {
        NextStep.Proposed shown = (NextStep.Proposed) StepParser.parse(
                "{\"action\":\"expect_text\",\"target\":{\"by\":\"label\",\"text\":\"Product\"},\"caption\":\"The form is shown\"}", ORIGIN);
        assertEquals(new BrowserStep(StepAction.EXPECT_VISIBLE, Target.of(Target.Kind.LABEL, "Product"), null, "The form is shown"), shown.step());
        NextStep.Proposed empty = (NextStep.Proposed) StepParser.parse(
                "{\"action\":\"expect_text\",\"target\":{\"by\":\"label\",\"text\":\"Product\"},\"value\":\"\",\"caption\":\"Shown\"}", ORIGIN);
        assertEquals(StepAction.EXPECT_VISIBLE, empty.step().action(), "an empty text, as well");
    }

    @Test
    void readsANavigateWhoseUrlIsWrittenAsItsTarget() throws Exception {
        BrowserStep step = ((NextStep.Proposed) parse(
                "{\"action\":\"navigate\",\"target\":{\"by\":\"url\",\"value\":\"/orders\"},\"caption\":\"c\"}")).step();
        assertEquals(StepAction.NAVIGATE, step.action());
        assertEquals("https://app.example:8443/orders", step.value());
    }

    @Test
    void readsASelectorAsTheListOfElementsShowsIt() throws Exception {
        for (String target : List.of("{\"by\": \"css\", \"css\": \"#add-to-cart\"}", "{\"css\": \"#add-to-cart\"}",
                "{\"by\": \"css\", \"text\": \"css=#add-to-cart (of \\\"Sauce Labs Backpack\\\")\"}")) {
            NextStep.Proposed step = (NextStep.Proposed) StepParser.parse(
                    "{\"action\": \"click\", \"target\": " + target + ", \"caption\": \"Add it\"}", ORIGIN);
            assertEquals(Target.of(Target.Kind.CSS, "#add-to-cart"), step.step().target(), target);
        }
    }

    @Test
    void readsARoleWrittenAsBy() throws Exception {
        BrowserStep step = ((NextStep.Proposed) parse(
                "{\"action\":\"click\",\"target\":{\"by\":\"link\",\"name\":\"Orders\"},\"caption\":\"c\"}")).step();
        assertEquals(Target.role("link", "Orders"), step.target());
        step = ((NextStep.Proposed) parse("{\"action\":\"click\",\"target\":{\"role\":\"button\",\"name\":\"Save\"},\"caption\":\"c\"}")).step();
        assertEquals(Target.role("button", "Save"), step.target());
    }

    @Test
    void refusesWhatIsNotAStep() {
        assertRefused("no json here", "no JSON object");
        assertRefused("{\"action\":\"execute\",\"caption\":\"c\"}", "not an action");
        assertRefused("{\"action\":\"click\",\"caption\":\"c\"}", "needs a \"target\"");
        assertRefused("{\"action\":\"click\",\"target\":{\"by\":\"role\",\"role\":\"spaceship\",\"name\":\"x\"},\"caption\":\"c\"}", "not an ARIA role");
        assertRefused("{\"action\":\"click\",\"target\":{\"by\":\"xpath\",\"text\":\"//a\"},\"caption\":\"c\"}", "\"by\" is one of");
        assertRefused("{\"action\":\"click\",\"target\":{\"by\":\"text\",\"text\":\"Go\"}}", "no \"caption\"");
        assertRefused("{\"action\":\"fill\",\"target\":{\"by\":\"label\",\"text\":\"Name\"},\"caption\":\"c\"}", "needs a \"value\"");
        assertRefused("{\"action\":\"press\",\"target\":{\"by\":\"label\",\"text\":\"Name\"},\"value\":\"rm -rf\",\"caption\":\"c\"}", "not a key");
        assertRefused("{\"action\":\"navigate\",\"value\":\"https://evil.example/\",\"caption\":\"c\"}", "is elsewhere");
        assertRefused("{\"action\":\"navigate\",\"value\":\"http://app.example:8443/\",\"caption\":\"c\"}", "is elsewhere");
        assertRefused("{\"action\":\"navigate\",\"value\":\"javascript:alert(1)\",\"caption\":\"c\"}", "elsewhere");
    }

    private static void assertRefused(String answer, String why) {
        InvalidStepException refused = assertThrows(InvalidStepException.class, () -> parse(answer), answer);
        assertTrue(refused.getMessage().contains(why), refused.getMessage());
    }

    @Test
    void readsTheQuotesASmallModelLeavesBareInAString() throws Exception {
        URI site = URI.create("https://app.example");
        String item = "{\"action\": \"click\", \"target\": {\"by\": \"button\", \"text\": \"Add\" (of \"Banana Juice (1000ml)\")}, \"caption\": \"Add it\", \"value\": \"\"}";
        assertEquals("Add (of 'Banana Juice (1000ml)')", ((NextStep.Proposed) StepParser.parse(item, site)).step().target().text());
        String attribute = "{\"action\": \"click\", \"target\": {\"by\": \"css\", \"text\": \"input[name=\"q\"]\"}, \"caption\": \"Click it\"}";
        assertEquals("input[name='q']", ((NextStep.Proposed) StepParser.parse(attribute, site)).step().target().text());
        assertThrows(InvalidStepException.class, () -> StepParser.parse("{\"action\": \"click\" \"target\": 1}", site), "any other is still refused");
    }
}
