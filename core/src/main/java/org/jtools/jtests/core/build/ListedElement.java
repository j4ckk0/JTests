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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jtools.jtests.core.build.chat.StepWords;
import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.InvalidStepException;
import org.jtools.jtests.core.step.NextStep;
import org.jtools.jtests.core.step.Target;

/**
 * The element of the page's list a model means by a name the browser finds nowhere, or several times: the list names
 * elements as the page shows them — in the capitals a style sheet writes, without the character an icon adds —, where
 * the browser wants the exact name, and a name alone does not say which of fifteen "Add to Basket" is meant. The model
 * answered what it read: JTests finds the element it read, by its place in the list.
 */
final class ListedElement {

    /** A line of the list: its role, its name, and the item it belongs to when several share its name. */
    private static final Pattern LINE = Pattern.compile("(?:- )?(\\S+) \"(.*?)\"(?: css=.*?)?(?: \\(of \"(.*)\"\\))?");

    private ListedElement() {}

    /**
     * The step, on the element listed under its target's name when the target does not find one alone: the only one of
     * that name, else the one whose item has the most of the request's words. As it was when no single element is meant,
     * and always for a check: a text the page does not show may be the defect the test is there to find.
     */
    static NextStep named(NextStep next, String elements, String request, Browser browser, UnaryOperator<String> scrub)
            throws InvalidStepException, BrowserException {
        if (!(next instanceof NextStep.Proposed(BrowserStep step)) || step.target() == null || step.action().isCheck()) return next;
        Target target = step.target();
        if (target.kind() == Target.Kind.CSS || target.kind() == Target.Kind.TEST_ID || StepAsker.counted(target, browser) == 1) return next;
        int number = numberOf(target, elements, request);
        Target listed = number == 0 ? null : browser.listed(number);
        if (listed == null) return next;
        return new NextStep.Proposed(new BrowserStep(step.action(), new Target(listed.kind(), listed.role(), scrub.apply(listed.text())),
                step.value(), step.caption()));
    }

    /** The number, from 1, of the line of the element meant; 0 when none is, or several are as likely. */
    static int numberOf(Target target, String elements, String request) {
        String[] lines = elements.split("\n");
        List<Integer> alike = new ArrayList<>();
        List<String> items = new ArrayList<>();
        for (int i = 0; i < lines.length; i++) {
            Matcher line = LINE.matcher(lines[i].strip());
            if (!line.matches() || !plain(line.group(2)).equals(plain(target.text()))) continue;
            if (target.kind() == Target.Kind.ROLE && !target.role().equals(line.group(1))) continue;
            alike.add(i + 1);
            items.add(line.group(3) == null ? "" : line.group(3));
        }
        if (plain(target.text()).isEmpty()) return 0;
        if (alike.size() == 1) return alike.getFirst();
        List<String> asked = StepWords.words(request);
        int best = 0;
        long most = 0;
        for (int i = 0; i < alike.size(); i++) {
            long shared = StepWords.words(items.get(i)).stream().distinct().filter(word -> StepWords.shares(asked, List.of(word))).count();
            if (shared > most) best = alike.get(i);
            else if (shared == most) best = 0;
            most = Math.max(most, shared);
        }
        return best;
    }

    /** A name as a person compares it: whatever its case, its spaces and the signs around it. */
    private static String plain(String name) {
        return name.replaceAll("\\s+", " ").replaceAll("^[^\\p{L}\\p{N}]+|[^\\p{L}\\p{N}]+$", "").toLowerCase(Locale.ROOT);
    }
}
