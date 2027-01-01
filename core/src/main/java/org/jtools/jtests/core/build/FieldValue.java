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

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.temporal.IsoFields;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.port.Browser.ElementKind;
import org.jtools.jtests.core.prompt.QuestionPrompt;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.InvalidStepException;

/**
 * A value as the field it goes in takes it. A date field takes 2021-03-14 whatever the page shows, and is left empty,
 * with no error, by 14/03/2021: a test would then pass having typed nothing. A date or a time a person writes is written
 * the field's way; what cannot be is refused, the model told the form; a date that may be two is asked of the user.
 */
final class FieldValue {

    /** A date in figures, the year last: 14/03/2021, 14.03.2021, 3-4-2021. */
    private static final Pattern FIGURES = Pattern.compile("(?<![\\d/.-])(\\d{1,2})([/.-])(\\d{1,2})\\2(\\d{4})(?![\\d/-])");
    /** A time of the day as a person writes it: 8:30, 8h30, 08:30. */
    private static final Pattern TIME = Pattern.compile("([01]?\\d|2[0-3])\\s?[:h]\\s?([0-5]\\d)");
    private static final String FULL_TIME = "([01]\\d|2[0-3]):[0-5]\\d(:[0-5]\\d(\\.\\d{1,3})?)?";

    private FieldValue() {}

    /** The value to type in a field of that kind, for that request; as it was for a field that takes any text. */
    static String of(String value, ElementKind kind, String request) throws InvalidStepException {
        // the credentials are not known here: the browser fills them in
        if (!kind.tag().equals("input") || BrowserStep.holdsAPlaceholder(value)) return value;
        String typed = value.strip();
        return switch (kind.type()) {
            case "date" -> date(typed, request);
            case "time" -> time(typed);
            case "month" -> matching(typed, "\\d{4}-(0[1-9]|1[0-2])", "a month field takes year-month: 2021-03");
            case "week" -> week(typed);
            case "datetime-local" -> {
                String[] parts = typed.split("[T ]", 2);
                if (parts.length < 2) throw misfit(typed, "a date and time field takes both: 2021-03-14T08:30");
                yield date(parts[0], request) + "T" + time(parts[1].strip());
            }
            case "number" -> matching(typed, "[-+]?(\\d+(\\.\\d*)?|\\.\\d+)([eE][-+]?\\d+)?", "a number field takes digits alone, a point before the decimals: 12.5");
            default -> value;
        };
    }

    private static String date(String typed, String request) throws InvalidStepException {
        List<LocalDate> asked = new ArrayList<>();
        Matcher inRequest = FIGURES.matcher(request);
        while (inRequest.find()) asked.addAll(readings(inRequest, request));
        Matcher figures = FIGURES.matcher(typed);
        if (figures.matches()) return theOne(readings(figures, request), typed);
        LocalDate date;
        try {
            date = LocalDate.parse(typed);
        } catch (DateTimeException notADate) {
            throw misfit(typed, "a date field takes year-month-day: 2021-03-14");
        }
        // the model wrote 03/04/2021 the field's way already, its day and its month maybe one for the other
        inRequest.reset();
        while (inRequest.find()) {
            List<LocalDate> read = readings(inRequest, request);
            if (read.contains(date)) return theOne(read, inRequest.group());
            if (read.size() == 1 && !asked.contains(date) && swapped(read.getFirst(), date)) return read.getFirst().toString();
        }
        return date.toString();
    }

    private static boolean swapped(LocalDate one, LocalDate other) {
        return one.getYear() == other.getYear() && one.getMonthValue() == other.getDayOfMonth() && one.getDayOfMonth() == other.getMonthValue();
    }

    /**
     * The dates those figures may be: the day first in French and between points; either way in English, unless one of
     * the two is no month, or both are the same.
     */
    private static List<LocalDate> readings(Matcher figures, String request) {
        int first = Integer.parseInt(figures.group(1)), second = Integer.parseInt(figures.group(3)), year = Integer.parseInt(figures.group(4));
        List<LocalDate> dates = new ArrayList<>();
        addDate(dates, year, second, first);
        if (dates.isEmpty() || !figures.group(2).equals(".") && !QuestionPrompt.isFrench(request)) addDate(dates, year, first, second);
        return dates;
    }

    private static void addDate(List<LocalDate> dates, int year, int month, int day) {
        try {
            LocalDate date = LocalDate.of(year, month, day);
            if (!dates.contains(date)) dates.add(date);
        } catch (DateTimeException noSuchDay) {
            // these figures are no date read that way
        }
    }

    private static String theOne(List<LocalDate> dates, String written) throws InvalidStepException {
        if (dates.isEmpty()) throw new InvalidStepException("There is no such day as " + written + ": answer \"done\", its summary saying so.");
        if (dates.size() > 1) throw new JTestsException(Said.of("session.dateUnclear", written, dates.getFirst().toString(), dates.getLast().toString()));
        return dates.getFirst().toString();
    }

    private static String time(String typed) throws InvalidStepException {
        if (typed.matches(FULL_TIME)) return typed;
        Matcher time = TIME.matcher(typed.toLowerCase(Locale.ROOT));
        if (!time.matches()) throw misfit(typed, "a time field takes hours:minutes over 24 hours: 08:30");
        return (time.group(1).length() == 1 ? "0" : "") + time.group(1) + ":" + time.group(2);
    }

    private static String week(String typed) throws InvalidStepException {
        matching(typed, "\\d{4}-W(0[1-9]|[1-4]\\d|5[0-3])", "a week field takes year-week: 2021-W11");
        // the 28th of December is always in its year's last week: 52 weeks, or 53
        int last = LocalDate.of(Integer.parseInt(typed.substring(0, 4)), 12, 28).get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
        if (Integer.parseInt(typed.substring(6)) > last) throw misfit(typed, "that year has " + last + " weeks");
        return typed;
    }

    private static String matching(String typed, String form, String takes) throws InvalidStepException {
        if (!typed.matches(form)) throw misfit(typed, takes);
        return typed;
    }

    private static InvalidStepException misfit(String typed, String why) {
        return new InvalidStepException("The field does not take \"" + typed + "\": " + why + ". Answer the same step, its value written so.");
    }
}
