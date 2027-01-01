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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.util.List;
import java.util.Map;

import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.port.Browser.FieldLimits;
import org.jtools.jtests.core.port.Browser.PageReaction;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.Test;

/** The other ways to a test's steps, found from how its play went. */
class RouteVariantsTest {

    private static final URI ORIGIN = URI.create("https://bank.example");

    private static PageReaction page(String path, int status) {
        return new PageReaction(ORIGIN + path, status, "Bank", List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
    }

    private static BrowserStep step(StepAction action, Target target, String value, String caption) {
        return new BrowserStep(action, target, value, caption);
    }

    @Test
    void opensALinksPageByItsAddressAndSendsAFormWithEnterInItsLastField() {
        TestPlan plan = new TestPlan("PayRent", "", URI.create("https://bank.example/bank"), null, List.of(), false, null, List.of(
                PlanStep.of(step(StepAction.CLICK, Target.role("link", "New transfer"), null, "Open a new transfer")),
                PlanStep.of(step(StepAction.FILL, Target.of(Target.Kind.LABEL, "Reference"), "Rent", "Type the reference")),
                PlanStep.of(step(StepAction.SELECT, Target.of(Target.Kind.LABEL, "Payee"), "Water", "Choose the payee")),
                PlanStep.of(step(StepAction.CLICK, Target.role("button", "Continue"), null, "Continue")),
                PlanStep.of(step(StepAction.CLICK, Target.role("link", "Receipt"), null, "Open the receipt"))));
        Map<Integer, PageReaction> reactions = Map.of(1, page("/bank", 200), 2, page("/transfer", 200), 3, page("/transfer", 0),
                4, page("/transfer", 0), 5, page("/transfer/sent/57", 200), 6, page("/receipts/57", 200));
        List<Variant> variants = RouteVariants.of(plan, Map.of(), reactions);
        assertEquals(List.of("PayRentStep2DirectAddress", "PayRentStep5Keyboard"), variants.stream().map(Variant::className).toList(),
                "never a numbered page's address: the receipt of this play's transfer");
        BrowserStep direct = variants.getFirst().plan().steps().getFirst().action();
        assertEquals(StepAction.NAVIGATE, direct.action());
        assertEquals("https://bank.example/transfer", direct.value());
        BrowserStep enter = variants.get(1).plan().steps().get(3).action();
        assertEquals(StepAction.PRESS, enter.action());
        assertEquals("Reference", enter.target().text(), "the field typed in last, a list chosen in since");
        assertEquals("Enter", enter.value());
    }

    @Test
    void neverPressesEnterInATextOfSeveralLines() {
        TestPlan plan = new TestPlan("Write", "", URI.create("https://bank.example/bank"), null, List.of(), false, null, List.of(
                PlanStep.of(step(StepAction.FILL, Target.of(Target.Kind.LABEL, "Message"), "Hello", "Type the message")),
                PlanStep.of(step(StepAction.CLICK, Target.role("button", "Send"), null, "Send"))));
        FieldLimits message = new FieldLimits("textbox", "textarea", false, "", "", "", -1, -1, "", List.of(), false);
        assertEquals(List.of(), RouteVariants.of(plan, Map.of(2, message), Map.of(1, page("/bank", 200), 2, page("/bank", 0), 3, page("/sent", 200))));
    }

    @Test
    void neverSendsWithEnterAFormOfAnotherPageNorOpensByItsAddressAPageWithAQuery() {
        TestPlan plan = new TestPlan("Search", "", URI.create("https://bank.example/bank"), null, List.of(), false, null, List.of(
                PlanStep.of(step(StepAction.FILL, Target.of(Target.Kind.LABEL, "Search"), "rent", "Type the search")),
                PlanStep.of(step(StepAction.CLICK, Target.role("link", "Results"), null, "Open the results")),
                PlanStep.of(step(StepAction.CLICK, Target.role("button", "Export"), null, "Export"))));
        Map<Integer, PageReaction> reactions = Map.of(1, page("/bank", 200), 2, page("/bank", 0), 3, page("/results?q=rent", 200),
                4, page("/export", 200));
        assertEquals(List.of(), RouteVariants.of(plan, Map.of(), reactions));
        assertTrue(RouteVariants.addressable(ORIGIN, "https://bank.example/transfer"));
        assertFalse(RouteVariants.addressable(ORIGIN, "https://other.example/transfer"));
        assertFalse(RouteVariants.addressable(ORIGIN, "https://bank.example/orders/12"));
    }
}
