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

import java.util.Objects;

/**
 * One action of a test: what to do ({@link StepAction}), on which element ({@link Target}, none for
 * {@code navigate}), with which value, and the caption the user reads beside the highlighted element. A value may hold
 * the placeholders {@link #USERNAME} and {@link #PASSWORD}: the browser fills in the credentials, the test reads
 * them from the environment, and neither the model nor the page ever sees them.
 */
public record BrowserStep(StepAction action, Target target, String value, String caption) {

    /** Stands for the user's login in a value; the generated test reads {@code JTESTS_USERNAME} instead. */
    public static final String USERNAME = "{{username}}";
    /** Stands for the user's password in a value; the generated test reads {@code JTESTS_PASSWORD} instead. */
    public static final String PASSWORD = "{{password}}";
    /** Stands for a number drawn at each run ({@link RunNumber}): a name the site does not hold yet. Nothing secret. */
    public static final String RUN = "{{run}}";

    public BrowserStep {
        Objects.requireNonNull(action, "action");
        caption = caption == null ? "" : caption;
        if (action.needsTarget() != (target != null)) {
            throw new IllegalArgumentException(action.jsonName() + (action.needsTarget() ? " needs a target" : " takes no target"));
        }
        // a fill may empty its field — a test's variant does —, never leave its value out
        if (action.needsValue() && (value == null || value.isEmpty() && action != StepAction.FILL)) {
            throw new IllegalArgumentException(action.jsonName() + " needs a value");
        }
        if (!action.needsValue()) value = null;
    }

    /** Whether a text holds a placeholder, whichever: what stands for the login or a run's number is no word of the person's. */
    public static boolean holdsAPlaceholder(String text) { return text.contains("{{"); }

    /** As the steps' list shows it: {@code fill label "Email"}, {@code navigate https://…}. */
    public String describe() {
        return action.jsonName() + (target != null ? " " + target.describe() : "")
                + (value != null && action != StepAction.FILL ? " " + value : "");
    }
}
