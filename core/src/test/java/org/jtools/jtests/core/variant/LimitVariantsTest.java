package org.jtools.jtests.core.variant;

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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.util.List;
import java.util.Map;

import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.port.Browser.FieldLimits;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.StepJson;
import org.jtools.jtests.core.step.StepParser;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.Test;

class LimitVariantsTest {

    private static final URI SITE = URI.create("https://bank.example/");
    private static final BrowserStep CHECK = new BrowserStep(StepAction.EXPECT_TEXT, Target.of(Target.Kind.TEXT, "Check your transfer"),
            "Check your transfer", "Check your transfer");

    /** A bank's transfer, logged in (steps 1 and 2), then: 3 choose the payee, 4 type the amount, 5 type the reference, 6 continue. */
    private static TestPlan transfer() {
        List<BrowserStep> login = List.of(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.LABEL, "Username"), "{{username}}", "Type your username"));
        return new TestPlan("TransferTest", "make a transfer", SITE, null, login, false, null, List.of(
                PlanStep.of(new BrowserStep(StepAction.SELECT, Target.of(Target.Kind.LABEL, "Payee"), "Flat 4B rent", "Choose the payee")),
                PlanStep.of(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.LABEL, "Amount"), "250", "Type the amount")),
                PlanStep.of(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.LABEL, "Reference"), "March rent", "Type the reference")),
                new PlanStep(new BrowserStep(StepAction.CLICK, Target.role("button", "Continue"), null, "Continue"), CHECK)));
    }

    private static final Map<Integer, FieldLimits> LIMITS = Map.of(
            3, new FieldLimits("combobox", "", true, "", "", "", -1, -1, "", List.of("Flat 4B rent", "Water"), false),
            4, new FieldLimits("spinbutton", "number", true, "1", "5000", "0.01", -1, -1, "", List.of(), false),
            5, new FieldLimits("textbox", "", true, "", "", "", -1, 18, "", List.of(), false));

    @Test
    void aFieldsOwnCheckLooksForTheValueTheVariantTypes() {
        BrowserStep type = new BrowserStep(StepAction.FILL, Target.of(Target.Kind.LABEL, "Amount"), "250", "Type the amount");
        BrowserStep held = new BrowserStep(StepAction.EXPECT_VALUE, type.target(), "250", "Check the field holds “250”.");
        TestPlan base = new TestPlan("PayTest", "pay", SITE, null, List.of(), false, null, List.of(new PlanStep(type, held)));
        assertEquals("5000", LimitVariants.withValue(base, 0, "5000", "PayTestMax").steps().getFirst().expected().value());
        assertEquals(null, LimitVariants.withValue(base, 0, "", "PayTestEmpty").steps().getFirst().expected(), "an emptied field holds nothing to check");
    }

    @Test
    void writesOneTestPerValueEachChangingOneStepAlone() {
        List<Variant> variants = LimitVariants.of(transfer(), LIMITS);
        assertEquals("TransferTestStep3OtherOption", variants.getFirst().className(), "named by what it tries, never by its place");
        assertEquals("TransferTestStep4AboveMax",
                variants.stream().filter(one -> one.kind().equals("above_max")).findFirst().orElseThrow().className());
        assertEquals(3, variants.getFirst().stepNumber());
        assertEquals("Water", variants.getFirst().plan().steps().getFirst().action().value(), "the list's other option");
        Variant aboveMax = variants.stream().filter(one -> one.kind().equals("above_max")).findFirst().orElseThrow();
        assertEquals(4, aboveMax.stepNumber());
        TestPlan plan = aboveMax.plan();
        assertEquals("5000.01", plan.steps().get(1).action().value());
        assertEquals("Type the amount → “5000.01”", plan.steps().get(1).action().caption());
        assertEquals(transfer().steps().get(2), plan.steps().get(2), "the other steps as they are");
        assertEquals(CHECK, plan.steps().get(3).expected(), "their checks too");
        assertEquals(transfer().loginSteps(), plan.loginSteps(), "the login never varied");
        assertTrue(variants.stream().noneMatch(one -> one.stepNumber() == 6), "a click types nothing");
    }

    @Test
    void writesStepsAPlanReadsBack() throws Exception {
        for (Variant variant : LimitVariants.of(transfer(), LIMITS)) {
            for (PlanStep step : variant.plan().steps()) {
                assertEquals(step.action(), StepParser.stored(StepJson.of(step.action()), SITE), variant.className() + " as a plan file reads it");
            }
        }
    }

    @Test
    void neverVariesAStepWithTheLoginNorOneWithoutLimitsRead() {
        TestPlan typesTheLogin = new TestPlan("LoginTest", "", SITE, null, List.of(), false, null, List.of(
                PlanStep.of(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.LABEL, "User"), "{{username}}", "Type the user"))));
        assertEquals(List.of(), LimitVariants.of(typesTheLogin, Map.of(2, LIMITS.get(5))));
        assertEquals(List.of(), LimitVariants.of(transfer(), Map.of()), "no limits read: no variant");
    }

    @Test
    void keepsACaptionWithinWhatAPlanHolds() {
        BrowserStep long_ = new BrowserStep(StepAction.FILL, Target.of(Target.Kind.LABEL, "Note"), "x", "Type ".repeat(60));
        String caption = LimitVariants.captionFor(long_, "a".repeat(1000));
        assertTrue(caption.length() <= StepParser.MAX_CAPTION, caption.length() + " characters");
        assertTrue(caption.endsWith("(1000 characters)"), "what the variant tries is kept whole");
    }
}
