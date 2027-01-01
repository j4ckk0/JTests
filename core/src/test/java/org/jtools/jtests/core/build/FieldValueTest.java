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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.port.Browser.ElementKind;
import org.jtools.jtests.core.step.InvalidStepException;
import org.junit.jupiter.api.Test;

/** A date or a time as a person writes it, typed the way its field takes it; the day and the month never guessed. */
class FieldValueTest {

    private static String typed(String type, String value, String request) throws InvalidStepException {
        return FieldValue.of(value, new ElementKind("input", type, "", false), request);
    }

    @Test
    void writesADateTheWayItsFieldTakesIt() throws Exception {
        assertEquals("2021-03-14", typed("date", "14/03/2021", "Mets le 14/03/2021 comme date de naissance"));
        assertEquals("2021-03-14", typed("date", "14/03/2021", "Set the birth date to 14/03/2021"), "14 is no month");
        assertEquals("2021-03-14", typed("date", "3/14/2021", "Set the birth date to 3/14/2021"));
        assertEquals("2021-04-03", typed("date", "03/04/2021", "Mets la date au 03/04/2021"), "the day first in French");
        assertEquals("2021-04-03", typed("date", "03.04.2021", "Set the date to 03.04.2021"), "and between points");
        assertEquals("2021-03-14", typed("date", "2021-03-14", "Set the date to 14 March 2021"));
        assertEquals("2021-04-04", typed("date", "04/04/2021", "Set the date to 04/04/2021"), "the same either way");
    }

    @Test
    void asksWhichDateIsMeantRatherThanGuess() {
        for (String answered : List.of("03/04/2021", "2021-04-03", "2021-03-04")) {
            String said = assertThrows(JTestsException.class, () -> typed("date", answered, "Set the date to 03/04/2021")).getMessage();
            assertEquals("03/04/2021 can be two dates, 2021-04-03 or 2021-03-04: say the same again with the one you mean, written that way.", said);
        }
    }

    @Test
    void putsRightADayAndAMonthTheModelSwapped() throws Exception {
        assertEquals("2021-04-03", typed("date", "2021-03-04", "Mets la date au 03/04/2021"));
        assertEquals("2021-03-04", typed("date", "2021-03-04", "Mets la date au 03/04/2021, puis au 04/03/2021"), "asked too");
    }

    @Test
    void refusesWhatTheFieldWouldLeaveOutSayingWhatItTakes() {
        assertTrue(assertThrows(InvalidStepException.class, () -> typed("date", "next Monday", "Pick next Monday")).getMessage().contains("2021-03-14"));
        assertTrue(assertThrows(InvalidStepException.class, () -> typed("date", "30/02/2021", "Mets le 30/02/2021")).getMessage().contains("no such day"));
        assertThrows(InvalidStepException.class, () -> typed("date", "2021-02-30", "Set it to 2021-02-30"));
        assertThrows(InvalidStepException.class, () -> typed("time", "2:30 pm", "at 2:30 pm"));
        assertThrows(InvalidStepException.class, () -> typed("month", "03/2021", "March 2021"));
        assertThrows(InvalidStepException.class, () -> typed("number", "12,5", "Mets 12,5"));
        assertThrows(InvalidStepException.class, () -> typed("datetime-local", "2021-03-14", "the 14th"));
    }

    @Test
    void writesATimeToo() throws Exception {
        assertEquals("08:30", typed("time", "8h30", "à 8h30"));
        assertEquals("2021-03-14T08:30", typed("datetime-local", "14/03/2021 8:30", "le 14/03/2021 à 8:30"));
    }

    @Test
    void leavesAnyOtherFieldAsItWas() throws Exception {
        assertEquals("14/03/2021", typed("text", "14/03/2021", "type 14/03/2021"), "a text field of the page's own form");
        assertEquals(" 12 ", FieldValue.of(" 12 ", ElementKind.UNKNOWN, ""));
        assertEquals("{{username}}", typed("number", "{{username}}", "my number"));
    }
}
