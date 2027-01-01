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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.util.List;

import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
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
        return new Outcome(new Variant("PayRentStep2Max", 2, Variant.Family.LIMIT, "max", VARIANT), verdict, step, null, null, Said.NOTHING, List.of(LIMIT), List.of());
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
    void keepsAWalkThatBrokeNothingAsTheClicksItMadeAndAWayThatWorksWholeButNeverOneThatFailed() {
        Outcome walked = new Outcome(new Variant("PayRentStep2Random", 2, Variant.Family.RANDOM, "random", VARIANT), Verdict.SAME, 3, null, null, Said.NOTHING, List.of(), List.of());
        assertEquals(VARIANT, Variants.keptPlan(walked, -1));
        Outcome broke = new Outcome(walked.variant(), Verdict.BROKE, 3, null, null, Said.NOTHING, List.of(), List.of("GET /helpdesk → 500"));
        assertEquals("variants.walkBroke", assertThrows(JTestsException.class, () -> Variants.keptPlan(broke, 0)).said().key());
        Variant direct = new Variant("PayRentStep2DirectAddress", 2, Variant.Family.ROUTE, "direct_address", VARIANT);
        assertEquals(VARIANT, Variants.keptPlan(new Outcome(direct, Verdict.SAME, 2, null, null, Said.NOTHING, List.of(), List.of()), -1));
        assertEquals("variants.wayDoesNotWork",
                assertThrows(JTestsException.class, () -> Variants.keptPlan(new Outcome(direct, Verdict.DIFFERS, 2, null, null, Said.NOTHING, List.of(LIMIT), List.of()), 0)).said().key());
        assertEquals("variants.saysNothing",
                assertThrows(JTestsException.class, () -> Variants.keptPlan(new Outcome(direct, Verdict.UNSURE, 2, null, null, Said.NOTHING, List.of(), List.of()), 0)).said().key(),
                "a way not tried says nothing, rather than that it does not work");
    }

    @Test
    void keepsAVariantTheSiteTookAsTheBaseWholeAndRefusesOneThatSaysNothing() {
        assertEquals(VARIANT, Variants.keptPlan(outcome(Verdict.SAME, 4), -1));
        assertThrows(JTestsException.class, () -> Variants.keptPlan(outcome(Verdict.NOT_ENTERED, 2), 0));
        assertThrows(JTestsException.class, () -> Variants.keptPlan(outcome(Verdict.DIFFERS, 3), 1), "no such check");
        Outcome nothingShown = new Outcome(outcome(Verdict.DIFFERS, 3).variant(), Verdict.DIFFERS, 3, null, null, Said.NOTHING, List.of(), List.of());
        assertEquals("variants.nothingToCheck", assertThrows(JTestsException.class, () -> Variants.keptPlan(nothingShown, 0)).said().key(),
                "taken otherwise, with nothing to check: never asked to choose a check there is not");
    }

    @Test
    void saysWhichVariantsAreFindingsAndHowEachMayBeKept() {
        assertTrue(outcome(Verdict.DIFFERS, 3).found());
        assertEquals(VariantPlayer.Keeping.WITH_A_CHECK, outcome(Verdict.DIFFERS, 3).keeping());
        assertFalse(outcome(Verdict.SAME, 4).found());
        assertEquals(VariantPlayer.Keeping.WHOLE, outcome(Verdict.SAME, 4).keeping());
        assertFalse(outcome(Verdict.NOT_ENTERED, 2).found(), "a value not entered says nothing");
        assertEquals(VariantPlayer.Keeping.NO, outcome(Verdict.NOT_ENTERED, 2).keeping());
        Variant direct = new Variant("PayRentStep2DirectAddress", 2, Variant.Family.ROUTE, "direct_address", VARIANT);
        Outcome notTaken = new Outcome(direct, Verdict.NOT_ENTERED, 2, null, null, Said.NOTHING, List.of(), List.of());
        assertTrue(notTaken.found(), "another way the site does not take is a finding");
        assertEquals(VariantPlayer.Keeping.NO, notTaken.keeping());
        Outcome erred = new Outcome(direct, Verdict.SAME, 2, null, null, Said.NOTHING, List.of(), List.of("GET /api/receipt → 500"));
        assertTrue(erred.found(), "an error is a finding whatever the verdict");
    }
}
