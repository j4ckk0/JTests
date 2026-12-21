package org.jtools.jtests.core.variant;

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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.port.Browser.FieldLimits;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.StepParser;
import org.jtools.jtests.core.variant.LimitValues.LimitValue;

/**
 * The variants of a test that type limit values ({@link LimitValues}): for each step that types in a field or chooses
 * in a list, one test per value, the base's plan with that step's value alone changed — its login, its other steps and
 * their checks as they are. Never a step whose value holds the login ({@code {{username}}}, {@code {{password}}}).
 */
public final class LimitVariants {

    /** A variant: its class name, the step it changes (its number), the value it types there and what that tries. */
    public record Variant(String className, int stepNumber, LimitValue value, TestPlan plan) {}

    private LimitVariants() {}

    /**
     * The variants of {@code base}, its fields' limits by step number, as the base's play read them just before each
     * step: a step with none read is left as it is. Each named by what it tries ({@link #nameOf}).
     */
    public static List<Variant> of(TestPlan base, Map<Integer, FieldLimits> limits) {
        List<Variant> variants = new ArrayList<>();
        for (int index = 0; index < base.steps().size(); index++) {
            int number = base.stepNumber(index);
            BrowserStep action = base.steps().get(index).action();
            FieldLimits field = limits.get(number);
            if (field == null || !(action.action() == StepAction.FILL || action.action() == StepAction.SELECT) || action.value().contains("{{")) continue;
            for (LimitValue value : LimitValues.of(field, action.value())) {
                // a value longer than a plan holds — a field that allows 5,000 characters — is never tried
                if (value.value().length() > StepParser.MAX_VALUE) continue;
                // a list's other option is chosen, never typed; a field's value is typed, never chosen
                if ((action.action() == StepAction.SELECT) != (value.kind() == LimitValues.Kind.OTHER_OPTION)) continue;
                String name = nameOf(base.className(), number, value.kind(), variants);
                variants.add(new Variant(name, number, value, withValue(base, index, value.value(), name)));
            }
        }
        return variants;
    }

    /**
     * A variant's name, said by what it tries — {@code PayRentStep3Max}, {@code PayRentStep2OtherOption2} for the
     * second of its kind there —, never by its place among the others: kept as a test, it is the same variant when the
     * test or its fields have changed since.
     */
    static String nameOf(String base, int number, LimitValues.Kind kind, List<Variant> before) {
        StringBuilder words = new StringBuilder();
        for (String word : kind.name().split("_")) words.append(word.charAt(0)).append(word.substring(1).toLowerCase(java.util.Locale.ROOT));
        String name = base + "Step" + number + words;
        int same = (int) before.stream().filter(variant -> variant.stepNumber() == number && variant.value().kind() == kind).count();
        return same == 0 ? name : name + (same + 1);
    }

    /** The base's plan, the step at {@code index} typing or choosing {@code value} instead, named {@code name}. */
    static TestPlan withValue(TestPlan base, int index, String value, String name) {
        List<PlanStep> steps = new ArrayList<>(base.steps());
        PlanStep step = steps.get(index);
        BrowserStep action = step.action();
        steps.set(index, new PlanStep(new BrowserStep(action.action(), action.target(), value, captionFor(action, value)), step.expected()));
        return new TestPlan(name, base.request(), base.url(), base.origin(), base.loginSteps(), base.loginByHand(), base.start(), steps);
    }

    /** "Type the reference → “aaaaaaaaaaaaaaaaaaaa…” (19 characters)", "… → (empty)": what the step does now, as the list shows it. */
    static String captionFor(BrowserStep action, String value) {
        String shown = value.length() > 24 ? value.substring(0, 20) + "…" : value;
        String added = value.isEmpty() ? " → (empty)" : " → “" + shown + "”" + (value.length() > 24 ? " (" + value.length() + " characters)" : "");
        // within the length a plan's caption may have: the step's own words cut, never what the variant tries
        String caption = action.caption();
        int room = StepParser.MAX_CAPTION - added.length();
        return (caption.length() > room ? caption.substring(0, room - 1) + "…" : caption) + added;
    }
}
