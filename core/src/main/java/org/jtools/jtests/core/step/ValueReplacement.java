package org.jtools.jtests.core.step;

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

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A value the user asked to replace throughout a test — "use 'Earl Grey' instead of 'Tea'" —, replaced in a step where it
 * stands for that value: what it types, chooses or checks, and its explanation.
 */
public final class ValueReplacement {

    private ValueReplacement() {}

    /**
     * The step with the value replaced where it types, chooses or checks it — a check's text on the page too, "Order
     * saved: Tea" —, and in its explanation: whole words only, never inside a stand-in for the login. What an action
     * clicks is left as it was. A date said as a person writes it, 14/04/2027, is also the 2027-04-14 a date field holds.
     */
    public static BrowserStep replaced(BrowserStep step, String from, String to) {
        boolean hasValue = step.action() == StepAction.FILL || step.action() == StepAction.SELECT || step.action() == StepAction.EXPECT_TEXT
                || step.action() == StepAction.EXPECT_VALUE || step.action() == StepAction.EXPECT_TITLE || step.action() == StepAction.EXPECT_SELECTED;
        String value = hasValue && step.value() != null ? words(step.value(), from, to) : step.value(), caption = words(step.caption(), from, to);
        if (value != null && (step.action() == StepAction.FILL || step.action() == StepAction.EXPECT_VALUE)) {
            Matcher held = FIELD_DATE.matcher(value);
            if (held.find() && value.equals(step.value())) {
                String now = dateInstead(held.group(), from, to);
                value = held.replaceFirst(Matcher.quoteReplacement(now));
                if (!now.equals(held.group())) caption = words(caption, held.group(), now);
            }
        }
        Target target = step.target();
        // what finds a field is no text of the page: the field stays the one the step fills
        if (step.action().isCheck() && !step.action().isOfAField() && target != null && (target.kind() != Target.Kind.CSS || target.text().startsWith(Target.SHOWS_TEXT))
                && target.kind() != Target.Kind.TEST_ID) {
            target = new Target(target.kind(), target.role(), words(target.text(), from, to));
        }
        return new BrowserStep(step.action(), target, value, caption);
    }

    /** The date a date field holds, alone or before a time; and one in figures, the year last. */
    private static final Pattern FIELD_DATE = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}(?=$|[T ])"), FIGURES = Pattern.compile("(\\d{1,2})([/.-])(\\d{1,2})\\2(\\d{4})");

    /**
     * The date to hold instead of {@code held}, when {@code from} is that date in figures: {@code to} read in the order
     * {@code from} was, the day or the month first; as it is said when that makes no date, or the order is not known,
     * the field then telling what it takes.
     */
    private static String dateInstead(String held, String from, String to) {
        boolean dayFirst = held.equals(date(from, true)), monthFirst = held.equals(date(from, false));
        if (!dayFirst && !monthFirst) return held;
        String byDay = date(to, true), byMonth = date(to, false);
        if (dayFirst && monthFirst && byDay != null && byMonth != null && !byDay.equals(byMonth)) return to;
        String read = dayFirst && byDay != null || byMonth == null ? byDay : byMonth;
        return read == null ? to : read;
    }

    /** A date in figures as a date field holds it; null when there is no such day. */
    private static String date(String written, boolean dayFirst) {
        Matcher figures = FIGURES.matcher(written.strip());
        if (!figures.matches()) return null;
        int first = Integer.parseInt(figures.group(1)), second = Integer.parseInt(figures.group(3));
        try {
            return LocalDate.of(Integer.parseInt(figures.group(4)), dayFirst ? second : first, dayFirst ? first : second).toString();
        } catch (DateTimeException noSuchDay) {
            return null;
        }
    }

    /** A stand-in in a step: {{username}}, {{password}}, {{run}}. */
    private static final Pattern STAND_IN = Pattern.compile("\\{\\{[^}]*}}");

    /**
     * The text with every whole word {@code from} — not "1" in "10" — as {@code to}, its case aside: "backpack" replaces
     * the "Backpack" of "Blue Backpack". Where the text's case differs from {@code from}'s, {@code to} takes it on —
     * "Blue Fleece jacket" —; the stand-ins for the login are left whole.
     */
    public static String words(String text, String from, String to) {
        Pattern word = Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(from) + "(?![\\p{L}\\p{N}])", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
        StringBuilder out = new StringBuilder();
        Matcher stand = STAND_IN.matcher(text);
        int at = 0;
        while (stand.find()) {
            out.append(replacedIn(text.substring(at, stand.start()), word, from, to)).append(stand.group());
            at = stand.end();
        }
        return out.append(replacedIn(text.substring(at), word, from, to)).toString();
    }

    private static String replacedIn(String text, Pattern word, String from, String to) {
        Matcher found = word.matcher(text);
        StringBuilder out = new StringBuilder();
        while (found.find()) found.appendReplacement(out, Matcher.quoteReplacement(inTheCaseOf(found.group(), from, to)));
        return found.appendTail(out).toString();
    }

    /** {@code to}, in the case the text gives the word that {@code from} names: as typed where the text is as typed. */
    private static String inTheCaseOf(String found, String from, String to) {
        if (found.equals(from) || to.isEmpty()) return to;
        if (found.length() > 1 && found.equals(found.toUpperCase(Locale.ROOT)) && !from.equals(from.toUpperCase(Locale.ROOT))) {
            return to.toUpperCase(Locale.ROOT);
        }
        boolean upperFound = Character.isUpperCase(found.codePointAt(0)), upperFrom = Character.isUpperCase(from.codePointAt(0));
        if (upperFound == upperFrom) return to;
        String first = new String(Character.toChars(to.codePointAt(0)));
        return (upperFound ? first.toUpperCase(Locale.ROOT) : first.toLowerCase(Locale.ROOT)) + to.substring(first.length());
    }
}
