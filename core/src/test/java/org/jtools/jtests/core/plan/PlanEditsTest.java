package org.jtools.jtests.core.plan;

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

import java.util.List;

import org.junit.jupiter.api.Test;

class PlanEditsTest {

    private final PlanEdit a = new PlanEdit(0, "a", true), b = new PlanEdit(1, "b", true), c = new PlanEdit(2, "c", false),
            d = new PlanEdit(3, "d", true);
    private final List<PlanEdit> steps = List.of(a, b, c, d);

    @Test
    void movesStepsBeforeOrAfterAnotherOrToAnEdgeInTheirOrder() {
        assertEquals(List.of(c, d, a, b), PlanEdits.moved(steps, List.of(c, d), a, true));
        assertEquals(List.of(b, c, a, d), PlanEdits.moved(steps, List.of(a), c, false));
        assertEquals(List.of(d, b, a, c), PlanEdits.movedToEdge(steps, List.of(d, b), true));
        assertEquals(List.of(c, d, a, b), PlanEdits.movedToEdge(steps, List.of(a, b), false));
    }

    @Test
    void swapsAndRenamesLeavingTheListGivenAsItWas() {
        assertEquals(List.of(a, d, c, b), PlanEdits.swapped(steps, 1, 3));
        assertEquals(List.of(a, b, new PlanEdit(2, "open the cart", false), d), PlanEdits.renamed(steps, 2, "open the cart"));
        assertEquals(List.of(a, b, c, d), steps);
    }
}
