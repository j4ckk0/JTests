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

import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.step.BrowserStep;

/**
 * What one move of the builder came to, typed, for its step loop to steer by rather than by the page's state: what the
 * model offers next ({@link Offer}, from {@link BuildSession#proposeNext}), the action on offer added to the test
 * ({@link Added}), or the check on offer tried on the page ({@link CheckResult}). The sentences they carry are what
 * the chat says of them, as the session wrote them.
 */
public sealed interface StepOutcome {

    /**
     * What the model offers next: an action, a check of the last step's result, nothing more to do, or no check found —
     * JTests' own kept then, if it has one.
     */
    sealed interface Offer extends StepOutcome {}

    /** The check on offer tried on the page: it held, it did not and another is asked for, or the step goes without one. */
    sealed interface CheckResult extends StepOutcome {}

    /**
     * An action framed on the page, to become step {@code number} once done; {@code unnamed} its element when it has
     * none of the words asked ({@code WordsOnThePage.unnamed}), empty otherwise.
     */
    record Action(BrowserStep step, int number, String unnamed) implements Offer {}

    /** A check of what step {@code number} changed, framed on the page, to become its expected result if it holds. */
    record Check(BrowserStep step, int number) implements Offer {}

    /** The model says the request is fulfilled: its summary, a plain one when it gave none. */
    record Finished(String summary) implements Offer {}

    /** No expected result found, or none held: the last step is kept without one, as {@code message} says. */
    record NoExpected(Said said) implements Offer, CheckResult {
        public String message() { return said.english(); }
    }

    /**
     * The action done: it joined the test as step {@code number}, and waits for its expected result; {@code landing}
     * the page a navigation landed on when it shows another address's page or a page not found ({@link PagesSeen}),
     * empty otherwise; {@code failsNow} why a check step does not hold on the site now — kept all the same —, empty
     * when it holds.
     */
    record Added(PlanStep step, int number, Said landing, Said failsNow) implements StepOutcome {}

    /**
     * The check kept as step {@code number}'s expected result: it held on the page, or the user asked for it —
     * {@code failsNow} then why it does not hold on the site now —; {@code failsNow} empty when it holds.
     */
    record Checked(BrowserStep check, int number, Said failsNow) implements CheckResult {}

    /**
     * No expected result of the model's held: step {@code number} keeps the check JTests wrote itself
     * ({@link FieldCheck}), which holds.
     */
    record CheckedItself(BrowserStep check, int number) implements Offer, CheckResult {}

    /** The check did not hold on the page: the model is told why, and asked for another, as {@code message} says. */
    record NotHeld(Said said) implements CheckResult {
        public String message() { return said.english(); }
    }
}
