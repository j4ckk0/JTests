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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.jtools.jtests.core.port.Browser.FieldLimits;
import org.jtools.jtests.core.variant.LimitValues.Kind;
import org.jtools.jtests.core.variant.LimitValues.LimitValue;
import org.junit.jupiter.api.Test;

class LimitValuesTest {

    private static FieldLimits text(int minLength, int maxLength, String pattern) {
        return new FieldLimits("textbox", "", true, "", "", "", minLength, maxLength, pattern, List.of(), false);
    }

    private static FieldLimits number(String min, String max, String step) {
        return new FieldLimits("spinbutton", "number", true, min, max, step, -1, -1, "", List.of(), false);
    }

    private static List<String> values(List<LimitValue> values) {
        return values.stream().map(LimitValue::value).toList();
    }

    @Test
    void triesATextAtItsLengthsAndPastThem() {
        List<LimitValue> values = LimitValues.of(text(2, 18, ""), "March rent");
        assertEquals(List.of(Kind.EMPTY, Kind.SPACES, Kind.SHORTEST, Kind.TOO_SHORT, Kind.LONGEST, Kind.TOO_LONG, Kind.ACCENTS, Kind.QUOTES),
                values.stream().map(LimitValue::kind).toList());
        assertEquals("a".repeat(18), values.get(4).value());
        assertEquals("a".repeat(19), values.get(5).value(), "one character more than the field allows");
        assertEquals("a", values.get(3).value(), "one less than its shortest");
    }

    @Test
    void fitsTheAccentsAndQuotesToAShortFieldNeverCuttingALetterInTwo() {
        List<LimitValue> values = LimitValues.of(text(2, 18, ""), "March rent");
        assertEquals(LimitValues.SHORT_QUOTES, values.get(7).value(), "the full marks are 21 characters, the field takes 18");
        assertEquals(LimitValues.ACCENTS, values.get(6).value(), "18 UTF-16 units: it fits");
        List<LimitValue> eight = LimitValues.of(text(-1, 8, ""), "Rent");
        assertEquals("Éloïse Ñ", eight.stream().filter(v -> v.kind() == Kind.ACCENTS).findFirst().orElseThrow().value());
        assertEquals("Éloïse Ñúñez 日本", LimitValues.fitted(text(-1, 17, ""), LimitValues.ACCENTS), "the emoji's two units do not fit in 17");
        assertEquals(null, LimitValues.fitted(text(13, 13, ""), LimitValues.ACCENTS), "its trailing space taken off, shorter than the field's shortest");
    }

    @Test
    void triesAVeryLongTextWhereTheFieldHasNoLimit() {
        List<LimitValue> values = LimitValues.of(text(-1, -1, ""), "Alice");
        assertTrue(values.contains(new LimitValue(Kind.VERY_LONG, "a".repeat(LimitValues.VERY_LONG))));
        assertTrue(values.stream().noneMatch(value -> value.kind() == Kind.TOO_LONG || value.kind() == Kind.SHORTEST));
    }

    @Test
    void triesAValueThePatternRefuses() {
        assertTrue(LimitValues.of(text(-1, -1, "[0-9]{5}"), "75001").contains(new LimitValue(Kind.WRONG_FORMAT, "!!!")));
        assertEquals(null, LimitValues.notMatching(""), "no pattern, no wrong format");
        assertEquals("a", LimitValues.notMatching("[!]+"), "the first candidate it refuses");
    }

    @Test
    void triesANumberAtItsBoundsAStepPastThemAndBetweenTwoSteps() {
        assertEquals(List.of("", "1", "0.99", "5000", "5000.01", "1.005", "99999999999999999999"),
                values(LimitValues.of(number("1", "5000", "0.01"), "250")));
        assertEquals(List.of("", "0", "-1", "1.5", "99999999999999999999"), values(LimitValues.of(number("", "", ""), "1")),
                "no bounds: zero, a negative number, a decimal");
        assertEquals(List.of("", "0", "-1", "10", "11", "0.5", "99999999999999999999"), values(LimitValues.of(number("0", "10", "1"), "1")),
                "zero is the minimum: tried once");
    }

    @Test
    void triesADateAtItsBoundsAndPastThem() {
        FieldLimits date = new FieldLimits("textbox", "date", false, "2026-01-01", "2026-12-31", "", -1, -1, "", List.of(), false);
        assertEquals(List.of("", "2026-01-01", "2025-12-31", "2026-12-31", "2027-01-01"), values(LimitValues.of(date, "2026-06-01")));
    }

    @Test
    void triesAnEmailAndAnAddressInAWrongFormat() {
        FieldLimits email = new FieldLimits("textbox", "email", true, "", "", "", -1, -1, "", List.of(), false);
        assertEquals(List.of("", "test@", "test.example.com", " test@example.com "), values(LimitValues.of(email, "alice@example.com")));
    }

    @Test
    void triesAListsOtherOptionsNeverTheOneChosen() {
        FieldLimits list = new FieldLimits("combobox", "", false, "", "", "", -1, -1, "", List.of("Flat 4B rent", "Water", "Gas", "Phone", "Bank"), false);
        assertEquals(List.of("Water", "Gas", "Phone"), values(LimitValues.of(list, "Flat 4B rent")));
    }

    @Test
    void triesNothingInASecretFieldABoxOrAButton() {
        assertEquals(List.of(), LimitValues.of(new FieldLimits("textbox", "password", true, "", "", "", -1, 64, "", List.of(), true), "{{password}}"));
        assertEquals(List.of(), LimitValues.of(new FieldLimits("checkbox", "checkbox", false, "", "", "", -1, -1, "", List.of(), false), ""));
    }

    @Test
    void neverTriesTheValueTheTestTypesAlready() {
        assertTrue(LimitValues.of(text(-1, -1, ""), "   ").stream().noneMatch(value -> value.kind() == Kind.SPACES));
    }
}
