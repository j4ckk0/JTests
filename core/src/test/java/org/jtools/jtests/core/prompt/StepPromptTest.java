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

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.Test;

/** The prompt tells the model the closed sets the parser accepts: the two must not drift apart. */
class StepPromptTest {

    @Test
    void namesEveryActionAndEveryKindOfTarget() {
        for (StepAction action : StepAction.values()) assertTrue(StepPrompt.SYSTEM.contains(action.jsonName()), action.jsonName());
        for (Target.Kind kind : Target.Kind.values()) assertTrue(StepPrompt.SYSTEM.contains("\"" + kind.jsonName() + "\""), kind.jsonName());
    }
}
