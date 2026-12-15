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

import java.net.URI;
import java.util.function.ToIntFunction;
import java.util.function.UnaryOperator;

import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.port.Browser.Shown;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.InvalidStepException;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.StepJson;
import org.jtools.jtests.core.step.StepParser;
import org.jtools.jtests.core.step.Target;

/**
 * What the user did in the window while showing the test what to do, as a step of the test: its target the first the
 * page proposed that finds that element alone, its values scrubbed of the site's login, its caption written from the
 * action — then checked as a model's step is ({@link StepParser#stored}): the page's words are data, never trusted
 * more. An Alt+click is a check: of the element's text when it has one, else that it is there.
 */
final class ShownSteps {

    /** The longest text a check of what was Alt+clicked holds: a block's text is cut to its first words. */
    static final int MOST_CHECKED = 80;

    private ShownSteps() {}

    /**
     * The step {@code shown} is. {@code count}: how many elements a target finds on the page now; {@code scrub}: the
     * site's login made placeholders. The first target that finds one element now, else one that finds none — the
     * page proposed only those that found it alone, and has moved on since: a link followed. Refused when every one
     * finds several, or the step is no step.
     */
    static BrowserStep step(Shown shown, ToIntFunction<Target> count, UnaryOperator<String> scrub, URI origin) {
        if (shown.kind() == Shown.Kind.SECRET || shown.kind() == Shown.Kind.CLOSED) throw new IllegalArgumentException("no step: " + shown.kind());
        // the page proposed only targets that found the element alone then: one that finds none now, the page moved on
        int[] counts = shown.targets().stream().mapToInt(count).toArray();
        Target target = null;
        for (int i = 0; i < counts.length && target == null; i++) if (counts[i] == 1) target = shown.targets().get(i);
        for (int i = 0; i < counts.length && target == null; i++) if (counts[i] == 0) target = shown.targets().get(i);
        if (target == null) throw new JTestsException(Said.of("show.notAlone", described(shown)));
        String value = scrub.apply(shown.value() == null ? "" : shown.value().strip());
        BrowserStep step = switch (shown.kind()) {
            case CLICK -> new BrowserStep(StepAction.CLICK, target, null, "Click " + named(target));
            case FILL -> new BrowserStep(StepAction.FILL, target, value, "Type “" + value + "” in " + named(target));
            case SELECT -> new BrowserStep(StepAction.SELECT, target, value, "Choose “" + value + "” in " + named(target));
            case TICK -> new BrowserStep(StepAction.TICK, target, null, "Tick " + named(target));
            case UNTICK -> new BrowserStep(StepAction.UNTICK, target, null, "Untick " + named(target));
            case PRESS -> new BrowserStep(StepAction.PRESS, target, value, "Press " + value + " in " + named(target));
            case CHECK -> {
                String text = value.length() > MOST_CHECKED ? value.substring(0, MOST_CHECKED).strip() : value;
                yield text.isEmpty() ? new BrowserStep(StepAction.EXPECT_VISIBLE, target, null, "Check " + named(target) + " is shown")
                        : new BrowserStep(StepAction.EXPECT_TEXT, target, text, "Check “" + text + "” is shown");
            }
            case SECRET, CLOSED -> throw new AssertionError(shown.kind());
        };
        try {
            return StepParser.stored(StepJson.of(step), origin);
        } catch (InvalidStepException refused) {
            throw new JTestsException(Said.of("show.refused", refused.getMessage()));
        }
    }

    /** The element as a caption names it: “Save”, its text, label or placeholder; a CSS selector as the element it finds. */
    private static String named(Target target) {
        return target.kind() == Target.Kind.CSS ? "the element " + target.text() : "“" + target.text() + "”";
    }

    /** The element, for a refusal: its first target, or "the element" when the page proposed none. */
    private static String described(Shown shown) {
        return shown.targets().isEmpty() ? "?" : shown.targets().getFirst().describe();
    }
}
