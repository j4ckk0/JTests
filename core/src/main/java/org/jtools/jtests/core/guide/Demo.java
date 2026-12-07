package org.jtools.jtests.core.guide;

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

import org.jtools.jtests.core.script.GuidedTest;
import org.jtools.jtests.core.step.PlanStep;

/**
 * A saved test's plan shown in the chat's browser, one step at each Next: the step about to be done highlighted with
 * its explanation, then done and its expected result checked. {@link GuideSession}'s lock guards it.
 */
final class Demo {

    private GuidedTest plan;
    /** The index, in the plan's steps, of the step shown: the one Next does. */
    private int next;
    /** Whether the page the guide started from was gone to: after the login, which may be by hand. */
    private boolean opened;
    /** Why it stopped before its end: a step that could not be done, an expected result that did not hold. */
    private String failure;

    void start(GuidedTest shown) {
        plan = shown;
        next = 0;
        opened = false;
        failure = null;
    }

    void stop() {
        plan = null;
        next = 0;
        opened = false;
        failure = null;
    }

    boolean isOn() { return plan != null; }

    GuidedTest plan() { return plan; }

    boolean isOpened() { return opened; }

    void opened() { opened = true; }

    /** The step Next does; null once the demo is over. */
    PlanStep current() { return isOver() ? null : plan.steps().get(next); }

    /** The number the step shown bears: the login, when there is one, is step 1. */
    int currentNumber() { return plan.firstStepNumber() + next; }

    void advance() { next++; }

    /** Over: every step done, or one failed. */
    boolean isOver() { return failure != null || next >= plan.steps().size(); }

    void fail(String why) { failure = why; }

    String failure() { return failure; }
}
