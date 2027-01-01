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
import java.util.List;
import java.util.Locale;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.InvalidStepException;
import org.jtools.jtests.core.step.StepAction;

/**
 * What a model means to choose in a list: the option it names in other words — "DNS monitor" for "DNS" —, or writes as
 * a text to type. An option the list does not have would hold the browser until its time runs out.
 */
final class ListChoice {

    /** How many of its options a list is told by: beyond, the first ones say what it holds. */
    private static final int TOLD = 30;

    private ListChoice() {}

    /**
     * The step, made the choice of the one option its value names; as it is when it chooses in no list, or in one whose
     * options cannot be read. A choice of an option the list does not have is refused, its options told.
     *
     * @param scrub takes the site's login out of the options, which the model and the test are told
     */
    static BrowserStep of(BrowserStep step, Browser browser, UnaryOperator<String> scrub) throws InvalidStepException, BrowserException {
        if (step.action() != StepAction.SELECT && step.action() != StepAction.FILL || step.target() == null || step.value() == null
                || step.value().isBlank() || BrowserStep.holdsAPlaceholder(step.value())) return step;
        if (AnswerCheck.counted(step.target(), browser) != 1 || !FittingAction.isList(browser.kindOf(step.target()))) return step;
        List<String> options;
        try {
            options = browser.limits(step.target()).options().stream().map(scrub).map(String::strip).filter(option -> !option.isEmpty()).distinct().toList();
        } catch (BrowserException unreadable) {
            return step;
        }
        if (options.isEmpty()) return step;
        String value = step.value().strip();
        // the browser wants the option as the list writes it, capitals included
        String option = options.contains(value) ? value : options.stream().filter(value::equalsIgnoreCase).findFirst().orElseGet(() -> named(value, options));
        if (option != null) return new BrowserStep(StepAction.SELECT, step.target(), option, step.caption());
        if (step.action() == StepAction.FILL) return step;
        throw new InvalidStepException("The list " + step.target().describe() + " has no option \"" + value + "\". Its options: "
                + String.join(", ", options.subList(0, Math.min(TOLD, options.size()))) + (options.size() > TOLD ? "…" : "")
                + ". Answer one of them, exactly as written.");
    }

    /** The only option that has the value in it, or that the value has in it, as whole words; null when none or several. */
    private static String named(String value, List<String> options) {
        List<String> having = options.stream().filter(option -> holds(option, value)).toList();
        if (having.isEmpty()) having = options.stream().filter(option -> holds(value, option)).toList();
        return having.size() == 1 ? having.getFirst() : null;
    }

    private static boolean holds(String text, String words) {
        return Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(words.toLowerCase(Locale.ROOT)) + "(?![\\p{L}\\p{N}])")
                .matcher(text.toLowerCase(Locale.ROOT)).find();
    }
}
