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
import static org.junit.jupiter.api.Assertions.assertFalse;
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
import org.jtools.jtests.core.variant.RouteVariants;
import org.jtools.jtests.core.variant.Variant;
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
            TestPlan transfer = new TestPlan("PayRent", "Pay the rent", application.url("/bank"), null, List.of(), false, null, List.of(
                    PlanStep.of(new BrowserStep(StepAction.CLICK, Target.role("link", "New transfer"), null, "Open a new transfer")),
                    PlanStep.of(new BrowserStep(StepAction.SELECT, Target.of(Target.Kind.LABEL, "Payee"), "Water", "Choose the payee")),
                    PlanStep.of(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.LABEL, "Amount"), "500", "Type the amount")),
                    PlanStep.of(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.LABEL, "Reference"), "Rent", "Type the reference")),
                    new PlanStep(new BrowserStep(StepAction.CLICK, Target.role("button", "Continue"), null, "Continue"),
                            new BrowserStep(StepAction.EXPECT_VISIBLE, Target.of(Target.Kind.TEXT, "Transfer sent"), null, "The transfer is sent"))));
            VariantPlayer player = new VariantPlayer(PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true), Credentials.none());
            List<int[]> progress = new ArrayList<>();
            List<Outcome> outcomes = player.playVariants(transfer, new StoppableWork("stopped"), (done, of) -> progress.add(new int[] {done, of}));

            Outcome dailyLimit = outcome(outcomes, 4, Kind.MAX);
            assertEquals(Verdict.DIFFERS, dailyLimit.verdict());
            assertEquals(6, dailyLimit.stepNumber());
            assertEquals(422, dailyLimit.seen().status());
            assertEquals("Above your daily limit of", dailyLimit.checks().getFirst().value(), "its words without the number first, in its element");
            assertEquals("[role=\"alert\"]", dailyLimit.checks().getFirst().target().text());
            assertTrue(dailyLimit.checks().stream().anyMatch(check -> check.target().text().equals("Above your daily limit of 1000.")), dailyLimit.toString());

            Outcome aboveMax = outcome(outcomes, 4, Kind.ABOVE_MAX);
            assertEquals(Verdict.DIFFERS, aboveMax.verdict());
            assertEquals(0, aboveMax.seen().status(), "the browser kept the form");
            assertTrue(aboveMax.checks().stream().anyMatch(check -> check.target().text().equals("New transfer")), aboveMax.toString());

            // a field that keeps 18 characters of 19: what the site does with 19 is not known
            assertEquals(Verdict.NOT_ENTERED, outcome(outcomes, 5, Kind.TOO_LONG).verdict());
            assertEquals(Verdict.SAME, outcome(outcomes, 3, Kind.OTHER_OPTION).verdict());
            Outcome min = outcome(outcomes, 4, Kind.MIN);
            assertEquals(Verdict.SAME, min.verdict(), "another transfer's page, numbered after the base's, its reference said back: the same page");
            assertEquals(List.of(), min.errors());

            // the page takes it as the test's, its script's request fails behind: the monkey test's catch
            Outcome accents = outcome(outcomes, 5, Kind.ACCENTS);
            assertEquals(Verdict.SAME, accents.verdict());
            assertEquals(List.of("GET /api/receipt → 500"), accents.errors());
            assertEquals(progress.getLast()[1], progress.getLast()[0], "every play counted, a walk that found nothing to click among them");
            for (Outcome walk : outcomes.stream().filter(o -> o.variant().family() == Variant.Family.RANDOM).toList()) {
                List<PlanStep> clicks = walk.variant().plan().steps();
                for (int i = 1; i < clicks.size(); i++) {
                    assertFalse(clicks.get(i).action().equals(clicks.get(i - 1).action()) && clicks.get(i).action().target().role().equals("button"),
                            "a button a page kept is not clicked again there: " + walk.variant().className());
                }
            }

            // the other ways to the same steps: the transfer's page by its address, the form sent with Enter
            assertEquals(Verdict.SAME, route(outcomes, 2, RouteVariants.DIRECT_ADDRESS).verdict());
            Outcome keyboard = route(outcomes, 6, RouteVariants.KEYBOARD);
            assertEquals(Verdict.SAME, keyboard.verdict());
            assertEquals(StepAction.PRESS, keyboard.variant().plan().steps().get(4).action().action());
            assertEquals("Reference", keyboard.variant().plan().steps().get(4).action().target().text(), "Enter in the field typed in last");
        }
    }

    @Test
    void findsAPageThatOnlyWorksWhenItsLinkIsFollowed() throws Exception {
        try (FixtureApplication application = new FixtureApplication()) {
            TestPlan bills = new TestPlan("PayABill", "Pay a bill", application.url("/bank"), null, List.of(), false, null, List.of(
                    new PlanStep(new BrowserStep(StepAction.CLICK, Target.role("link", "Pay a bill"), null, "Open the bills"),
                            new BrowserStep(StepAction.EXPECT_VISIBLE, Target.of(Target.Kind.TEXT, "Bills"), null, "The bills are shown"))));
            VariantPlayer player = new VariantPlayer(PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true), Credentials.none());
            List<Outcome> outcomes = player.playVariants(bills, new StoppableWork("stopped"), (done, of) -> {});
            Outcome direct = route(outcomes, 2, RouteVariants.DIRECT_ADDRESS);
            assertEquals(Verdict.DIFFERS, direct.verdict(), "opened by its address, the page refuses");
            assertEquals(403, direct.seen().status());
            assertEquals(List.of("Open this page from your bank's home."), direct.seen().messages());
        }
    }

    @Test
    void walksAtRandomOnTheSitesOwnLinksUntilAPageBreaksNeverLeavingTheSession() throws Exception {
        try (FixtureApplication application = new FixtureApplication()) {
            TestPlan floor = new TestPlan("Floor", "Look around", application.url("/floor"), null, List.of(), false, null, List.of());
            VariantPlayer player = new VariantPlayer(PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true), Credentials.none());
            List<Outcome> outcomes = player.playVariants(floor, new StoppableWork("stopped"), (done, of) -> {});
            assertEquals(1, outcomes.size(), "one walk, from the test's first page");
            Outcome walk = outcomes.getFirst();
            assertEquals(Verdict.BROKE, walk.verdict());
            assertEquals(List.of("Page served with status 500: /helpdesk"), walk.errors());
            assertEquals("Help desk", walk.variant().plan().steps().getFirst().action().target().text(), "never “Log out”");
            assertEquals(2, walk.stepNumber());
            assertTrue(application.requests.stream().noneMatch(request -> request.endsWith("/logout")));
        }
    }

    private static Outcome route(List<Outcome> outcomes, int step, String kind) {
        return outcomes.stream().filter(o -> o.variant().stepNumber() == step && o.variant().kind().equals(kind)).findFirst().orElseThrow();
    }

    private static Outcome outcome(List<Outcome> outcomes, int step, Kind kind) {
        return outcomes.stream().filter(o -> o.variant().stepNumber() == step && o.variant().kind().equals(kind.key())).findFirst().orElseThrow();
    }
}
