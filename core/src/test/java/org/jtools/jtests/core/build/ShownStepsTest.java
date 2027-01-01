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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.port.Browser.Shown;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.Test;

/** What the user did in the window, as a step: the target that finds the element, a caption, a value scrubbed. */
class ShownStepsTest {

    private static final URI ORIGIN = URI.create("https://app.example");
    private static final UnaryOperator<String> NO_SCRUB = UnaryOperator.identity();

    private static BrowserStep step(Shown shown, Map<String, Integer> counts) {
        return ShownSteps.step(shown, target -> counts.getOrDefault(target.describe(), 1), NO_SCRUB, ORIGIN);
    }

    @Test
    void takesTheFirstTargetThatFindsTheElementAlone() {
        Shown click = new Shown(Shown.Kind.CLICK, List.of(Target.role("button", "Save"), Target.of(Target.Kind.CSS, "#save")), "");
        BrowserStep step = step(click, Map.of("button \"Save\"", 2));
        assertEquals(Target.of(Target.Kind.CSS, "#save"), step.target());
        assertEquals("Click the element #save", step.caption());
    }

    @Test
    void takesATargetFoundNoMoreWhenThePageMovedOnAndRefusesOneFoundTwice() {
        // a link followed: the page it was on is gone, its targets find nothing now
        Shown followed = new Shown(Shown.Kind.CLICK, List.of(Target.role("link", "Next page")), "");
        assertEquals("Click “Next page”", step(followed, Map.of("link \"Next page\"", 0)).caption());
        Shown twice = new Shown(Shown.Kind.CLICK, List.of(Target.of(Target.Kind.TEXT, "More")), "");
        JTestsException refused = assertThrows(JTestsException.class, () -> step(twice, Map.of("text \"More\"", 2)));
        assertEquals("show.notAlone", refused.said().key());
        JTestsException nameless = assertThrows(JTestsException.class, () -> step(new Shown(Shown.Kind.CLICK, List.of(), ""), Map.of()));
        assertEquals("show.noTarget", nameless.said().key());
    }

    @Test
    void writesEachKindOfActionAsAStepWithItsCaption() {
        Target city = Target.of(Target.Kind.LABEL, "City");
        assertEquals(StepAction.FILL, step(new Shown(Shown.Kind.FILL, List.of(city), " Lyon "), Map.of()).action());
        assertEquals("Type “Lyon” in “City”", step(new Shown(Shown.Kind.FILL, List.of(city), " Lyon "), Map.of()).caption());
        assertEquals("Choose “Large” in “Size”", step(new Shown(Shown.Kind.SELECT, List.of(Target.of(Target.Kind.LABEL, "Size")), "Large"), Map.of()).caption());
        assertEquals("Tick “News”", step(new Shown(Shown.Kind.TICK, List.of(Target.of(Target.Kind.LABEL, "News")), ""), Map.of()).caption());
        assertEquals("Press Enter in “City”", step(new Shown(Shown.Kind.PRESS, List.of(city), "Enter"), Map.of()).caption());
        BrowserStep check = step(new Shown(Shown.Kind.CHECK, List.of(Target.of(Target.Kind.TEXT, "Total: 12 euros")), "Total: 12 euros"), Map.of());
        assertEquals(StepAction.EXPECT_TEXT, check.action());
        assertEquals("Check “Total: 12 euros” is shown", check.caption());
        BrowserStep visible = step(new Shown(Shown.Kind.CHECK, List.of(Target.role("img", "Logo")), ""), Map.of());
        assertEquals(StepAction.EXPECT_VISIBLE, visible.action());
        assertEquals("Check “Logo” is shown", visible.caption());
    }

    @Test
    void cutsALongTextCheckedAndScrubsWhatWasTyped() {
        String long_ = "word ".repeat(40).strip();
        BrowserStep check = step(new Shown(Shown.Kind.CHECK, List.of(Target.of(Target.Kind.CSS, "#text")), long_), Map.of());
        assertTrue(check.value().length() <= 80, check.value());
        BrowserStep typed = ShownSteps.step(new Shown(Shown.Kind.FILL, List.of(Target.of(Target.Kind.LABEL, "User")), "alice"),
                target -> 1, value -> value.replace("alice", "{{username}}"), ORIGIN);
        assertEquals("Type “{{username}}” in “User”", typed.caption());
        assertTrue(!typed.toString().contains("alice"));
    }

    @Test
    void makesNoStepOfAPasswordNorOfTheWindowClosed() {
        assertThrows(IllegalArgumentException.class, () -> step(new Shown(Shown.Kind.SECRET, List.of(Target.of(Target.Kind.LABEL, "Password")), ""), Map.of()));
        assertThrows(IllegalArgumentException.class, () -> step(new Shown(Shown.Kind.CLOSED, List.of(), ""), Map.of()));
    }
}
