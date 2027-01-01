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
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.prompt.PageChanges;
import org.jtools.jtests.core.prompt.QuestionPrompt;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;

/**
 * The expected result JTests writes itself for a step that types, chooses or ticks, when nothing else came on the
 * page or the model finds none that holds: the field holds what the step put in it. Such a step often changes nothing else on the page, which leaves a
 * model nothing to check, and the page's texts do not show what a field holds.
 */
final class FieldCheck {

    private FieldCheck() {}

    /**
     * The check of what that step put in its field, said in the request's language; null for a step that puts nothing
     * in one, or puts the site's login or a password: a check that fails says what it expected.
     */
    static BrowserStep of(BrowserStep step, Browser browser, String request) throws BrowserException {
        StepAction check = switch (step.action()) {
            case FILL -> StepAction.EXPECT_VALUE;
            case SELECT -> StepAction.EXPECT_SELECTED;
            case TICK -> StepAction.EXPECT_TICKED;
            case UNTICK -> StepAction.EXPECT_UNTICKED;
            default -> null;
        };
        if (check == null || step.target() == null) return null;
        String value = check.needsValue() ? step.value() : null;
        if (check.needsValue() && (value == null || value.isBlank() || BrowserStep.holdsAPlaceholder(value.replace(BrowserStep.RUN, "")) || browser.kindOf(step.target()).type().equals("password"))) return null;
        return new BrowserStep(check, step.target(), value, caption(check, value, QuestionPrompt.isFrench(request)));
    }

    /** A field in the page's tree, as {@link PageChanges} tells its lines. */
    private static final Pattern FIELD = Pattern.compile("'?(?:textbox|searchbox|spinbutton|combobox|checkbox|switch)\\b.*");
    /** What a choice moves with it: the option that was chosen, the radio button that was ticked. */
    private static final Pattern CHOICE = Pattern.compile("'?(?:option|radio)\\b.*");

    /**
     * Whether the step's field is all that is new on the page, figures that move by themselves aside: that it holds what
     * the step put in it is then all there is to check, and no model needs asking. What went away with it — a list a
     * ticked box hides — does not count: a model is asked for a check of what the page shows.
     */
    static boolean isAllThatCame(String before, String after) {
        if (before == null) return false;
        List<String> came = asideFigures(PageChanges.gone(after, before), PageChanges.gone(before, after));
        return !came.isEmpty() && isOneField(came);
    }

    private static boolean isOneField(List<String> lines) {
        return lines.stream().allMatch(line -> FIELD.matcher(line).matches() || CHOICE.matcher(line).matches())
                && lines.stream().filter(line -> FIELD.matcher(line).matches()).count() <= 1;
    }

    /** These lines without those the others have but for their figures; a field's are kept: "0" typed over is a change. */
    private static List<String> asideFigures(List<String> lines, List<String> others) {
        Set<String> plain = others.stream().map(FieldCheck::withoutFigures).collect(Collectors.toSet());
        return lines.stream().filter(line -> FIELD.matcher(line).matches() || !plain.contains(withoutFigures(line))).toList();
    }

    private static String withoutFigures(String line) { return line.replaceAll("\\d+(?:[.,]\\d+)*", "0"); }

    private static String caption(StepAction check, String value, boolean french) {
        String shown = value == null ? "" : value.length() > MOST_SHOWN ? value.substring(0, MOST_SHOWN) + "…" : value;
        return switch (check) {
            case EXPECT_VALUE -> french ? "Vérifier que le champ contient « " + shown + " »." : "Check the field holds “" + shown + "”.";
            case EXPECT_SELECTED -> french ? "Vérifier que « " + shown + " » est choisi." : "Check “" + shown + "” is chosen.";
            case EXPECT_TICKED -> french ? "Vérifier que la case est cochée." : "Check the box is ticked.";
            default -> french ? "Vérifier que la case n’est pas cochée." : "Check the box is not ticked.";
        };
    }

    /** The most of a value a caption repeats: a long comment is in the check, whole. */
    private static final int MOST_SHOWN = 80;
}
