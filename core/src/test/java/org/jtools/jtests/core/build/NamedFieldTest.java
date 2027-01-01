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

import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.Test;

class NamedFieldTest {

    private static final String USER = """
            - textbox "Name *" css=#name
            - textbox "Email" css=#email
            - textbox "Username" css=#username
            - textbox "Password *" css=#password
            - button "Create user"
            """;
    private static final BrowserStep NAME = fill(Target.role("textbox", "Name *"), "lea");

    private static BrowserStep fill(Target target, String value) { return new BrowserStep(StepAction.FILL, target, value, "Fill it"); }

    @Test
    void saysTheOneFieldTheRequestNames() {
        assertEquals("textbox \"Username\"", NamedField.insteadOf(NAME, "Set lea as the username", USER));
        assertEquals("textbox \"Username\"", NamedField.insteadOf(NAME, "Mets lea comme nom d'utilisateur", USER), "never the name");
        assertEquals("textbox \"Username\"", NamedField.insteadOf(fill(Target.of(Target.Kind.CSS, "#name"), "lea"), "Set lea as the username", USER));
        assertEquals("textbox \"Username\"", NamedField.insteadOf(fill(Target.role("textbox", "Name *"), BrowserStep.USERNAME), "Mets lea comme nom d'utilisateur", USER));
    }

    @Test
    void leavesTheFieldWhenTheRequestDoesNotTellAnother() {
        assertEquals("", NamedField.insteadOf(NAME, "Set lea as the name", USER), "the field named");
        assertEquals("", NamedField.insteadOf(NAME, "Mets lea comme nom", USER), "the same in French");
        assertEquals("", NamedField.insteadOf(NAME, "Type lea", USER), "no field named");
        assertEquals("", NamedField.insteadOf(NAME, "Type lea in the email or the password", USER), "two are");
        assertEquals("", NamedField.insteadOf(fill(Target.role("textbox", "Name *"), "email"), "Type email", USER), "the value names no field");
        assertEquals("", NamedField.insteadOf(new BrowserStep(StepAction.CLICK, Target.role("button", "Create user"), null, "Create"), "Set the email", USER), "a fill only");
    }

    @Test
    void typesTheValueInThePersonsCapitals() {
        assertEquals("lea", NamedField.asWritten("Lea", "Set lea as the username"));
        assertEquals("Lea", NamedField.asWritten("Lea", "Set Lea as the username"));
        assertEquals("Lea", NamedField.asWritten("Lea", "Set the leader"), "a word of its own only");
        assertEquals("{{username}}", NamedField.asWritten("{{username}}", "Type my username"));
    }

    @Test
    void keepsThePersonsCapitalsWhenTheyNameTheField() {
        String elements = "- textbox \"Username\" css=#user\n- textbox \"Product\"";
        BrowserStep user = new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#user"), "Lea", "Type it");
        assertEquals("lea", NamedField.inTheirCapitals(user, "Set lea as the username", "Set lea as the username", elements).value());
        BrowserStep product = new BrowserStep(StepAction.FILL, Target.of(Target.Kind.LABEL, "Product"), "Tea", "Type it");
        assertEquals("Tea", NamedField.inTheirCapitals(product, "Order some tea", "Order some tea", elements).value(), "no field is named");
    }

    private static String searched(String value, String goal) {
        return NamedField.inTheirWords(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.LABEL, "Search"), value, "Search"), goal).value();
    }

    @Test
    void searchesThePersonsWordsNotTheNameTheyAreIn() {
        assertEquals("photo", searched("Photo archive", "Search the monitors for photo"));
        assertEquals("green tea", searched("Organic green tea", "Look for green tea"));
        assertEquals("photo", searched("Photo archive", "Cherche photo dans les sondes"));
        assertEquals("Photo archive", searched("Photo archive", "Search the monitors for photo archive"), "all of it was said");
        assertEquals("Photo archive", searched("Photo archive", "Name the monitor photo"), "no search: a name may be completed");
        assertEquals("Till", searched("Till", "Search the monitors for photo"), "nothing of theirs in it");
        assertEquals("the archive", searched("the archive", "Search the monitors for photo"), "\"the\" is nothing to look for");
    }

    private static String typed(String value, String goal) {
        String elements = "- spinbutton \"Keep the history for (days)\" css=#days\n- textbox \"Email\" css=#email\n- textbox \"Zip code\" css=#zip";
        String field = value.contains("@") ? "#email" : goal.startsWith("Order") ? "#zip" : "#days";
        return NamedField.withTheValueGiven(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, field), value, "Type it"), goal, goal, elements).value();
    }

    @Test
    void typesTheOnlyValueTheRequestGivesRatherThanOneMadeUp() {
        assertEquals("90", typed("180", "Keep the history for 90 days"));
        assertEquals("growers@example.com", typed("email@test.com", "The team's email is growers@example.com"));
        assertEquals("120", typed("120", "Keep the history for 2 minutes"), "the same in seconds");
        assertEquals("180", typed("180", "Keep the history for 90 days, or 60"), "two are given");
        assertEquals("75001", typed("75001", "Order 3 apples"), "the request does not name the field");
        assertEquals("180", typed("180", "Keep the history until 21/04/2027"), "a date's figures are no value");
        assertEquals("180", typed("180", "Keep the history longer"), "none is given");
    }
}
