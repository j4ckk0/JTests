package org.jtools.jtests.core.variant;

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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.net.URI;
import java.util.List;

import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.jtools.jtests.core.variant.LimitValues.Kind;
import org.jtools.jtests.core.variant.LimitValues.LimitValue;
import org.jtools.jtests.core.variant.LimitVariants.Variant;
import org.jtools.jtests.core.variant.VariantPlayer.Outcome;
import org.jtools.jtests.core.variant.VariantPlayer.Verdict;
import org.junit.jupiter.api.Test;

/** A variant kept as a test: cut where the site took it otherwise, verifying there the check chosen. */
class VariantsTest {

    private static final BrowserStep SENT = new BrowserStep(StepAction.EXPECT_VISIBLE, Target.of(Target.Kind.TEXT, "Transfer sent"), null, "Sent");
    private static final BrowserStep LIMIT = new BrowserStep(StepAction.EXPECT_VISIBLE, Target.of(Target.Kind.TEXT, "Above your daily limit"), null,
            "“Above your daily limit” is shown");
    private static final TestPlan VARIANT = new TestPlan("PayRentStep2Max", "Pay the rent", URI.create("https://bank.example/transfer"), null,
            List.of(), false, null, List.of(
                    PlanStep.of(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.LABEL, "Amount"), "5000", "Type the amount")),
                    new PlanStep(new BrowserStep(StepAction.CLICK, Target.role("button", "Continue"), null, "Continue"), SENT),
                    PlanStep.of(new BrowserStep(StepAction.CLICK, Target.role("link", "Done"), null, "Done"))));

    private static Outcome outcome(Verdict verdict, int step) {
        return new Outcome(new Variant("PayRentStep2Max", 2, new LimitValue(Kind.MAX, "5000"), VARIANT), verdict, step, null, null, "", List.of(LIMIT), List.of());
    }

    @Test
    void cutsAVariantAtThePageThatDiffersItsCheckChosenAsThatStepsExpectedResult() {
        TestPlan kept = Variants.keptPlan(outcome(Verdict.DIFFERS, 3), 0);
        assertEquals(2, kept.steps().size(), "the steps after are the base's, which the site no longer goes to");
        assertEquals(LIMIT, kept.steps().get(1).expected());
        assertEquals("PayRentStep2Max", kept.className());
    }

    @Test
    void putsTheCheckInPlaceOfAStepThatCouldNoLongerBeDone() {
        TestPlan kept = Variants.keptPlan(outcome(Verdict.STEP_NOT_DONE, 4), 0);
        assertEquals(3, kept.steps().size());
        assertEquals(LIMIT, kept.steps().get(2).action());
        assertNull(kept.steps().get(2).expected());
    }

    @Test
    void keepsAVariantTheSiteTookAsTheBaseWholeAndRefusesOneThatSaysNothing() {
        assertEquals(VARIANT, Variants.keptPlan(outcome(Verdict.SAME, 4), -1));
        assertThrows(JTestsException.class, () -> Variants.keptPlan(outcome(Verdict.NOT_ENTERED, 2), 0));
        assertThrows(JTestsException.class, () -> Variants.keptPlan(outcome(Verdict.DIFFERS, 3), 1), "no such check");
    }
}
