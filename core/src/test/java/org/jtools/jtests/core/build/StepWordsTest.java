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

import java.net.URI;
import java.util.List;

import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.step.NextStep;
import org.jtools.jtests.core.step.StepParser;
import org.junit.jupiter.api.Test;

/** The steps a model read, doubted when one has none of the user's words: the mistakes a trial on real models showed. */
class StepWordsTest {

    private static final URI ORIGIN = URI.create("https://shop.example");

    private static PlanStep step(String action, String check) throws Exception {
        return new PlanStep(((NextStep.Proposed) StepParser.parse(action, ORIGIN)).step(),
                check == null ? null : ((NextStep.Proposed) StepParser.parse(check, ORIGIN)).step());
    }

    private static String click(String role, String name, String caption) {
        return "{\"action\":\"click\",\"target\":{\"by\":\"role\",\"role\":\"" + role + "\",\"name\":\"" + name + "\"},\"caption\":\"" + caption + "\"}";
    }

    /** A shop's steps 2 to 7. */
    private static List<PlanStep> shop() throws Exception {
        return List.of(
                step(click("link", "Inventory", "Open the inventory"), null),
                step(click("button", "Add to cart", "Add the backpack to the cart"), null),
                step(click("link", "Cart", "Open the cart"), null),
                step("{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"Blue Backpack\"},\"value\":\"Blue Backpack\",\"caption\":\"Check the backpack is in the cart\"}", null),
                step(click("button", "Checkout", "Go to the checkout"), null),
                step(click("button", "Finish", "Pay"),
                        "{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"Thank you\"},\"value\":\"Thank you for your order\",\"caption\":\"Thank you for your order\"}"));
    }

    @Test
    void doubtsTheNeighbouringStepAndNamesTheOneWithTheUsersWords() throws Exception {
        assertEquals("Step 6 has none of your words, step 7 (Pay) has: if you meant it, say “no”, then name the steps by their numbers.",
                StepWords.doubt("move the payment step first", shop(), 2, List.of(6)));
        assertEquals("Steps 5 and 6 (Check the backpack is in the cart; Go to the checkout) have none of your words.",
                StepWords.doubt("remove the payment step", shop(), 2, List.of(5, 6, 7)), "steps too many are said too");
        assertEquals("Step 6 (Go to the checkout) has none of your words.",
                StepWords.doubt("remove the steps about the cart", shop(), 2, List.of(3, 4, 5, 6)));
        assertEquals("Step 3 has none of your words, step 7 (Pay) has: if you meant it, say “no”, then name the steps by their numbers.",
                StepWords.doubt("répète l'étape « Pay »", shop(), 2, List.of(3)), "accents and quotes do not hide a step's words");
    }

    @Test
    void saysNothingWhenTheStepsHaveTheWordsOrWhenNoStepHasThem() throws Exception {
        assertEquals("", StepWords.doubt("remove the payment step", shop(), 2, List.of(7)));
        assertEquals("", StepWords.doubt("move the step that opens the cart before the backpack step", shop(), 2, List.of(4)));
        assertEquals("", StepWords.doubt("swap the first step with the last one", shop(), 2, List.of(2, 7)), "steps named by their place");
        assertEquals("", StepWords.doubt("add a check after every step", shop(), 2, List.of(2, 3, 4)));
        assertEquals("", StepWords.doubt("move the first step after the payment step", shop(), 2, List.of(2)), "a step named by its place");
        assertEquals("", StepWords.doubt("the last step should click Checkout instead", shop(), 2, List.of(7)));
        assertEquals("", StepWords.doubt("déplace la deuxième étape après le paiement", shop(), 2, List.of(3)));
        assertEquals("", StepWords.doubt("supprime l'étape du paiement", shop(), 2, List.of(6)), "French on steps explained in English: no evidence");
        assertEquals("", StepWords.doubt("remove the payment step, step 6", shop(), 2, List.of(6)), "a number the user gave");
        assertEquals("", StepWords.doubt("rename the payment step: Open the cart", shop(), 2, List.of(7)), "a new name is no step's name");
        assertEquals("", StepWords.doubt("remove the payment step", shop(), 2, List.of()));
    }
}
