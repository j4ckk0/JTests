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
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.net.URI;

import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.InvalidStepException;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.StepParser;
import org.jtools.jtests.core.step.Target;
import org.jtools.jtests.core.step.ValueReplacement;
import org.junit.jupiter.api.Test;

/** The check JTests writes itself for a step on a field: which steps have one, what it says, and who may write it. */
class FieldCheckTest {

    private static final Target FIELD = Target.of(Target.Kind.LABEL, "Product");

    private static BrowserStep of(StepAction action, String value, String type, String request) throws Exception {
        Browser browser = new BuildSessionTest.FakeBrowser() {
            @Override
            public ElementKind kindOf(Target target) { return new ElementKind("input", type, "", false); }
        };
        return FieldCheck.of(new BrowserStep(action, FIELD, value, "Do it"), browser, request);
    }

    @Test
    void checksWhatTheStepPutInTheField() throws Exception {
        assertEquals(new BrowserStep(StepAction.EXPECT_VALUE, FIELD, "Tea", "Check the field holds “Tea”."), of(StepAction.FILL, "Tea", "text", "Name it Tea"));
        assertEquals(new BrowserStep(StepAction.EXPECT_SELECTED, FIELD, "Tea", "Vérifier que « Tea » est choisi."), of(StepAction.SELECT, "Tea", "", "Choisis Tea dans la liste"));
        assertEquals(StepAction.EXPECT_TICKED, of(StepAction.TICK, null, "checkbox", "Tick it").action());
        assertEquals(StepAction.EXPECT_UNTICKED, of(StepAction.UNTICK, null, "checkbox", "Untick it").action());
        BrowserStep whole = of(StepAction.FILL, "a".repeat(400), "text", "Write it");
        assertEquals(400, whole.value().length(), "checked whole, though its caption is short");
        assertEquals(true, whole.caption().length() < StepParser.MAX_CAPTION);
    }

    @Test
    void checksNeitherALoginNorAStepThatFillsNothing() throws Exception {
        assertNull(of(StepAction.FILL, "{{password}}", "text", "Type it"));
        assertNull(of(StepAction.FILL, "{{username}}", "text", "Type it"));
        assertNull(of(StepAction.FILL, "secret", "password", "Type it"));
        assertNull(of(StepAction.CLICK, null, "", "Click it"));
        assertNull(of(StepAction.PRESS, "Enter", "", "Press it"));
    }

    @Test
    void isJTestsOwnToWriteNeverAModels() throws Exception {
        URI site = URI.create("https://app.example");
        String check = "{\"action\":\"expect_value\",\"target\":{\"by\":\"label\",\"text\":\"Product\"},\"value\":\"Tea\",\"caption\":\"Held\"}";
        String refused = assertThrows(InvalidStepException.class, () -> StepParser.parse(check, site)).getMessage();
        assertEquals(1, refused.split("expect_value", -1).length - 1, "said as answered, never offered: " + refused);
        assertEquals(StepAction.EXPECT_VALUE, StepParser.stored(StepParser.jsonObjectIn(check), site).action(), "read back from a plan");
    }

    @Test
    void followsAValueReplacedThroughoutTheTestButNeverItsFieldsName() {
        BrowserStep check = new BrowserStep(StepAction.EXPECT_VALUE, Target.of(Target.Kind.LABEL, "Tea"), "Tea", "Check the field holds “Tea”.");
        BrowserStep now = ValueReplacement.replaced(check, "Tea", "Coffee");
        assertEquals("Coffee", now.value());
        assertEquals(check.target(), now.target(), "the step that fills it finds the field by that label still");
    }
}
