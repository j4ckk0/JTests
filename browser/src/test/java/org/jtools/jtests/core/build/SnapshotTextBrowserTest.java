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
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.file.Files;
import java.nio.file.Path;

import org.jtools.jtests.browser.PlaywrightBrowser;
import org.jtools.jtests.browser.PlaywrightInstallation;
import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Checks that copy a text of the snapshot no element holds as it is, on a real (headless) Chromium. */
class SnapshotTextBrowserTest {

    private static final String PAGE = """
            <!DOCTYPE html><title>Notes</title>
            <p>Buy milk and eggs <span role="button" tabindex="0">#shop</span></p>
            <ul hidden><li>internal</li></ul>
            <div style="display:flex"><span><span>internal</span></span><span>0 monitors</span></div>
            <div>Total <b>12</b></div><div>Paid <b>12</b></div>
            <input type="checkbox" aria-label="Post the letter #home" checked> <input type="checkbox" aria-label="Water the plants">
            """;

    @TempDir
    private Path folder;

    private static BrowserStep check(StepAction action, String text, String value) {
        return new BrowserStep(action, Target.of(Target.Kind.TEXT, text), value, "Check it");
    }

    @Test
    void checksTheElementThatShowsWhatTheSnapshotSays() throws Exception {
        try (Browser browser = PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true).launch(false)) {
            browser.open(Files.writeString(folder.resolve("notes.html"), PAGE).toUri(), Credentials.none());
            String tree = browser.snapshot().ariaTree();

            BrowserStep sentence = check(StepAction.EXPECT_TEXT, "Buy milk and eggs", "Buy milk and eggs");
            assertEquals(0, browser.count(sentence.target()), "no element holds that sentence alone: " + tree);
            BrowserStep shown = SnapshotText.found(sentence, tree, "Check there is a note about milk", browser);
            assertEquals(":text(\"Buy milk and eggs\"):visible", shown.target().text());
            browser.perform(shown);

            BrowserStep joined = SnapshotText.found(check(StepAction.EXPECT_TEXT, "internal 0 monitors", "internal"), tree, "Check the tag internal exists", browser);
            assertEquals(":text-is(\"internal\"):visible", joined.target().text(), "two elements side by side, the one hidden left out: " + tree);
            browser.perform(joined);

            BrowserStep ticked = SnapshotText.found(check(StepAction.EXPECT_TEXT, "Post the letter #home [checked]", "Post the letter is ticked"), tree,
                    "Make sure posting the letter is already ticked off", browser);
            assertEquals(StepAction.EXPECT_TICKED, ticked.action());
            assertEquals(Target.role("checkbox", "Post the letter #home"), ticked.target());
            browser.perform(ticked);

            assertNull(SnapshotText.found(check(StepAction.EXPECT_TEXT, "Buy bread", "Buy bread"), tree, "Check there is a note about bread", browser),
                    "not on the page: the defect the test may find");
            assertNull(SnapshotText.found(check(StepAction.EXPECT_TEXT, "Buy milk and eggs", "Buy bread"), tree, "Check the note says bread", browser),
                    "the value expected is not what it shows");
            assertNull(SnapshotText.found(check(StepAction.EXPECT_TEXT, "Water the plants [checked]", "ticked"), tree, "Check the plants are ticked", browser),
                    "a box not ticked");
            assertNull(SnapshotText.found(check(StepAction.EXPECT_TEXT, "Post the letter #home [checked]", "not ticked"), tree,
                    "Vérifie que la lettre n'est pas cochée", browser), "asked not ticked, and ticked: the defect");
        }
    }
}
