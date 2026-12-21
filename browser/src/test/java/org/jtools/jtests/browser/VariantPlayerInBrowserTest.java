package org.jtools.jtests.browser;

/*-
 * #%L
 * JTests browser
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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.StoppableWork;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.jtools.jtests.core.variant.LimitValues.Kind;
import org.jtools.jtests.core.variant.VariantPlayer;
import org.jtools.jtests.core.variant.VariantPlayer.Outcome;
import org.jtools.jtests.core.variant.VariantPlayer.Verdict;
import org.junit.jupiter.api.Test;

/**
 * A transfer's variants played in a real (headless) Chromium, on a bank that numbers each transfer's page, says its
 * reference back, draws its refusal after the page has loaded and fails behind on some references: what the site takes
 * as the base does, what it does not, and what fails behind.
 */
class VariantPlayerInBrowserTest {

    @Test
    void findsTheAmountTheFieldAllowsButTheBankRefusesAndTheOnesTheBrowserKeeps() throws Exception {
        try (FixtureApplication application = new FixtureApplication()) {
            TestPlan transfer = new TestPlan("PayRent", "Pay the rent", application.url("/transfer"), null, List.of(), false, null, List.of(
                    PlanStep.of(new BrowserStep(StepAction.SELECT, Target.of(Target.Kind.LABEL, "Payee"), "Water", "Choose the payee")),
                    PlanStep.of(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.LABEL, "Amount"), "500", "Type the amount")),
                    PlanStep.of(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.LABEL, "Reference"), "Rent", "Type the reference")),
                    new PlanStep(new BrowserStep(StepAction.CLICK, Target.role("button", "Continue"), null, "Continue"),
                            new BrowserStep(StepAction.EXPECT_VISIBLE, Target.of(Target.Kind.TEXT, "Transfer sent"), null, "The transfer is sent"))));
            VariantPlayer player = new VariantPlayer(PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true), Credentials.none());
            List<int[]> progress = new ArrayList<>();
            List<Outcome> outcomes = player.playLimits(transfer, new StoppableWork("stopped"), (done, of) -> progress.add(new int[] {done, of}));

            Outcome dailyLimit = outcome(outcomes, 3, Kind.MAX);
            assertEquals(Verdict.DIFFERS, dailyLimit.verdict());
            assertEquals(5, dailyLimit.stepNumber());
            assertEquals(422, dailyLimit.seen().status());
            assertEquals("Above your daily limit of", dailyLimit.checks().getFirst().value(), "its words without the number first, in its element");
            assertEquals("[role=\"alert\"]", dailyLimit.checks().getFirst().target().text());
            assertTrue(dailyLimit.checks().stream().anyMatch(check -> check.target().text().equals("Above your daily limit of 1000.")), dailyLimit.toString());

            Outcome aboveMax = outcome(outcomes, 3, Kind.ABOVE_MAX);
            assertEquals(Verdict.DIFFERS, aboveMax.verdict());
            assertEquals(0, aboveMax.seen().status(), "the browser kept the form");
            assertTrue(aboveMax.checks().stream().anyMatch(check -> check.target().text().equals("New transfer")), aboveMax.toString());

            // a field that keeps 18 characters of 19: what the site does with 19 is not known
            assertEquals(Verdict.NOT_ENTERED, outcome(outcomes, 4, Kind.TOO_LONG).verdict());
            assertEquals(Verdict.SAME, outcome(outcomes, 2, Kind.OTHER_OPTION).verdict());
            Outcome min = outcome(outcomes, 3, Kind.MIN);
            assertEquals(Verdict.SAME, min.verdict(), "another transfer's page, numbered after the base's, its reference said back: the same page");
            assertEquals(List.of(), min.errors());

            // the page takes it as the test's, its script's request fails behind: the monkey test's catch
            Outcome accents = outcome(outcomes, 4, Kind.ACCENTS);
            assertEquals(Verdict.SAME, accents.verdict());
            assertEquals(List.of("GET /api/receipt → 500"), accents.errors());
            assertEquals(outcomes.size(), progress.getLast()[0]);
        }
    }

    private static Outcome outcome(List<Outcome> outcomes, int step, Kind kind) {
        return outcomes.stream().filter(o -> o.variant().stepNumber() == step && o.variant().value().kind() == kind).findFirst().orElseThrow();
    }
}
