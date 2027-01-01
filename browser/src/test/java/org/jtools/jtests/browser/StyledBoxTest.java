package org.jtools.jtests.browser;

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
import static org.junit.jupiter.api.Assertions.assertSame;

import java.nio.file.Files;
import java.nio.file.Path;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Boxes a page hides to draw its own, in a real (headless) Chromium: the step presses what a person does. */
class StyledBoxTest {

    private static final String PAGE = """
            <!DOCTYPE html><title>Tasks</title>
            <style>.none { appearance: none; width: 0; height: 0; margin: 0; border: 0 } .pixel { position: absolute; opacity: 0; width: 1px; height: 1px; margin: 0 }
              .drawn { display: inline-block; width: 18px; height: 18px; background: grey }</style>
            <p><label><input class="none" type="checkbox" aria-label="Pack"><i class="drawn"></i> Pack the kitchen</label></p>
            <p><label><input class="none" type="checkbox" aria-label="Rent"><i class="drawn"></i></label> Rent a van</p>
            <p style="position: relative; height: 20px"><input class="pixel" id="keep" type="checkbox" aria-label="Keep"><label class="drawn" style="position: absolute; left: 0" onclick="keep.checked = !keep.checked"></label></p>
            <p><input type="checkbox" aria-label="Plain"></p>
            <p style="position: relative; height: 20px"><input class="pixel" type="checkbox" aria-label="Under"><b></b><label class="drawn" style="position: absolute; left: 0">Other</label></p>
            """;

    private static BrowserStep step(StepAction action, String name) {
        return new BrowserStep(action, Target.role("checkbox", name), null, "Do it");
    }

    @Test
    void pressesTheLabelOfABoxThatCannotBe(@TempDir Path folder) throws Exception {
        Path file = Files.writeString(folder.resolve("tasks.html"), PAGE);
        try (Browser browser = PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true).launch(false)) {
            browser.open(file.toUri(), Credentials.none());
            BrowserStep plain = step(StepAction.TICK, "Plain");
            assertSame(plain, browser.pressed(plain), "a box that can be pressed is");
            BrowserStep under = step(StepAction.TICK, "Under");
            assertSame(under, browser.pressed(under), "a label that only lies over the box may be another's");
            BrowserStep pack = browser.pressed(step(StepAction.TICK, "Pack"));
            assertEquals(new BrowserStep(StepAction.TICK, Target.of(Target.Kind.CSS, "label:has-text(\"Pack the kitchen\")"), null, "Do it"), pack);
            BrowserStep rent = browser.pressed(step(StepAction.CLICK, "Rent"));
            BrowserStep keep = browser.pressed(step(StepAction.TICK, "Keep"));
            assertEquals(StepAction.CLICK, keep.action(), "a label a script ties to the box: " + keep.describe());
            for (BrowserStep each : new BrowserStep[] {pack, rent, keep}) browser.perform(each);
            for (String box : new String[] {"Pack", "Rent", "Keep"}) browser.perform(step(StepAction.EXPECT_TICKED, box));
            browser.perform(new BrowserStep(StepAction.EXPECT_TICKED, pack.target(), null, "The label's box"));
            BrowserStep ticked = step(StepAction.TICK, "Keep");
            assertSame(ticked, browser.pressed(ticked), "ticked already: a press would untick it");
        }
    }
}
