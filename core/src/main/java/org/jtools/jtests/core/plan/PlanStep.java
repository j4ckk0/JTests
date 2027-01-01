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

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.jtools.jtests.core.step.BrowserStep;

/**
 * A step of a plan: an action — or a check standing on its own — and the result expected once it is done, a check of
 * the page; none for a check standing on its own, or a step kept without one.
 */
public record PlanStep(BrowserStep action, BrowserStep expected) {

    public PlanStep {
        Objects.requireNonNull(action, "action");
        if (expected != null && !expected.action().isCheck()) {
            throw new IllegalArgumentException("an expected result is a check, not " + expected.action().jsonName());
        }
    }

    /** A step without an expected result. */
    public static PlanStep of(BrowserStep action) { return new PlanStep(action, null); }

    /** How many checks it holds: its expected result, and the action itself when it is a check. */
    public int checks() { return (action.action().isCheck() ? 1 : 0) + (expected != null ? 1 : 0); }

    /** The step's statements in the order they are done: the action, then its expected result. */
    public List<BrowserStep> statements() { return expected == null ? List.of(action) : List.of(action, expected); }

    /** Every statement of these steps, in order: what a model is told was done. */
    public static List<BrowserStep> statements(List<PlanStep> steps) {
        List<BrowserStep> all = new ArrayList<>();
        for (PlanStep step : steps) all.addAll(step.statements());
        return all;
    }
}
