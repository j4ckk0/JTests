package org.jtools.jtests.browser;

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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.io.TempDir;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import javax.imageio.ImageIO;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.Test;

/** The highlight drawn on the page and taken off it, and filmed; its screenshot is left in browser/target/ to be looked at. */
class StepHighlighterTest {

    @Test
    void drawsTheStepThenLeavesThePageAsItWas() throws Exception {
        try (FixtureApplication application = new FixtureApplication();
             Browser browser = PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true).launch(false)) {
            browser.open(application.url("/home"), new Credentials(FixtureApplication.USERNAME, FixtureApplication.PASSWORD));
            browser.snapshot();   // waits for the page to settle: the screenshots must differ by the highlight only
            byte[] before = browser.screenshot();
            browser.highlight(new BrowserStep(StepAction.CLICK, Target.role("link", "Orders"), null, "Open the orders to create a new one"), 1);
            byte[] highlighted = browser.screenshot();
            Files.write(Path.of("browser/target/highlight.png"), highlighted);
            browser.clearHighlight();
            assertFalse(Arrays.equals(before, highlighted), "the highlight shows");
            assertArrayEquals(before, browser.screenshot(), "and goes");
        }
    }

    @Test
    void showsTheCaptionAloneAtOnceForAnElementThePageLacks() throws Exception {
        try (FixtureApplication application = new FixtureApplication();
             Browser browser = PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true).launch(false)) {
            browser.open(application.url("/home"), new Credentials(FixtureApplication.USERNAME, FixtureApplication.PASSWORD));
            browser.snapshot();
            byte[] before = browser.screenshot();
            long start = System.nanoTime();
            // a check of what the site should show and does not: kept, and highlighted by its caption
            browser.highlight(new BrowserStep(StepAction.EXPECT_VISIBLE, Target.of(Target.Kind.TEXT, "Your cart is empty"), null, "The cart is empty"), 4);
            long millis = (System.nanoTime() - start) / 1_000_000;
            assertTrue(millis < 5_000, "never waits for the element: " + millis + " ms");
            assertFalse(Arrays.equals(before, browser.screenshot()), "the caption shows");
            browser.clearHighlight();
        }
    }

    @Test
    void filmsThePageWithItsHighlightThenEndsOnThePageAsItIsLeft() throws Exception {
        List<Browser.Frame> frames = new CopyOnWriteArrayList<>();
        try (FixtureApplication application = new FixtureApplication();
             Browser browser = PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true).launch(false)) {
            browser.open(application.url("/home"), new Credentials(FixtureApplication.USERNAME, FixtureApplication.PASSWORD));
            browser.snapshot();
            browser.startFilming(frames::add);
            browser.highlight(new BrowserStep(StepAction.CLICK, Target.role("link", "Orders"), null, "Open the orders to create a new one"), 1);
            browser.snapshot();
            assertTrue(frames.stream().anyMatch(frame -> highlighted(frame) > 100), "the highlight drawn is filmed");
            browser.clearHighlight();
            browser.stopFilming();
            int filmed = frames.size();
            Browser.Frame last = frames.getLast();
            assertEquals(0, highlighted(last), "the film ends on the page as it was left: the highlight taken off");
            assertTrue(last.millis() > System.currentTimeMillis() - 60_000, "painted now, in milliseconds since the epoch");
            browser.snapshot();
            assertEquals(filmed, frames.size(), "nothing once stopped");
            browser.stopFilming();
        }
    }

    /** How many pixels of a frame have the highlight's orange. */
    private static int highlighted(Browser.Frame frame) {
        try {
            BufferedImage picture = ImageIO.read(new ByteArrayInputStream(frame.jpeg()));
            int orange = 0;
            for (int x = 0; x < picture.getWidth(); x++) {
                for (int y = 0; y < picture.getHeight(); y++) {
                    int rgb = picture.getRGB(x, y);
                    if (Math.abs((rgb >> 16 & 0xff) - 0xe8) < 24 && Math.abs((rgb >> 8 & 0xff) - 0x59) < 24 && Math.abs((rgb & 0xff) - 0x0c) < 24) orange++;
                }
            }
            return orange;
        } catch (java.io.IOException unreadable) {
            throw new java.io.UncheckedIOException(unreadable);
        }
    }

    @Test
    void aPageLeftAsItsFrameIsRemovedIsNoFailure(@TempDir Path folder) throws Exception {
        Path page = Files.writeString(folder.resolve("leaving.html"), "<!DOCTYPE html><title>Leaving</title><script>setTimeout(() => location.reload(), 1)</script>");
        try (Browser browser = PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true).launch(false)) {
            browser.open(page.toUri(), Credentials.none());
            // it reloads itself again and again: some of these come as it goes
            for (int i = 0; i < 1000; i++) browser.clearHighlight();
        }
    }
}
