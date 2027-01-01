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

/** A menu folded to its icons, in a real (headless) Chromium: a click on its hidden words presses the link that holds them. */
class FoldedWordsTest {

    private static final String PAGE = """
            <!DOCTYPE html><title>Notes</title>
            <style>.icon { display: inline-block; width: 18px; height: 18px; background: grey } .folded { display: inline-block; width: 0; height: 18px; overflow: hidden }</style>
            <nav><a href="#map"><i class="icon"></i><span class="folded">Map</span></a>
              <a href="#shown"><i class="icon"></i><span>Shown</span></a>
              <button onclick="document.title = 'Folded'"><i class="icon"></i><span class="folded">Unfold</span></button></nav>
            <p>Text <span class="folded">Alone</span></p>
            """;

    private static BrowserStep click(String text) {
        return new BrowserStep(StepAction.CLICK, Target.of(Target.Kind.TEXT, text), null, "Go there");
    }

    @Test
    void pressesTheLinkThatHoldsTheHiddenWords(@TempDir Path folder) throws Exception {
        Path file = Files.writeString(folder.resolve("notes.html"), PAGE);
        try (Browser browser = PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true).launch(false)) {
            browser.open(file.toUri(), Credentials.none());
            BrowserStep shown = click("Shown");
            assertSame(shown, browser.pressed(shown), "words in view are clicked");
            BrowserStep alone = click("Alone");
            assertSame(alone, browser.pressed(alone), "nothing to press holds them");
            BrowserStep check = new BrowserStep(StepAction.EXPECT_VISIBLE, Target.of(Target.Kind.TEXT, "Map"), null, "The map is there");
            assertSame(check, browser.pressed(check), "a check of hidden words says they are hidden");

            BrowserStep map = browser.pressed(click("Map"));
            assertEquals(new BrowserStep(StepAction.CLICK, Target.role("link", "Map"), null, "Go there"), map);
            browser.perform(map);
            assertEquals(file.toUri() + "#map", browser.address());
            browser.perform(browser.pressed(click("Unfold")));
            browser.perform(new BrowserStep(StepAction.EXPECT_TITLE, null, "Folded", "The button was pressed"));
        }
    }
}
