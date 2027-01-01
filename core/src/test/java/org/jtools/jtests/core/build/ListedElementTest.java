package org.jtools.jtests.core.build;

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
    void findsTheLineAModelCopiesWhole() {
        for (String copy : new String[] {"button 'Add to Basket' (of 'Banana Juice (1000ml')", "button \"Add to Basket\" (of \"Banana Juice (1000ml)\")",
                "Add to Basket (of 'Banana Juice (1000ml)')", "- button \"Add to Basket\" (of \"Banana Juice (1000ml)\")"}) {
            assertEquals(3, ListedElement.copied(Target.of(Target.Kind.CSS, copy), ELEMENTS), copy);
        }
        assertEquals(1, ListedElement.copied(Target.of(Target.Kind.CSS, "link \"VETERINARIANS\""), ELEMENTS));
        for (String none : new String[] {"button 'Add to Basket'", "button 'Add to Basket' (of 'Cherry Juice')", "#open", "a[title='x']", "Add to Basket", "link \"trial/box\" (of \"trial/box\")"}) {
            assertEquals(0, ListedElement.copied(Target.of(Target.Kind.CSS, none), ELEMENTS), none);
        }
    }

    @Test
    void readsASelectorThatFitsSeveralAsTheNameItSays() throws Exception {
        NextStep.Proposed add = step(StepAction.CLICK, Target.of(Target.Kind.CSS, "button[aria-label=\"Add to Basket\"]"));
        assertEquals(step(StepAction.CLICK, Target.of(Target.Kind.CSS, "#element-3-of-bob")),
                ListedElement.named(add, ELEMENTS, "", "Add the banana juice to the basket", finding(15), text -> text));
        assertSame(add, ListedElement.named(add, ELEMENTS, "", "Add a juice to the basket", finding(15), text -> text), "nothing tells them apart");
        assertSame(add, ListedElement.named(add, ELEMENTS, "", "Add the banana juice to the basket", finding(1), text -> text), "found as it is");
    }

    @Test
    void takesAButtonForALinkOnlyWhenItIsClickedAndNoLinkHasTheName() throws Exception {
        NextStep.Proposed click = step(StepAction.CLICK, Target.role("link", "Open"));
        assertEquals(step(StepAction.CLICK, Target.of(Target.Kind.CSS, "#element-7-of-bob")), ListedElement.named(click, ELEMENTS, "", "open it", finding(0), text -> text));
        NextStep.Proposed hover = step(StepAction.HOVER, Target.role("link", "Open"));
        assertSame(hover, ListedElement.named(hover, ELEMENTS, "", "open it", finding(0), text -> text));
    }

    @Test
    void changesOnlyAnActionWhoseTargetDoesNotFindOneElement() throws Exception {
        NextStep.Proposed click = step(StepAction.CLICK, Target.role("link", "VETERINARIANS"));
        assertEquals(step(StepAction.CLICK, Target.of(Target.Kind.CSS, "#element-1-of-{{username}}")),
                ListedElement.named(click, ELEMENTS, "", "show the vets", finding(0), text -> text.replace("bob", "{{username}}")), "never a credential");
        assertSame(click, ListedElement.named(click, ELEMENTS, "", "show the vets", finding(1), text -> text), "found as it is");
        NextStep.Proposed check = step(StepAction.EXPECT_VISIBLE, Target.role("link", "VETERINARIANS"));
        assertSame(check, ListedElement.named(check, ELEMENTS, "", "check the vets", finding(0), text -> text), "a check absent may be a defect");
        NextStep.Proposed unknown = step(StepAction.CLICK, Target.role("link", "Owners"));
        assertSame(unknown, ListedElement.named(unknown, ELEMENTS, "", "show the owners", finding(0), text -> text));
    }

    @Test
    void findsTheOnlyFieldWithoutANameByTheTextItShows() {
        String elements = "- button \"Add\"\n- textbox \"\" (of \"Only me\")\n- textbox \"Search\"";
        String tree = "- main:\n  - textbox:\n    - paragraph: Any thoughts...\n  - paragraph: Any news?";
        assertEquals(2, ListedElement.namelessField(Target.role("textbox", "Any thoughts..."), elements, tree));
        assertEquals(0, ListedElement.namelessField(Target.role("textbox", "Any news?"), elements, tree), "shown beside the field");
        assertEquals(0, ListedElement.namelessField(Target.role("textbox", "Any thoughts..."), elements + "\n- textbox \"\"", tree), "two have no name");
    }
}
