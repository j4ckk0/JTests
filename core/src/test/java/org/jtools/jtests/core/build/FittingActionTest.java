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

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.util.List;

import org.jtools.jtests.core.port.Browser.ElementKind;
import org.jtools.jtests.core.sitemap.SiteMap;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.InvalidStepException;
import org.jtools.jtests.core.step.NextStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.StepParser;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.Test;

/** An action the element does not take is refused with what does fit it, before the browser fails on it. */
class FittingActionTest {

    private static final Target FOUR_OPEN = Target.role("link", "4 Open");
    private static final ElementKind LINK = new ElementKind("a", "", "", false);
    private static final ElementKind LIST = new ElementKind("select", "", "", false);
    private static final ElementKind TEXT = new ElementKind("input", "text", "", false);

    private static BuildSessionTest.FakeBrowser showing(ElementKind kind) {
        return new BuildSessionTest.FakeBrowser() {
            @Override
            public ElementKind kindOf(Target target) { return kind; }
        };
    }

    private static String refusal(StepAction action, ElementKind kind) {
        return assertThrows(InvalidStepException.class, () -> FittingAction.check(action, FOUR_OPEN, showing(kind), false)).getMessage();
    }

    @Test
    void saysWhatTheElementIsAndWhatFitsIt() {
        assertEquals("\"select\" does not fit link \"4 Open\", which is a link: it has no option to select. Answer \"click\" to press it, "
                + "or name the element that takes a value. If the request asks to verify something, answer expect_visible or expect_text.",
                refusal(StepAction.SELECT, LINK));
        assertEquals("\"select\" does not fit link \"4 Open\", which is a link: it has no option to select. The request asks to verify something: "
                + "answer expect_visible or expect_text.", assertThrows(InvalidStepException.class,
                () -> FittingAction.check(StepAction.SELECT, FOUR_OPEN, showing(LINK), true)).getMessage(), "no click offered for a check");
        assertTrue(refusal(StepAction.CLICK, LIST).contains("Answer \"select\""));
        assertTrue(refusal(StepAction.FILL, LIST).contains("Answer \"select\""));
        assertTrue(refusal(StepAction.SELECT, TEXT).contains("Answer \"fill\""));
        assertTrue(refusal(StepAction.UNTICK, new ElementKind("input", "radio", "", false)).contains("ticking another one"));
        assertTrue(refusal(StepAction.SELECT, new ElementKind("li", "", "option", false)).contains("Answer \"click\""), "a list drawn by the page");
    }

    @Test
    void leavesTheOthersToTheBrowser() {
        assertDoesNotThrow(() -> FittingAction.check(StepAction.CLICK, FOUR_OPEN, showing(TEXT), false), "a click in a field opens its calendar");
        assertDoesNotThrow(() -> FittingAction.check(StepAction.SELECT, FOUR_OPEN, showing(ElementKind.UNKNOWN), false));
        assertDoesNotThrow(() -> FittingAction.check(StepAction.EXPECT_VISIBLE, FOUR_OPEN, showing(LIST), false), "a check fits anything");
    }

    private static StepAction typing(String answer, String request, ElementKind kind) throws Exception {
        NextStep next = StepParser.parse(answer, URI.create("https://app.example"));
        return ((NextStep.Proposed) FittingAction.typing(next, StepParser.valueIn(answer), request, showing(kind))).step().action();
    }

    @Test
    void typesTheValueOfAClickOnATextField() throws Exception {
        String click = "{\"action\":\"click\",\"target\":{\"by\":\"css\",\"text\":\"#telephone\"},\"value\":\"6085550000\",\"caption\":\"Change it\"}";
        assertEquals(StepAction.FILL, typing(click, "Change the phone number to 6085550000", TEXT));
        assertEquals(StepAction.CLICK, typing(click, "Change the phone number to 60855500001", TEXT), "a value the request does not give");
        assertEquals(StepAction.CLICK, typing(click, "Clique sur le téléphone 6085550000", TEXT), "a click asked");
        assertEquals(StepAction.CLICK, typing(click, "Change the phone number to 6085550000", LINK));
        assertEquals(StepAction.CLICK, typing(click.replace("6085550000", ""), "Open the phone number", TEXT));
        assertEquals(StepAction.FILL, typing(click, "Tape 6085550000 dans le téléphone", TEXT), "in French, to type");
    }

    @Test
    void refusesTheElementFoundByItsRoleToo() {
        // the text finds two elements, the name the snapshot gives the link finds it alone: that link is no list either
        NextStep byText = new NextStep.Proposed(new BrowserStep(StepAction.SELECT, Target.of(Target.Kind.TEXT, "4 Open"), "Open", "Filter"));
        BuildSessionTest.FakeBrowser twoTexts = new BuildSessionTest.FakeBrowser() {
            @Override
            public int count(Target target) { return target.kind() == Target.Kind.TEXT ? 2 : 1; }

            @Override
            public ElementKind kindOf(Target target) { return LINK; }
        };
        InvalidStepException refused = assertThrows(InvalidStepException.class, () -> new AnswerCheck(twoTexts, false, false, 1, SiteMap.NONE, "", "Filter")
                .checked(byText, "- link \"4 Open\"", List.of(), "https://app.example/home"));
        assertTrue(refused.getMessage().contains("link \"4 Open\", which is a link"), refused.getMessage());
    }
}
