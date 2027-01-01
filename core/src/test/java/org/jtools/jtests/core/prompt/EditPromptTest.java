package org.jtools.jtests.core.prompt;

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

import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.NextStep;
import org.jtools.jtests.core.step.StepParser;
import org.junit.jupiter.api.Test;

/** The question that turns a sentence into one edit: the test's own steps only, by number, then which is first and last. */
class EditPromptTest {

    private static BrowserStep step(String json) throws Exception {
        return ((NextStep.Proposed) StepParser.parse(json, URI.create("https://shop.example"))).step();
    }

    @Test
    void listsTheTestsOwnStepsByNumberWithTheirChecksAndNeverTheFixedOnes() throws Exception {
        BrowserStep cart = step("{\"action\":\"click\",\"target\":{\"by\":\"role\",\"role\":\"link\",\"name\":\"Cart\"},\"caption\":\"Open the cart.\"}");
        BrowserStep shown = step("{\"action\":\"expect_visible\",\"target\":{\"by\":\"text\",\"text\":\"Your Cart\"},\"caption\":\"The cart is shown\"}");
        BrowserStep pay = step("{\"action\":\"click\",\"target\":{\"by\":\"role\",\"role\":\"button\",\"name\":\"Finish\"},\"caption\":\"Pay\"}");
        assertEquals("""
                Step 3: Open the cart. Does: click link "Cart". Checked after it: The cart is shown.
                Step 4: Pay. Does: click button "Finish".
                The first step is step 3, the last step is step 4.""", EditPrompt.steps(3, List.of(new PlanStep(cart, shown), PlanStep.of(pay))));
        assertEquals("(none yet)", EditPrompt.steps(2, List.of()));
    }

    @Test
    void marksTheStepsAsDataAndSaysWhyTheLastAnswerWasRefused() {
        String question = EditPrompt.of("remove the cart step", "Step 2: Open the cart.", "There is no step 9.").question();
        assertTrue(question.contains("<<<TEST DATA\nStep 2: Open the cart.\nTEST DATA>>>"), question);
        assertTrue(question.contains("The person's sentence:\nremove the cart step"), question);
        assertTrue(question.contains("There is no step 9. Answer again."), question);
        assertEquals("Your previous answer, {\"edit\": \"remove\", \"steps\": [9]}, was refused: There is no step 9.",
                EditPrompt.refused("{\"edit\": \"remove\",\n \"steps\": [9]}", "There is no step 9."), "the answer itself, on one line");
        assertTrue(EditPrompt.of("x", "y", "").system().contains("\"drop_check\" keeps the steps"), "remove and drop_check told apart");
    }
}
