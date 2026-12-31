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
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jtools.jtests.core.build.chat.StepWords;
import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.InvalidStepException;
import org.jtools.jtests.core.step.NextStep;
import org.jtools.jtests.core.step.StepAction;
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

    /**
     * A line of the list copied as the target's text: {@code button 'Add to Basket' (of 'Banana Juice')}, its role and
     * its item there or not.
     */
    private static final Pattern COPIED = Pattern.compile("(?:- )?(?:([a-z]+) )?[\"'](.+?)[\"'](?: css=.*?)?(?: \\(of [\"'](.+?)[\"']?\\)?)?|(.+?) \\(of [\"'](.+?)[\"']?\\)?");
    private static final Pattern LABELLED = Pattern.compile("(button)?\\[aria-label=[\"'](.+?)[\"']]");
    /** What a click presses: a page draws a link as a button and a button as a link, and a model takes one for the other. */
    private static final Set<String> PRESSED = Set.of("link", "button");

    private ListedElement() {}

    /**
     * The step, on the element listed under its target's name when the target does not find one alone: the only one of
     * that name, else the one whose item has the most of the request's words. As it was when no single element is meant,
     * and always for a check: a text the page does not show may be the defect the test is there to find.
     */
    static NextStep named(NextStep next, String elements, String tree, String request, Browser browser, UnaryOperator<String> scrub)
            throws InvalidStepException, BrowserException {
        if (!(next instanceof NextStep.Proposed(BrowserStep step)) || step.target() == null || step.action().isCheck()) return next;
        int number = copied(step.target(), elements);
        if (number == 0) {
            Target target = labelled(step.target());
            if (target.kind() == Target.Kind.CSS || target.kind() == Target.Kind.TEST_ID || StepAsker.counted(step.target(), browser) == 1) return next;
            number = numberOf(target, elements, request);
            if (number == 0 && step.action() == StepAction.CLICK && target.kind() == Target.Kind.ROLE && PRESSED.contains(target.role())) {
                number = numberOf(Target.role(target.role().equals("link") ? "button" : "link", target.text()), elements, request);
            }
        }
        if (number == 0 && step.action() == StepAction.FILL && StepAsker.counted(step.target(), browser) == 0) number = namelessField(step.target(), elements, tree);
        Target listed = number == 0 ? null : browser.listed(number);
        if (listed == null) return next;
        return new NextStep.Proposed(new BrowserStep(step.action(), new Target(listed.kind(), listed.role(), scrub.apply(listed.text())),
                step.value(), step.caption()));
    }

    /**
     * The number of the page's only text field without a name, when the target is the text it shows while it is empty —
     * "Any thoughts…", which a page may write in the field itself, where a browser finds no name; 0 otherwise.
     */
    static int namelessField(Target target, String elements, String tree) {
        String[] lines = elements.split("\n");
        int number = 0;
        for (int i = 0; i < lines.length; i++) {
            Matcher line = LINE.matcher(lines[i].strip());
            if (!line.matches() || !line.group(1).equals("textbox") || !line.group(2).isBlank()) continue;
            if (number != 0) return 0;
            number = i + 1;
        }
        if (number == 0 || plain(target.text()).isEmpty()) return 0;
        int field = -1;
        for (String line : tree.split("\n")) {
            int indent = line.length() - line.stripLeading().length();
            if (line.strip().equals("- textbox:")) field = indent;
            else if (field >= 0 && indent <= field) field = -1;
            else if (field >= 0 && plain(line.substring(line.indexOf(": ") + 1)).equals(plain(target.text()))) return number;
        }
        return 0;
    }

    /** A selector that says no more than a label — {@code button[aria-label="Add to Basket"]} —, as that name: several may have it. */
    private static Target labelled(Target target) {
        Matcher label = LABELLED.matcher(target.text());
        return target.kind() != Target.Kind.CSS || !label.matches() ? target
                : label.group(1) == null ? Target.of(Target.Kind.TEXT, label.group(2)) : Target.role("button", label.group(2));
    }

    /** The number of the line the target's text copies, its item told; 0 when it copies none, or one that several lines are. */
    static int copied(Target target, String elements) {
        Matcher copy = COPIED.matcher(target.text().strip());
        if (!copy.matches()) return 0;
        String role = copy.group(1), name = copy.group(2) == null ? copy.group(4) : copy.group(2);
        String item = copy.group(2) == null ? copy.group(5) : copy.group(3);
        if (role == null && item == null) return 0;
        String[] lines = elements.split("\n");
        int number = 0;
        for (int i = 0; i < lines.length; i++) {
            Matcher line = LINE.matcher(lines[i].strip());
            if (!line.matches() || !plain(line.group(2)).equals(plain(name)) || role != null && !role.equals(line.group(1))) continue;
            if (item != null && (line.group(3) == null || !plain(line.group(3)).equals(plain(item)))) continue;
            if (number != 0) return 0;
            number = i + 1;
        }
        return number;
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
