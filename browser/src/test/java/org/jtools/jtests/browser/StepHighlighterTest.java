package org.jtools.jtests.browser;

/*-
 * #%L
 * JTests browser
 * %%
 * Copyright (C) 2026 jtools.org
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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.port.GuidedBrowser;
import org.jtools.jtests.core.step.GuideStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.Test;

/** The highlight drawn on the page and taken off it; its screenshot is left in browser/target/ to be looked at. */
class StepHighlighterTest {

    @Test
    void drawsTheStepThenLeavesThePageAsItWas() throws Exception {
        try (FixtureApplication application = new FixtureApplication();
             GuidedBrowser browser = PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true).launch(false)) {
            browser.open(application.url("/home"), new Credentials(FixtureApplication.USERNAME, FixtureApplication.PASSWORD));
            browser.snapshot();   // waits for the page to settle: the screenshots must differ by the highlight only
            byte[] before = browser.screenshot();
            browser.highlight(new GuideStep(StepAction.CLICK, Target.role("link", "Orders"), null, "Open the orders to create a new one"), 1);
            byte[] highlighted = browser.screenshot();
            Files.write(Path.of("browser/target/highlight.png"), highlighted);
            browser.clearHighlight();
            assertFalse(Arrays.equals(before, highlighted), "the highlight shows");
            assertArrayEquals(before, browser.screenshot(), "and goes");
        }
    }
}
