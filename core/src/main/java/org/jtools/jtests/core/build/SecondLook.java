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
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.UnaryOperator;

import org.jtools.jtests.core.build.chat.StepWords;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.port.Browser.PageSnapshot;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;

/**
 * A step that can be shown and is likely not the one asked for: why, said to the model, which is asked again. Once for
 * a step: words are counted here, where the model reads the page, so the step it answers next is taken.
 */
final class SecondLook {

    private SecondLook() {}

    /**
     * Why to ask again: the step leads to the page the browser is on, clicks a field where the request gives what to
     * type, fills another field than the one the request names, or acts on an element that has none of the request's
     * words while others, or a list's options, have some. Empty to take the step.
     *
     * @param words     the request's words, in its English too when the model gave it
     * @param begun     whether a step was added for the request already: only its first one is judged by its words
     * @param small     whether the model is a small one, which leaves the page where the request gives a value to put in it
     * @param scrub     takes the site's login out of what is read of the page here: it is told to the model
     * @param firstPage the test's first page: going back there is a step, even from there
     */
    static String at(BrowserStep step, String words, String goal, boolean begun, boolean small, PageSnapshot page, String firstPage, Browser browser, UnaryOperator<String> scrub) throws BrowserException {
        if (leadsHere(step, page.ariaTree(), page.url()) && !PageAddresses.samePage(page.url(), firstPage) && !PageAddresses.RELOAD.matcher(goal).find()) {
            return "The browser is on that page already: this step changes nothing. When the request means something else, answer the step that "
                    + "leads there: a tab, a button or a link of this page, whose name may be in another language than the request, or another "
                    + "page. When it is this page that the request asks for, answer the same step again." + told(words, step, page.elements(), browser, scrub);
        }
        if (FittingAction.clicksWhereItTypes(step, goal, browser)) {
            return "A click types nothing in " + step.target().describe() + ", a text field: answer \"fill\" on it, its value what the request gives.";
        }
        String named = NamedField.insteadOf(step, words, page.elements());
        if (!named.isEmpty()) {
            return "The request names the field " + named + ", not " + step.target().describe()
                    + ": fill that one, with the value the request gives, written exactly as in it.";
        }
        // "order some tea": the field its value goes in, then "Save", have none of the words, and are right
        if (begun || typesWhatIsAsked(step, goal) || !hasNone(step, words, page.elements()) || WordsOnThePage.hasAsWritten(step, words, page.elements())) return "";
        // a page gone to is judged by its address, and a check by what it says: only what a list offers tells of another step
        boolean leaves = step.action() == StepAction.NAVIGATE && !(small && FittingAction.VALUE_GIVEN.matcher(goal).find());
        String told = leaves ? toldOf(WordsOnThePage.options(words, page.elements(), browser, scrub)) : told(words, step, page.elements(), browser, scrub);
        return told.isEmpty() ? "" : "This step (" + step.describe() + ") has none of the request's words." + told
                + " When none of them does what the request asks, answer the same step again.";
    }

    private static boolean typesWhatIsAsked(BrowserStep step, String goal) {
        return step.action() == StepAction.FILL && step.value() != null && !step.value().isBlank()
                && goal.toLowerCase(Locale.ROOT).contains(step.value().strip().toLowerCase(Locale.ROOT));
    }

    /** Whether what a step acts on, goes to or checks has none of the request's words. */
    private static boolean hasNone(BrowserStep step, String words, String elements) {
        return switch (step.action()) {
            case CLICK, FILL -> !WordsOnThePage.unnamed(step, words, elements).isEmpty();
            case NAVIGATE -> !PageAddresses.namesThePage(words, step.value());
            case EXPECT_VISIBLE, EXPECT_TEXT -> step.target() != null && step.target().kind() != Target.Kind.CSS && step.target().kind() != Target.Kind.TEST_ID
                    && !StepWords.words(words).isEmpty()
                    && !StepWords.shares(StepWords.words(words), StepWords.words(step.target().text() + " " + (step.value() == null ? "" : step.value())));
            default -> false;
        };
    }

    /** What the page has of the request's words, as a sentence for the model; empty when it has none. */
    static String told(String words, BrowserStep step, String elements, Browser browser, UnaryOperator<String> scrub) {
        List<String> found = new ArrayList<>(WordsOnThePage.options(words, elements, browser, scrub));
        List<String> value = step.value() == null || step.action() != StepAction.FILL || BrowserStep.holdsAPlaceholder(step.value()) ? List.of() : StepWords.each(step.value());
        found.addAll(WordsOnThePage.elements(words, value, elements));
        return toldOf(found);
    }

    private static String toldOf(List<String> found) {
        return found.isEmpty() ? "" : " Elements of this page have some of the request's words: " + String.join("; ", found) + ".";
    }

    /** Whether a step leads to the page the browser is on: a navigate to its address, a click on a link to it, as the snapshot tells it. */
    static boolean leadsHere(BrowserStep step, String tree, String currentUrl) {
        if (step.action() == StepAction.NAVIGATE) return PageAddresses.samePage(step.value(), currentUrl);
        if (step.action() != StepAction.CLICK || step.target() == null || step.target().text() == null) return false;
        Target target = step.target();
        if (target.kind() != Target.Kind.TEXT && !(target.kind() == Target.Kind.ROLE && "link".equals(target.role()))) return false;
        String[] lines = tree.split("\n");
        boolean found = false;
        for (int i = 0; i + 1 < lines.length; i++) {
            if (!lines[i].strip().startsWith("- link \"" + target.text() + "\"")) continue;
            String address = lines[i + 1].strip();
            if (!address.startsWith("- /url: ") || !PageAddresses.samePage(address.substring("- /url: ".length()), currentUrl)) return false;
            found = true;
        }
        return found;
    }
}
