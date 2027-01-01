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

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.Browser.PageReaction;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.Test;

/** How a page took a step, read in a real (headless) Chromium: what a variant of a test is told by. */
class ReactionWatcherTest {

    private static final Target AMOUNT = Target.of(Target.Kind.LABEL, "Amount"), REFERENCE = Target.of(Target.Kind.LABEL, "Reference");

    @Test
    void tellsTheFieldsRefusedThePageRefusingAndThePageTakingIt() throws Exception {
        try (FixtureApplication application = new FixtureApplication()) {
            Browser browser = PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true).launch(false);
            try {
                browser.open(application.url("/transfer"), Credentials.none());
                PageReaction opened = browser.reaction();
                assertEquals(200, opened.status());
                assertEquals(List.of("New transfer"), opened.headings());
                assertTrue(opened.invalidFields().stream().anyMatch(field -> field.startsWith("Amount: ")), "a required field, empty: " + opened);

                // above what the field allows: the browser keeps the form, and says why
                browser.perform(new BrowserStep(StepAction.FILL, AMOUNT, "6000", "Type the amount"));
                browser.perform(new BrowserStep(StepAction.FILL, REFERENCE, "Rent", "Type the reference"));
                browser.perform(new BrowserStep(StepAction.CLICK, Target.role("button", "Continue"), null, "Continue"));
                PageReaction refusedHere = browser.reaction();
                assertEquals(0, refusedHere.status(), "no page was served");
                assertTrue(refusedHere.url().endsWith("/transfer"));
                assertEquals(1, refusedHere.invalidFields().size(), refusedHere.toString());
                assertTrue(refusedHere.invalidFields().getFirst().matches("Amount: .+"), refusedHere.toString());

                // within it, above the bank's daily limit: the page served says no
                browser.perform(new BrowserStep(StepAction.FILL, AMOUNT, "4999", "Type the amount"));
                browser.perform(new BrowserStep(StepAction.CLICK, Target.role("button", "Continue"), null, "Continue"));
                PageReaction refusedThere = browser.reaction();
                assertEquals(422, refusedThere.status());
                assertEquals(List.of("Above your daily limit of 1000."), refusedThere.messages(), "drawn after the page loaded: read once settled");

                // taken: the transfer's own page, whose script asks the bank's API for its receipt
                browser.open(application.url("/transfer"), Credentials.none());
                browser.perform(new BrowserStep(StepAction.FILL, AMOUNT, "500", "Type the amount"));
                browser.perform(new BrowserStep(StepAction.FILL, REFERENCE, "Café", "Type the reference"));
                browser.perform(new BrowserStep(StepAction.CLICK, Target.role("button", "Continue"), null, "Continue"));
                PageReaction taken = browser.reaction();
                assertEquals(200, taken.status());
                assertEquals(List.of("Transfer sent", "Reference: Café"), taken.headings());
                assertEquals(List.of("[role=\"status\"]"), taken.messageElements());
                assertEquals(List.of("GET /api/receipt → 500"), taken.failedRequests(), "a request the server refused, by its path alone");
            } finally {
                browser.close();
            }
        }
    }

    @Test
    void tellsTheDialogsAPageOpenedAndTheErrorsItsScriptsWrote() throws Exception {
        try (FixtureApplication application = new FixtureApplication()) {
            Browser browser = PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true).launch(false);
            try {
                browser.open(application.url("/transfer"), Credentials.none());
                browser.reaction();
                browser.perform(new BrowserStep(StepAction.CLICK, Target.role("button", "Cancel"), null, "Cancel"));
                PageReaction cancelled = browser.reaction();
                assertEquals(List.of("Cancel this transfer?"), cancelled.dialogs());
                assertEquals(List.of("Transfer cancelled"), cancelled.scriptErrors());
                assertEquals(List.of(), browser.reaction().dialogs(), "forgotten once read");
            } finally {
                browser.close();
            }
        }
    }

    @Test
    void takesTheSitesOtherHostsForItsOwnAndNeverAnotherSites() {
        assertTrue(ReactionWatcher.sameSite("www.shop.example", "api.shop.example"), "the site's API on its own host");
        assertTrue(ReactionWatcher.sameSite("127.0.0.1", "127.0.0.1"));
        assertFalse(ReactionWatcher.sameSite("www.shop.example", "ads.tracker.example"));
        assertFalse(ReactionWatcher.sameSite("127.0.0.1", "127.0.0.2"), "two addresses by number are two sites");
    }
}
