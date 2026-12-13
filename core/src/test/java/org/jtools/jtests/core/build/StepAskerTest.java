package org.jtools.jtests.core.build;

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

import org.jtools.jtests.core.step.BrowserStep;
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
                StepAsker.unnamed(new BrowserStep(StepAction.CLICK, Target.of(Target.Kind.CSS, "#product"), null, "Log out"), "log out", ELEMENTS));
        assertEquals("button \"Save\"",
                StepAsker.unnamed(new BrowserStep(StepAction.CLICK, Target.role("button", "Save"), null, "Open"), "open my profile", ELEMENTS));
    }

    @Test
    void saysNothingOfAnElementThatHasSomeOfThem() {
        assertEquals("", StepAsker.unnamed(new BrowserStep(StepAction.CLICK, Target.role("button", "Save"), null, "Save"),
                "enregistre la commande", ELEMENTS), "the words tests use most, in French too");
        assertEquals("", StepAsker.unnamed(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, "input[name=\"q\"]"), "tea", "Search"),
                "search for tea", ELEMENTS), "a CSS selector read by the name the page gives its element");
        assertEquals("", StepAsker.unnamed(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#product"), "Tea", "Type"),
                "type Tea as the product", ELEMENTS));
        assertEquals("", StepAsker.unnamed(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, "input[name='q']"), "tea", "Search"),
                "search for tea", ELEMENTS), "a selector found in the list whatever its quotes");
        assertEquals("", StepAsker.unnamed(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#email"), "bob@example.com", "Type"),
                "saisis bob@example.com comme e-mail", ELEMENTS), "e-mail is the Email");
        assertEquals("", StepAsker.unnamed(new BrowserStep(StepAction.CLICK, Target.role("link", "Reports"), null, "Open"),
                "ouvre les rapports", ELEMENTS), "rapports are the Reports");
    }

    @Test
    void saysNothingWhenThereIsNothingToCompare() {
        assertEquals("", StepAsker.unnamed(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.LABEL, "Name"), "Alice", "Type"),
                "type Alice", ELEMENTS), "the words asked are the value");
        assertEquals("", StepAsker.unnamed(new BrowserStep(StepAction.NAVIGATE, null, "https://app.example/home", "Home"), "go home", ELEMENTS),
                "a navigation names no element");
    }
}
