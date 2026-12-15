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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.options.KeyboardModifier;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.Browser.Shown;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.Test;

/** "Let me show you" in a real (headless) Chromium: what the page tells of a person's actions, Playwright playing them. */
class ShowingRecorderTest {

    @Test
    void tellsWhatThePersonDoesNeverAPasswordNorAnAltClickDone() throws Exception {
        try (FixtureApplication application = new FixtureApplication()) {
            Browser browser = PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true).launch(false);
            try {
                browser.open(application.url("/showing"), Credentials.none());
                List<Shown> shown = new CopyOnWriteArrayList<>();
                browser.startShowing(shown::add);
                browser.perform(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.LABEL, "City"), "Lyon", "Type the city"));
                browser.perform(new BrowserStep(StepAction.PRESS, Target.of(Target.Kind.LABEL, "City"), "Enter", "Press Enter"));
                browser.perform(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.LABEL, "Secret"), "hunter2", "Type the secret"));
                browser.perform(new BrowserStep(StepAction.TICK, Target.of(Target.Kind.LABEL, "Send me news"), null, "Tick the news"));
                browser.perform(new BrowserStep(StepAction.SELECT, Target.of(Target.Kind.LABEL, "Size"), "Large", "Choose large"));
                ((PlaywrightBrowser) browser).onPage(page -> page.getByText("Total: 12 euros")
                        .click(new Locator.ClickOptions().setModifiers(List.of(KeyboardModifier.ALT))));
                browser.perform(new BrowserStep(StepAction.CLICK, Target.role("button", "Save"), null, "Save"));
                browser.perform(new BrowserStep(StepAction.CLICK, Target.role("link", "Next page"), null, "Next"));
                // the next page records too
                browser.perform(new BrowserStep(StepAction.CLICK, Target.role("button", "Save"), null, "Save again"));
                awaitCount(shown, 9);
                browser.stopShowing();
                browser.perform(new BrowserStep(StepAction.CLICK, Target.role("button", "Save"), null, "Save, not shown"));
                Thread.sleep(500);

                List<String> said = shown.stream().map(one -> one.kind() + " " + (one.targets().isEmpty() ? "" : one.targets().getFirst().describe())
                        + " " + one.value()).toList();
                assertEquals(List.of("FILL textbox \"City\" Lyon", "PRESS textbox \"City\" Enter", "SECRET textbox \"Secret\" ",
                        "TICK checkbox \"Send me news\" ", "SELECT combobox \"Size\" Large", "CHECK text \"Total: 12 euros\" Total: 12 euros",
                        "CLICK button \"Save\" ", "CLICK link \"Next page\" ", "CLICK button \"Save\" "), said);
                assertFalse(shown.toString().contains("hunter2"), "a password never leaves the page");
                // the Alt+click was a check only: the page's text is still its own
                assertEquals(1, browser.count(Target.of(Target.Kind.TEXT, "Saved")), "Save clicked on the second page only once shown");
                assertTrue(browser.hasWindow() == false, "headless here");
            } finally {
                browser.close();
            }
        }
    }

    private static void awaitCount(List<Shown> shown, int count) throws InterruptedException {
        for (int i = 0; i < 100 && shown.size() < count; i++) Thread.sleep(50);
    }
}
