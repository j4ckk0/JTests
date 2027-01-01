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
                // an Alt+click on the password typed: still no value sent
                ((PlaywrightBrowser) browser).onPage(page -> page.locator("#secret")
                        .click(new Locator.ClickOptions().setModifiers(List.of(KeyboardModifier.ALT))));
                browser.perform(new BrowserStep(StepAction.CLICK, Target.role("button", "Save"), null, "Save"));
                browser.perform(new BrowserStep(StepAction.CLICK, Target.role("link", "Next page"), null, "Next"));
                // the next page records too
                browser.perform(new BrowserStep(StepAction.CLICK, Target.role("button", "Save"), null, "Save again"));
                awaitCount(shown, 10);
                browser.stopShowing();
                browser.perform(new BrowserStep(StepAction.CLICK, Target.role("button", "Save"), null, "Save, not shown"));
                Thread.sleep(500);

                List<String> said = shown.stream().map(one -> one.kind() + " " + (one.targets().isEmpty() ? "" : one.targets().getFirst().describe())
                        + " " + one.value()).toList();
                assertEquals(List.of("FILL textbox \"City\" Lyon", "PRESS textbox \"City\" Enter", "SECRET textbox \"Secret\" ",
                        "TICK checkbox \"Send me news\" ", "SELECT combobox \"Size\" Large", "CHECK text \"Total: 12 euros\" Total: 12 euros",
                        "SECRET textbox \"Secret\" ",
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

    @Test
    void whatItTellsPlaysAgainTheFieldBeingTypedAndAnotherOriginIncluded() throws Exception {
        try (FixtureApplication application = new FixtureApplication()) {
            Browser browser = PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true).launch(false);
            try {
                browser.open(application.url("/showing"), Credentials.none());
                List<Shown> shown = new CopyOnWriteArrayList<>();
                browser.startShowing(shown::add);
                browser.perform(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.LABEL, "Code"), "424242", "Type the code"));
                browser.perform(new BrowserStep(StepAction.SELECT, Target.of(Target.Kind.LABEL, "Size"), "Large", "Choose large"));
                browser.perform(new BrowserStep(StepAction.CLICK, Target.role("button", "Save"), null, "Save"));
                browser.perform(new BrowserStep(StepAction.CLICK, Target.role("link", "Elsewhere"), null, "Elsewhere"));
                // on the other origin: a field typed in, then Done before it is left
                ((PlaywrightBrowser) browser).onPage(page -> page.waitForURL("**/showing?elsewhere"));
                awaitCount(shown, 4);
                Thread.sleep(400);   // the mark set on the new origin at the owner's next turn
                ((PlaywrightBrowser) browser).onPage(page -> page.getByLabel("City", new com.microsoft.playwright.Page.GetByLabelOptions().setExact(true))
                        .pressSequentially("Paris"));
                browser.finishShowing();

                List<String> said = shown.stream().map(one -> one.kind() + " " + one.targets().getFirst().describe() + " " + one.value()).toList();
                assertEquals(List.of("SECRET textbox \"Code\" ", "SELECT combobox \"Size\" Large", "CLICK button \"Save\" ",
                        "CLICK link \"Elsewhere\" ", "FILL textbox \"City\" Paris"), said);
                assertFalse(shown.toString().contains("424242"), "a one-time code never leaves the page");

                // played again from the start, as Done does: each first target finds its element alone, and does it
                browser.open(application.url("/showing"), Credentials.none());
                for (Shown action : shown.subList(1, shown.size())) {
                    Target target = action.targets().getFirst();
                    assertEquals(1, browser.count(target), "found alone: " + target.describe());
                    StepAction step = switch (action.kind()) {
                        case CLICK -> StepAction.CLICK;
                        case SELECT -> StepAction.SELECT;
                        case FILL -> StepAction.FILL;
                        default -> throw new AssertionError(action);
                    };
                    browser.perform(new BrowserStep(step, target, action.value().isEmpty() ? null : action.value(), "again"));
                }
                assertTrue(browser.snapshot().url().contains("localhost"), browser.snapshot().url());
                // a field is listed by its label, never by what it holds
                browser.open(application.url("/showing"), Credentials.none());
                String elements = browser.snapshot().elements();
                assertFalse(elements.contains("\"Dear Bob\""), elements);
            } finally {
                browser.close();
            }
        }
    }

    private static void awaitCount(List<Shown> shown, int count) throws InterruptedException {
        for (int i = 0; i < 100 && shown.size() < count; i++) Thread.sleep(50);
    }
}
