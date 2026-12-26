package org.jtools.jtests.core.prompt;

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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.jtools.jtests.core.port.Browser.PageSnapshot;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.Test;

/** The prompt tells the model the closed sets the parser accepts: the two must not drift apart. */
class StepPromptTest {

    @Test
    void namesEveryActionAndEveryKindOfTarget() {
        // a field's own checks are JTests' to write: the parser refuses them of a model, which is not told of them
        for (StepAction action : StepAction.values()) assertEquals(!action.isOfAField(), StepPrompt.SYSTEM.contains(action.jsonName()), action.jsonName());
        for (Target.Kind kind : Target.Kind.values()) assertTrue(StepPrompt.SYSTEM.contains("\"" + kind.jsonName() + "\""), kind.jsonName());
    }

    /** A page's tree and its elements share one room: a large page's question must still fit the model's context. */
    @Test
    void cutsALargePagesTreeAndElementsTogether() {
        String tree = "- text: tree\n".repeat(100), elements = "- link \"Tea\" css=#tea\n".repeat(100);
        String asked = asked(tree, elements, 1_000);
        assertTrue(shown(asked, "tree").length() + shown(asked, "Tea").length() <= 1_000, asked);
        assertTrue(shown(asked, "tree").length() > 450 && shown(asked, "Tea").length() > 450, "half the room each");
        assertTrue(shown(asked, "Tea").strip().endsWith("css=#tea"), "cut between two elements, never inside one");
        assertTrue(asked.contains("ARIA snapshot (cut after ") && asked.contains("Elements you can act on (cut after "), asked);
    }

    @Test
    void givesTheTreeTheRoomTheElementsLeave() {
        String tree = "- text: tree\n".repeat(70), elements = "- link \"Tea\" css=#tea\n";
        String asked = asked(tree, elements, 1_000);
        assertTrue(asked.contains(tree) && asked.contains(elements), asked);
        assertFalse(asked.contains("cut after"), asked);
    }

    private static String asked(String tree, String elements, int room) {
        return StepPrompt.next("Pay", false, "", List.of(), "", "", new PageSnapshot("http://shop/", "Shop", tree, elements), "", room).question();
    }

    /** The lines of the question with that word. */
    private static String shown(String asked, String word) {
        return String.join("\n", asked.lines().filter(line -> line.startsWith("- ") && line.contains(word)).toList());
    }
}
