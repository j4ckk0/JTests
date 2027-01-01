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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.port.Browser.PageSnapshot;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.Test;

/** What is said of a step that can be shown and is likely not the one asked for, and what is not. */
class SecondLookTest {

    private static final String HERE = "https://app.example/monitors/add";
    private static final String TREE = """
            - link "Add a monitor":
              - /url: /monitors/add
            """;
    private static final String ELEMENTS = """
            - link "Add a monitor"
            - link "Dashboards"
            - link "Seedlings"
            - textbox "Search the dashboards"
            - tab "Dashboards" css=#tab
            - button "Tags: More" css=#more
            - button "#travel, 1 notes"
            - combobox "Type" css=#type
            - textbox "Interval" css=#interval
            - textbox "URL" css=#url
            """;
    /** A page whose list "Type" has the options HTTP, DNS and IPv6, and whose fields take text. */
    private static final Browser BROWSER = new BuildSessionTest.FakeBrowser() {
        @Override
        public FieldLimits limits(Target target) throws BrowserException {
            if (!target.text().equals("#type")) throw new BrowserException("no such list");
            return new FieldLimits("combobox", "", false, "", "", "", -1, -1, "", List.of("HTTP(s)", "DNS", "IPv6"), false);
        }

        @Override
        public ElementKind kindOf(Target target) {
            return target.text().equals("#interval") || target.text().equals("#url") ? new ElementKind("input", "text", "", false) : new ElementKind("button", "", "", false);
        }
    };

    private static String at(StepAction action, Target target, String value, String request) throws BrowserException {
        return SecondLook.at(new BrowserStep(action, target, value, "Do it"), request, request, false, false, new PageSnapshot(HERE, "Add", TREE, ELEMENTS), "https://app.example/", BROWSER, text -> text);
    }

    private static Target css(String selector) { return Target.of(Target.Kind.CSS, selector); }

    @Test
    void tellsTheElementsThatHaveTheRequestsWords() throws Exception {
        assertTrue(at(StepAction.CLICK, css("#more"), null, "Only show me the notes about travel").contains("button \"#travel, 1 notes\""));
        assertEquals("link \"Seedlings\"", WordsOnThePage.elements("Show me the seedlings dashboard", List.of(), ELEMENTS).getFirst(),
                "the word one element has, before the one many have");
        assertEquals("", at(StepAction.CLICK, css("#more"), null, "Log out"), "nothing on the page has them");
        assertEquals("", at(StepAction.CLICK, Target.role("link", "Seedlings"), null, "Show me the seedlings dashboard"), "it has one");
        assertEquals("", at(StepAction.CLICK, Target.role("link", "Modifier"), null, "Je veux modifier les seedlings"), "a verb is a link's name too");
        assertEquals(List.of(), WordsOnThePage.elements("the notes", List.of(), "- link \"Note 1\"\n".repeat(6)), "six have the word: it tells none apart");
    }

    @Test
    void takesTheStepsOfARequestThatHaveNoneOfItsWordsByRight() throws Exception {
        String request = "Order the seedlings";
        BrowserStep save = new BrowserStep(StepAction.CLICK, Target.role("button", "Save"), null, "Save");
        PageSnapshot page = new PageSnapshot(HERE, "Add", TREE, ELEMENTS);
        assertEquals("", SecondLook.at(save, request, request, true, false, page, "https://app.example/", BROWSER, text -> text), "a later step of it");
        assertFalse(SecondLook.at(save, request, request, false, false, page, "https://app.example/", BROWSER, text -> text).isEmpty(), "its first one");
        assertEquals("", at(StepAction.FILL, css("#url"), "Seedlings", "Order the seedlings"), "it types what is asked");
    }

    @Test
    void tellsTheOptionTheRequestNames() throws Exception {
        String told = at(StepAction.FILL, css("#url"), "https://example.com", "Make it a DNS check");
        assertTrue(told.contains("combobox \"Type\" css=#type has the option \"DNS\""), told);
        assertTrue(at(StepAction.NAVIGATE, null, "https://app.example/status", "Make it a DNS check").contains("has the option \"DNS\""));
        String here = at(StepAction.CLICK, Target.role("link", "Add a monitor"), null, "Use only IPv6 for this monitor");
        assertTrue(here.contains("on that page already") && here.contains("has the option \"IPv6\"") && !here.contains("DNS"), here);
        assertEquals("", at(StepAction.NAVIGATE, null, "https://app.example/seedlings", "Show me the seedlings"), "the address names it");
        assertEquals("", at(StepAction.NAVIGATE, null, "https://app.example/x/12", "Show me the seedlings"), "a page gone to is no element of this one");
    }

    @Test
    void tellsASmallModelThatLeavesThePageTheFieldAValueIsFor() throws Exception {
        String request = "Set the interval to 120 seconds";
        BrowserStep left = new BrowserStep(StepAction.NAVIGATE, null, "https://app.example/60", "Go there");
        PageSnapshot page = new PageSnapshot(HERE, "Add", TREE, ELEMENTS);
        assertTrue(SecondLook.at(left, request, request, false, true, page, "https://app.example/", BROWSER, text -> text).contains("textbox \"Interval\""));
        assertEquals("", SecondLook.at(left, request, request, false, false, page, "https://app.example/", BROWSER, text -> text), "a larger one is believed");
        String none = "Show me the interval";
        assertEquals("", SecondLook.at(left, none, none, false, true, page, "https://app.example/", BROWSER, text -> text), "no value is given");
    }

    @Test
    void asksToTypeWhereAFieldIsClicked() throws Exception {
        assertTrue(at(StepAction.CLICK, css("#interval"), null, "Have it checked every 120 seconds").contains("answer \"fill\" on it"));
        assertEquals("", at(StepAction.CLICK, css("#interval"), null, "Click the interval field, then type 120"), "a click asked for");
        assertFalse(at(StepAction.CLICK, css("#interval"), null, "Go to the interval").contains("fill"), "nothing to type");
    }

    @Test
    void looksAgainAtACheckOfSomethingElse() throws Exception {
        assertTrue(at(StepAction.EXPECT_VISIBLE, Target.of(Target.Kind.TEXT, "Groups of users"), null, "Check the seedlings are listed").contains("link \"Seedlings\""));
        assertEquals("", at(StepAction.EXPECT_VISIBLE, Target.of(Target.Kind.TEXT, "Seedlings"), null, "Check the seedlings are listed"));
    }

    @Test
    void takesTheLoginOutOfTheOptionsItTells() {
        Browser assigning = new BuildSessionTest.FakeBrowser() {
            @Override
            public FieldLimits limits(Target target) {
                return new FieldLimits("combobox", "", false, "", "", "", -1, -1, "", List.of("Alice Martin (alice)", "Bob"), false);
            }
        };
        assertEquals(List.of("combobox \"Type\" css=#type has the option \"Alice Martin ({{username}})\""),
                WordsOnThePage.options("Assign it to Martin", ELEMENTS, assigning, text -> text.replace("alice", "{{username}}")));
    }
}
