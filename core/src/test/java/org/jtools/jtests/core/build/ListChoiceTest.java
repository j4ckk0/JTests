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

import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.InvalidStepException;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.Test;

/** The option of a list a model means, and what it is told when the list has none. */
class ListChoiceTest {

    private static final Target TYPE = Target.of(Target.Kind.CSS, "#type");

    private static BrowserStep of(StepAction action, String value, String tag, String... options) throws Exception {
        BuildSessionTest.FakeBrowser browser = new BuildSessionTest.FakeBrowser() {
            @Override
            public ElementKind kindOf(Target target) { return new ElementKind(tag, "", "", false); }

            @Override
            public FieldLimits limits(Target target) { return new FieldLimits("combobox", "", false, "", "", "", -1, -1, "", List.of(options), false); }
        };
        return ListChoice.of(new BrowserStep(action, TYPE, value, "Choose it"), browser, text -> text.replace("alice", "{{username}}"));
    }

    private static BrowserStep chosen(String option) { return new BrowserStep(StepAction.SELECT, TYPE, option, "Choose it"); }

    @Test
    void choosesTheOptionTheValueNames() throws Exception {
        String[] types = {"HTTP(s)", "TCP Port", "DNS", "HTTP(s) - Json"};
        assertEquals(chosen("DNS"), of(StepAction.FILL, "DNS", "select", types), "a text to type in a list is a choice");
        assertEquals(chosen("DNS"), of(StepAction.SELECT, "DNS monitor", "select", types));
        assertEquals(chosen("TCP Port"), of(StepAction.SELECT, "tcp", "select", types));
        assertEquals(chosen("DNS"), of(StepAction.SELECT, "dns", "select", types), "in the list's capitals");
    }

    @Test
    void refusesAnOptionTheListDoesNotHave() {
        String told = assertThrows(InvalidStepException.class, () -> of(StepAction.SELECT, "Alice", "select", "Bob", "Zoe (alice)", "Max (alice)")).getMessage();
        assertTrue(told.contains("has no option \"Alice\"") && told.contains("Bob, Zoe ({{username}})"), told);
        assertThrows(InvalidStepException.class, () -> of(StepAction.SELECT, "http", "select", "HTTP(s)", "HTTP - Json", "HTTP - Text"), "two have it");
    }

    @Test
    void leavesWhatIsNoChoiceOfAnOption() throws Exception {
        assertEquals(StepAction.FILL, of(StepAction.FILL, "DNS", "input", "DNS").action(), "a text field with suggestions");
        assertEquals("DNS", of(StepAction.SELECT, "DNS", "select").value(), "a list that loads its options as it opens");
        assertEquals("{{username}}", of(StepAction.SELECT, "{{username}}", "select", "Bob").value());
        assertEquals(StepAction.FILL, of(StepAction.FILL, "Tea", "select", "DNS").action(), "refused as before: no text goes in a list");
    }
}
