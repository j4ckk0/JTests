package org.jtools.jtests.core.step;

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

import java.util.Locale;
import java.util.Optional;

/**
 * What one step of a test does in the page: the closed set a language model may choose from. Anything else it
 * answers is refused ({@link StepParser}), so that a model — or a page steering it — can never make the browser do
 * more than these.
 */
public enum StepAction {
    CLICK(true, false),
    FILL(true, true),
    SELECT(true, true),
    /**
     * Ticks a checkbox or a radio button: Playwright's check(). Named "tick", here as for the model, because a check,
     * in JTests, verifies the page ({@link #isCheck()}).
     */
    TICK(true, false),
    UNTICK(true, false),
    PRESS(true, true),
    HOVER(true, false),
    /** Opens a URL of the application's own origin: the value is that URL. */
    NAVIGATE(false, true),
    /**
     * A check: the element is visible. What makes steps a test — each is verified live before it is recorded, but one
     * the user asks for, which may be the defect the test finds.
     */
    EXPECT_VISIBLE(true, false),
    /** A check: the element contains the value's text. */
    EXPECT_TEXT(true, true),
    /** A check of JTests' own ({@link #isOfAField()}): the field holds the value, which is not among the page's texts. */
    EXPECT_VALUE(true, true),
    /** A check of JTests' own: the option chosen in the list is the value's. */
    EXPECT_SELECTED(true, true),
    /** A check of JTests' own: the box is ticked. */
    EXPECT_TICKED(true, false),
    /** A check of JTests' own: the box is not ticked. */
    EXPECT_UNTICKED(true, false),
    /** A check of JTests' own: the page's title, in the browser's tab, is the value. For a page no text of its own tells. */
    EXPECT_TITLE(false, true);

    private final boolean needsTarget;
    private final boolean needsValue;

    StepAction(boolean needsTarget, boolean needsValue) {
        this.needsTarget = needsTarget;
        this.needsValue = needsValue;
    }

    /** Whether the step acts on an element of the page, named by a {@link Target}. */
    public boolean needsTarget() { return needsTarget; }

    /**
     * Whether the step carries a value: the text filled, the option selected, the key pressed, the URL opened, the
     * text expected.
     */
    public boolean needsValue() { return needsValue; }

    /** Whether the step checks the page rather than acts on it. */
    public boolean isCheck() { return this == EXPECT_VISIBLE || this == EXPECT_TEXT || isJTestsOwn(); }

    /** Whether only JTests writes it: a model is never told of it, and is refused it ({@link StepParser#parse}). */
    public boolean isJTestsOwn() { return isOfAField() || this == EXPECT_TITLE; }

    /**
     * Whether the step checks what a field holds: a check JTests writes for its own step, when the model finds none.
     */
    public boolean isOfAField() {
        return this == EXPECT_VALUE || this == EXPECT_SELECTED || this == EXPECT_TICKED || this == EXPECT_UNTICKED;
    }

    /**
     * The name in the JSON a model answers, the plans keep and the page shows: {@code click}, {@code tick},
     * {@code expect_text}… — the constant's name in lower case, so a constant renamed changes what is on disk.
     */
    public String jsonName() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The action a JSON name names, or empty. */
    public static Optional<StepAction> fromJsonName(String name) {
        for (StepAction action : values()) {
            if (action.jsonName().equals(name)) return Optional.of(action);
        }
        return Optional.empty();
    }
}
