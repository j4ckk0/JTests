package org.jtools.jtests.core.sitemap;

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

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.IsoFields;
import java.util.List;
import java.util.Locale;

import org.jtools.jtests.core.port.Browser.OutlineField;
import org.jtools.jtests.core.port.Browser.OutlineForm;

/**
 * What the site map types in a form's fields to reach the sub-forms and pages its buttons show: the same values every
 * time, by the field's type, no model asked — an e-mail address of example.com, today's date, a box checked, a list's
 * first choice. Never the login: a form that asks for a password, or for a file, is never filled ({@link #fillable}).
 */
final class FormValues {

    /** What a box, a switch or a list is given: checked, its first choice picked. */
    static final String CHOSEN = "x";

    /** Values any day and any site take, for a test's fields too ({@link MapTests}), whose dates are fixed: a test is played again. */
    static final String EMAIL = "test@example.com", TELEPHONE = "0600000000", NUMBER = "1", TIME = "12:00", ADDRESS = "https://example.com";

    private FormValues() {}

    /** Whether the map may fill that form: none of its fields asks for a password or a file. */
    static boolean fillable(OutlineForm form) {
        return form.fields().stream().noneMatch(field -> type(field).equals("password") || type(field).equals("file"));
    }

    /** A value for each of the form's fields, in their order. */
    static List<String> of(OutlineForm form, LocalDate today) {
        return form.fields().stream().map(field -> of(field, today)).toList();
    }

    static String of(OutlineField field, LocalDate today) {
        String role = field.control().contains(" ") ? field.control().substring(0, field.control().indexOf(' ')).toLowerCase(Locale.ROOT) : "";
        if (role.equals("checkbox") || role.equals("radio") || role.equals("switch") || role.equals("combobox")) return CHOSEN;
        return switch (type(field)) {
            case "email" -> EMAIL;
            case "number" -> NUMBER;
            case "date" -> today.toString();
            case "time" -> TIME;
            case "datetime-local" -> today + "T" + TIME;
            case "month" -> today.format(DateTimeFormatter.ofPattern("yyyy-MM"));
            case "week" -> String.format("%d-W%02d", today.get(IsoFields.WEEK_BASED_YEAR), today.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR));
            case "tel" -> TELEPHONE;
            case "url" -> ADDRESS;
            case "password", "file" -> "";
            default -> "Test";
        };
    }

    private static String type(OutlineField field) {
        return field.type() == null ? "" : field.type().toLowerCase(Locale.ROOT);
    }
}
