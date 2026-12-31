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

import java.util.Set;
import java.util.regex.Pattern;

import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.port.Browser.ElementKind;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.InvalidStepException;
import org.jtools.jtests.core.step.NextStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;

/**
 * Whether an element takes the action a model answers for it. Without this the browser fails once the step is played,
 * and the request stops there; refused here, the model is asked again, told what the element is and what fits it. Only
 * what the browser would refuse is refused, and a click on a list of choices, which chooses nothing.
 */
final class FittingAction {

    /** The input types no text goes in. */
    private static final Set<String> NO_TEXT = Set.of("checkbox", "radio", "button", "submit", "reset", "image", "file", "hidden");

    /** Roles a page may give a tick to, though a click is what they mostly take. */
    private static final Set<String> ALSO_TICKED = Set.of("option", "treeitem");

    /** Words that ask for a click, in English or in French. */
    private static final Pattern CLICK_ASKED = Pattern.compile("(?iu)(?<!\\p{L})(clic|cliqu|tap(?!e)|press|appu)");

    /** A value to type, in a request: "every 120 seconds", "at 08:30", "write “Dentist”". */
    private static final Pattern VALUE_GIVEN = Pattern.compile("(?U)(?<![\\p{L}\\p{N}])\\d|\"[^\"]+\"|“[^”]+”|«[^»]+»");

    private FittingAction() {}

    /**
     * Refuses the action when the one element the target finds does not take it; an element of an unknown kind takes any.
     * When a check is what the request asks for ({@code checkAsked}), the check is told first: told that a link takes a
     * click, a model clicks it.
     */
    static void check(StepAction action, Target target, Browser browser, boolean checkAsked) throws InvalidStepException, BrowserException {
        if (action != StepAction.CLICK && action != StepAction.FILL && action != StepAction.SELECT && action != StepAction.TICK
                && action != StepAction.UNTICK) return;
        ElementKind kind = browser.kindOf(target);
        if (kind.equals(ElementKind.UNKNOWN)) return;
        String why = switch (action) {
            case CLICK -> isList(kind) ? "a click chooses nothing in it" : "";
            case FILL -> takesText(kind) ? "" : "no text can be typed in it";
            case SELECT -> isList(kind) ? "" : "it has no option to select";
            case TICK -> isBox(kind) || ALSO_TICKED.contains(kind.role()) ? "" : "it cannot be ticked";
            case UNTICK -> !isBox(kind) && !ALSO_TICKED.contains(kind.role()) ? "it cannot be unticked"
                    : isRadio(kind) ? "it is unticked only by ticking another one" : "";
            default -> "";
        };
        if (why.isEmpty()) return;
        String misfit = "\"" + action.jsonName() + "\" does not fit " + target.describe() + ", which is " + named(kind) + ": " + why + ". ";
        throw new InvalidStepException(misfit + (checkAsked ? "The request asks to verify something: answer expect_visible or expect_text."
                : fitting(kind) + " If the request asks to verify something, answer expect_visible or expect_text."));
    }

    /**
     * The step, a click on a text field made the typing it stands for when the model gives with it a value the request
     * holds: "change the phone number to 6085550000". Not when the request asks for a click.
     */
    static NextStep typing(NextStep next, String value, String request, Browser browser) throws BrowserException {
        if (!(next instanceof NextStep.Proposed(BrowserStep step)) || step.action() != StepAction.CLICK || step.target() == null
                || value.isEmpty() || CLICK_ASKED.matcher(request).find()
                || !Pattern.compile("(?iu)(?<![\\p{L}\\p{N}])" + Pattern.quote(value) + "(?![\\p{L}\\p{N}])").matcher(request).find()
                || browser.count(step.target()) != 1 || !takesText(browser.kindOf(step.target()))) return next;
        return new NextStep.Proposed(new BrowserStep(StepAction.FILL, step.target(), value, step.caption()));
    }

    /**
     * Whether the step clicks a text field while the request gives what to type there — a figure, a text between quotes
     * — and asks for no click.
     */
    static boolean clicksWhereItTypes(BrowserStep step, String request, Browser browser) throws BrowserException {
        return step.action() == StepAction.CLICK && step.target() != null && VALUE_GIVEN.matcher(request).find() && !CLICK_ASKED.matcher(request).find()
                && takesText(browser.kindOf(step.target()));
    }

    private static boolean isList(ElementKind kind) { return kind.tag().equals("select"); }

    private static boolean takesText(ElementKind kind) {
        return kind.editable() || kind.tag().equals("textarea") || kind.tag().equals("input") && !NO_TEXT.contains(kind.type());
    }

    private static boolean isRadio(ElementKind kind) { return kind.tag().equals("input") && kind.type().equals("radio"); }

    private static boolean isBox(ElementKind kind) {
        return kind.tag().equals("input") && (kind.type().equals("checkbox") || kind.type().equals("radio"))
                || StepAsker.TICKABLE.contains(kind.role());
    }

    /** The element as the model is told it. */
    private static String named(ElementKind kind) {
        if (isList(kind)) return "a list of choices";
        if (isBox(kind)) return isRadio(kind) ? "a radio button" : "a box to tick";
        if (takesText(kind)) return "a text field";
        if (kind.tag().equals("a") || kind.role().equals("link")) return "a link";
        if (kind.tag().equals("button") || kind.tag().equals("input") || kind.role().equals("button")) return "a button";
        return "neither a field nor a list";
    }

    /** What does fit the element. */
    private static String fitting(ElementKind kind) {
        if (isList(kind)) return "Answer \"select\", its value one of the list's options.";
        if (isBox(kind)) return isRadio(kind) ? "Answer \"tick\" on the one to choose." : "Answer \"tick\" or \"untick\".";
        if (takesText(kind)) return "Answer \"fill\", its value the text to type.";
        return "Answer \"click\" to press it, or name the element that takes a value.";
    }
}
