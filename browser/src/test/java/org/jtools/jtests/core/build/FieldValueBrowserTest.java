package org.jtools.jtests.core.build;

/*-
 * #%L
 * JTests browser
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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.jtools.jtests.browser.PlaywrightBrowser;
import org.jtools.jtests.browser.PlaywrightInstallation;
import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.sitemap.SiteMap;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.InvalidStepException;
import org.jtools.jtests.core.step.NextStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What {@link FieldValue} lets through is what a real (headless) Chromium keeps in the field, in a test as in its demo. */
class FieldValueBrowserTest {

    private static final List<String> TYPES = List.of("date", "time", "month", "week", "datetime-local", "number", "text");
    private static final List<String> VALUES = List.of("2021-03-14", "14/03/2021", "2021-02-30", "2021-3-4", "08:30", "8h30", "08:30:15", "24:00", "2021-03",
            "03/2021", "2021-W11", "2021-W53", "2020-W53", "2021-03-14T08:30", "14/03/2021 8:30", "12.5", "12,5", "1e3", "-4", ".5", "abc");

    @Test
    void whatItLetsThroughIsWhatTheFieldKeeps(@TempDir Path folder) throws Exception {
        StringBuilder page = new StringBuilder("<!DOCTYPE html><title>Fields</title>");
        for (String type : TYPES) page.append("<input id=\"").append(type).append("\" type=\"").append(type).append("\">");
        Path file = Files.writeString(folder.resolve("fields.html"), page);
        int kept = 0;
        try (Browser browser = PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true).launch(false)) {
            browser.open(file.toUri(), Credentials.none());
            for (String type : TYPES) {
                Target target = Target.of(Target.Kind.CSS, "#" + type);
                boolean shown = false;
                for (String value : type.equals("text") ? List.of("14/03/2021") : VALUES) {
                    BrowserStep step;
                    try {
                        NextStep next = new AnswerCheck(browser, false, false, 1, SiteMap.NONE, "", "Mets la valeur").checked(
                                new NextStep.Proposed(new BrowserStep(StepAction.FILL, target, value, "Try")), "", List.of(), file.toUri().toString());
                        step = ((NextStep.Proposed) next).step();
                    } catch (InvalidStepException refused) {
                        assertFalse(type.equals("text"), "a text field takes any text: " + value);
                        continue;
                    }
                    browser.perform(step);
                    assertTrue(browser.holds(target, step.value()), type + " typed " + step.value());
                    kept++;
                    // a demo takes its time: one for each type
                    if (shown) continue;
                    shown = true;
                    browser.perform(new BrowserStep(StepAction.FILL, target, "", "Empty it"));
                    browser.demonstrate(step);
                    assertTrue(browser.holds(target, step.value()), type + " shown " + step.value());
                }
            }
        }
        assertEquals(2 + 3 + 1 + 2 + 2 + 4 + 1, kept, "date, time, month, week, both, number, text");
    }
}
