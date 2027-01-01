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

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.jtools.jtests.browser.PlaywrightBrowser;
import org.jtools.jtests.browser.PlaywrightInstallation;
import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A field's own check in a real (headless) Chromium: it holds once the step is done, and only then. */
class FieldCheckBrowserTest {

    private static final String PAGE = """
            <!DOCTYPE html><title>Fields</title>
            <label>Name <input id="name"></label><label for="note">Note</label><textarea id="note"></textarea>
            <label for="day">Day</label><input id="day" type="date">
            <label for="kind">Kind</label><select id="kind"><option value="1">cat</option><option value="2">hamster</option></select>
            <label for="box">Box</label><input id="box" type="checkbox"><label for="on">On</label><input id="on" type="checkbox" checked>
            """;

    private static BrowserStep step(StepAction action, String label, String value) {
        return new BrowserStep(action, Target.of(Target.Kind.LABEL, label), value, "Do it");
    }

    @Test
    void holdsOnceTheStepIsDoneAndOnlyThen(@TempDir Path folder) throws Exception {
        Path file = Files.writeString(folder.resolve("fields.html"), PAGE);
        List<BrowserStep> steps = List.of(step(StepAction.FILL, "Name", "Davis"), step(StepAction.FILL, "Note", "Late,\ntwice"),
                step(StepAction.FILL, "Day", "2021-03-14"), step(StepAction.SELECT, "Kind", "hamster"),
                step(StepAction.TICK, "Box", null), step(StepAction.UNTICK, "On", null));
        try (Browser browser = PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true).launch(false)) {
            browser.open(file.toUri(), Credentials.none());
            List<BrowserStep> checks = new java.util.ArrayList<>();
            for (BrowserStep step : steps) checks.add(FieldCheck.of(step, browser, "Do it"));
            // before: each waits Playwright's while for what never comes, so two say it for all
            assertThrows(BrowserException.class, () -> browser.perform(checks.get(3)), "every option's text is in the list, one alone is chosen");
            assertThrows(BrowserException.class, () -> browser.perform(checks.get(5)));
            for (BrowserStep step : steps) browser.perform(step);
            for (BrowserStep check : checks) assertDoesNotThrow(() -> browser.perform(check), check.describe());
        }
    }
}
