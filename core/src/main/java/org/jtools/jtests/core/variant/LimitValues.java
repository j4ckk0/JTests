package org.jtools.jtests.core.variant;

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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import org.jtools.jtests.core.port.Browser.FieldLimits;

/**
 * The values a variant of a test types in a field instead of the one the test types: at the field's limits, as the
 * page itself states them, and just past them — the longest text it allows and one more character, its minimum and
 * one step below — and the values a site often trips on: nothing, spaces, accents, quotes, a wrong format. Worked out
 * here, with no model: the same field gets the same values every time. Never for a secret field (a password, a
 * one-time code, a card's number, a file), nor the value the test types already.
 */
public final class LimitValues {

    /** What a value tries. Each is said in the page's words by its name. */
    public enum Kind {
        EMPTY, SPACES, SHORTEST, TOO_SHORT, LONGEST, TOO_LONG, VERY_LONG, ACCENTS, QUOTES,
        MIN, BELOW_MIN, MAX, ABOVE_MAX, ZERO, NEGATIVE, OFF_STEP, WRONG_FORMAT, OTHER_OPTION;

        /** Its name as the API and a variant's class name say it: {@code above_max}. */
        public String key() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    /** One value to try, and what it tries. */
    public record LimitValue(Kind kind, String value) {}

    /** A text long enough to show a field with no limit of its own that takes anything. */
    static final int VERY_LONG = 1000;

    /** Letters a site's encoding may lose: accents, another script, an emoji. */
    static final String ACCENTS = "Éloïse Ñúñez 日本 😀";
    /** Quotes and marks a page may write back unescaped. */
    static final String QUOTES = "<b>O'Brien & \"Co\"</b>";
    /** The same marks, for a field that takes fewer characters. */
    static final String SHORT_QUOTES = "O'Brien & \"Co\"";
    /** How many of a list's other options are tried. */
    static final int OPTIONS = 3;

    private LimitValues() {}

    /** The values to try in that field, the test typing {@code typed} there now, in the order a person would try them. */
    public static List<LimitValue> of(FieldLimits field, String typed) {
        if (field.secret()) return List.of();
        List<LimitValue> values = switch (field.control()) {
            case "combobox", "listbox" -> options(field, typed);
            case "checkbox", "radio", "switch", "button", "link", "element" -> List.of();
            default -> switch (field.type()) {
                case "number", "range" -> numbers(field);
                case "date" -> dates(field);
                case "email" -> List.of(new LimitValue(Kind.EMPTY, ""), new LimitValue(Kind.WRONG_FORMAT, "test@"),
                        new LimitValue(Kind.WRONG_FORMAT, "test.example.com"), new LimitValue(Kind.SPACES, " test@example.com "));
                case "url" -> List.of(new LimitValue(Kind.EMPTY, ""), new LimitValue(Kind.WRONG_FORMAT, "not an address"));
                case "tel" -> List.of(new LimitValue(Kind.EMPTY, ""), new LimitValue(Kind.WRONG_FORMAT, "abc"),
                        new LimitValue(Kind.VERY_LONG, "0".repeat(40)));
                case "", "textarea" -> texts(field);
                // a time, a month, a colour…: a value the browser's own control may refuse to take
                default -> List.of(new LimitValue(Kind.EMPTY, ""));
            };
        };
        // once each, never the value the test types already
        Set<String> seen = new LinkedHashSet<>();
        return values.stream().filter(value -> !value.value().equals(typed) && seen.add(value.value())).toList();
    }

    private static List<LimitValue> texts(FieldLimits field) {
        List<LimitValue> values = new ArrayList<>();
        values.add(new LimitValue(Kind.EMPTY, ""));
        values.add(new LimitValue(Kind.SPACES, "   "));
        if (field.minLength() > 1) {
            values.add(new LimitValue(Kind.SHORTEST, "a".repeat(field.minLength())));
            values.add(new LimitValue(Kind.TOO_SHORT, "a".repeat(field.minLength() - 1)));
        }
        if (field.maxLength() >= 0) {
            values.add(new LimitValue(Kind.LONGEST, "a".repeat(field.maxLength())));
            values.add(new LimitValue(Kind.TOO_LONG, "a".repeat(field.maxLength() + 1)));
        } else {
            values.add(new LimitValue(Kind.VERY_LONG, "a".repeat(VERY_LONG)));
        }
        // within the field's length: a value it cuts tries nothing
        String accents = fitted(field, ACCENTS);
        if (accents != null) values.add(new LimitValue(Kind.ACCENTS, accents));
        String quotes = fitted(field, QUOTES.length() <= field.maxLength() || field.maxLength() < 0 ? QUOTES : SHORT_QUOTES);
        if (quotes != null) values.add(new LimitValue(Kind.QUOTES, quotes));
        String wrong = notMatching(field.pattern());
        if (wrong != null) values.add(new LimitValue(Kind.WRONG_FORMAT, wrong));
        return values;
    }

    /**
     * That value cut to the field's {@code maxlength} — counted as the browser counts it, in UTF-16 units, never
     * cutting a letter in two —; null when what is left is shorter than its {@code minlength}, or empty.
     */
    static String fitted(FieldLimits field, String value) {
        if (field.maxLength() < 0 || value.length() <= field.maxLength()) return value;
        int end = 0;
        while (end < value.length() && end + Character.charCount(value.codePointAt(end)) <= field.maxLength()) {
            end += Character.charCount(value.codePointAt(end));
        }
        String kept = value.substring(0, end).strip();
        return kept.isEmpty() || kept.length() < field.minLength() ? null : kept;
    }

    /** A value the field's pattern refuses — the browser reads it as the whole value's —, or null: none, or none found. */
    static String notMatching(String pattern) {
        if (pattern.isEmpty()) return null;
        try {
            Pattern whole = Pattern.compile(pattern);
            for (String candidate : List.of("!!!", "a", "1", "A1 b2")) {
                if (!whole.matcher(candidate).matches()) return candidate;
            }
        } catch (PatternSyntaxException notJava) {
            // a JavaScript pattern Java does not read: no wrong value guessed
        }
        return null;
    }

    private static List<LimitValue> numbers(FieldLimits field) {
        BigDecimal step = decimal(field.step()), min = decimal(field.min()), max = decimal(field.max());
        BigDecimal unit = step != null && step.signum() > 0 ? step : BigDecimal.ONE;
        List<LimitValue> values = new ArrayList<>();
        values.add(new LimitValue(Kind.EMPTY, ""));
        if (min != null) {
            values.add(new LimitValue(Kind.MIN, plain(min)));
            values.add(new LimitValue(Kind.BELOW_MIN, plain(min.subtract(unit))));
        }
        if (max != null) {
            values.add(new LimitValue(Kind.MAX, plain(max)));
            values.add(new LimitValue(Kind.ABOVE_MAX, plain(max.add(unit))));
        }
        if (min == null || min.signum() <= 0) values.add(new LimitValue(Kind.ZERO, "0"));
        if (min == null) values.add(new LimitValue(Kind.NEGATIVE, "-1"));
        // half a step past the minimum, or past 1: a value between two the field allows
        BigDecimal from = min != null ? min : BigDecimal.ONE;
        values.add(new LimitValue(Kind.OFF_STEP, plain(from.add(unit.divide(BigDecimal.valueOf(2))))));
        values.add(new LimitValue(Kind.VERY_LONG, "9".repeat(20)));
        return values;
    }

    private static List<LimitValue> dates(FieldLimits field) {
        List<LimitValue> values = new ArrayList<>();
        values.add(new LimitValue(Kind.EMPTY, ""));
        LocalDate min = date(field.min()), max = date(field.max());
        if (min != null) {
            values.add(new LimitValue(Kind.MIN, min.toString()));
            values.add(new LimitValue(Kind.BELOW_MIN, min.minusDays(1).toString()));
        } else {
            values.add(new LimitValue(Kind.BELOW_MIN, "1900-01-01"));
        }
        if (max != null) {
            values.add(new LimitValue(Kind.MAX, max.toString()));
            values.add(new LimitValue(Kind.ABOVE_MAX, max.plusDays(1).toString()));
        } else {
            values.add(new LimitValue(Kind.ABOVE_MAX, "2999-12-31"));
        }
        return values;
    }

    private static List<LimitValue> options(FieldLimits field, String typed) {
        return field.options().stream().filter(option -> !option.equals(typed)).limit(OPTIONS)
                .map(option -> new LimitValue(Kind.OTHER_OPTION, option)).toList();
    }

    private static BigDecimal decimal(String text) {
        if (text.isBlank() || text.equalsIgnoreCase("any")) return null;
        try {
            return new BigDecimal(text.strip());
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }

    private static LocalDate date(String text) {
        if (text.isBlank()) return null;
        try {
            return LocalDate.parse(text.strip());
        } catch (DateTimeParseException notADate) {
            return null;
        }
    }

    /** A number as a person types it: 0.5, 250, never 2.5E+2. */
    private static String plain(BigDecimal number) {
        String text = number.stripTrailingZeros().toPlainString();
        return text.equals("-0") ? "0" : text;
    }
}
