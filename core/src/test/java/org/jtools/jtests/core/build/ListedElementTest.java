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
import static org.junit.jupiter.api.Assertions.assertSame;

import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.NextStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.Test;

/** What the model read in the page's list, found when its name alone is not enough for the browser. */
class ListedElementTest {

    private static final String ELEMENTS = """
            - link "VETERINARIANS"
            - button "Add to Basket" (of "Apple Juice (1000ml)")
            - button "Add to Basket" (of "Banana Juice (1000ml)")
            - checkbox "Check/Uncheck: Add a calendar" css=input[name="a \\"b\\""]
            - link "trial/box" (of "trial/box")
            - link "trial/box" (of "trial/box")
            - button "Open" css=#open""";

    private static BuildSessionTest.FakeBrowser finding(int count) {
        return new BuildSessionTest.FakeBrowser() {
            @Override
            public int count(Target target) { return count; }

            @Override
            public Target listed(int number) { return Target.of(Target.Kind.CSS, "#element-" + number + "-of-bob"); }
        };
    }

    private static NextStep.Proposed step(StepAction action, Target target) {
        return new NextStep.Proposed(new BrowserStep(action, target, null, "Do it"));
    }

    @Test
    void findsTheOnlyElementOfThatNameWhateverItsCase() {
        assertEquals(1, ListedElement.numberOf(Target.role("link", "Veterinarians"), ELEMENTS, "show the vets"));
        assertEquals(4, ListedElement.numberOf(Target.of(Target.Kind.TEXT, "Check/Uncheck: Add a calendar"), ELEMENTS, "tick the box"));
        assertEquals(0, ListedElement.numberOf(Target.role("button", "Veterinarians"), ELEMENTS, "show the vets"), "of another role");
        assertEquals(0, ListedElement.numberOf(Target.role("link", "Owners"), ELEMENTS, "show the owners"));
        assertEquals(0, ListedElement.numberOf(Target.role("link", "…"), ELEMENTS, "show more"), "signs alone are no name");
    }

    @Test
    void tellsElementsOfOneNameApartByTheItemTheRequestNames() {
        Target add = Target.role("button", "Add to Basket");
        assertEquals(3, ListedElement.numberOf(add, ELEMENTS, "Add the banana juice to the basket"));
        assertEquals(0, ListedElement.numberOf(add, ELEMENTS, "Add a juice to the basket"), "either: the model is asked again");
        assertEquals(0, ListedElement.numberOf(Target.role("link", "trial/box"), ELEMENTS, "open the box"), "nothing tells them apart");
    }

    @Test
    void changesOnlyAnActionWhoseTargetDoesNotFindOneElement() throws Exception {
        NextStep.Proposed click = step(StepAction.CLICK, Target.role("link", "VETERINARIANS"));
        assertEquals(step(StepAction.CLICK, Target.of(Target.Kind.CSS, "#element-1-of-{{username}}")),
                ListedElement.named(click, ELEMENTS, "show the vets", finding(0), text -> text.replace("bob", "{{username}}")), "never a credential");
        assertSame(click, ListedElement.named(click, ELEMENTS, "show the vets", finding(1), text -> text), "found as it is");
        NextStep.Proposed check = step(StepAction.EXPECT_VISIBLE, Target.role("link", "VETERINARIANS"));
        assertSame(check, ListedElement.named(check, ELEMENTS, "check the vets", finding(0), text -> text), "a check absent may be a defect");
        NextStep.Proposed unknown = step(StepAction.CLICK, Target.role("link", "Owners"));
        assertSame(unknown, ListedElement.named(unknown, ELEMENTS, "show the owners", finding(0), text -> text));
    }
}
