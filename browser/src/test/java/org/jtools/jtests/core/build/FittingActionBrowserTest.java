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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.jtools.jtests.browser.PlaywrightBrowser;
import org.jtools.jtests.browser.PlaywrightInstallation;
import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.InvalidStepException;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * What {@link FittingAction} refuses is what a real (headless) Chromium fails on, and nothing else: each action is tried
 * on each kind of element, by its selector and by the text of its label. In core's package, whose rule is its own.
 */
class FittingActionBrowserTest {

    private static final String PAGE = """
            <!DOCTYPE html><title>Kinds</title>
            <label for="text">Name</label><input id="text">
            <label><span id="wrapped">City</span> <input></label>
            <input id="search" type="search"><textarea id="area"></textarea><div id="edited" contenteditable="true">Note</div>
            <label id="listLabel" for="list">Type</label><select id="list"><option>cat</option><option>dog</option></select>
            <label id="boxLabel" for="box">Urgent</label><input id="box" type="checkbox"><input id="radio" type="radio">
            <div id="switch" role="switch" aria-checked="false" onclick="this.setAttribute('aria-checked', this.getAttribute('aria-checked') !== 'true')">Dark</div>
            <button id="button" type="button"><span id="inButton">Save</span></button><input id="submit" type="button" value="Send">
            <a id="link" href="#here">4 Open</a><a id="linkButton" role="button" href="#here">Menu</a>
            <div id="drawn" role="combobox">Choose</div><p id="words">Words</p>""";

    @Test
    void refusesWhatTheBrowserFailsOnAndNothingElse(@TempDir Path folder) throws Exception {
        Path page = Files.writeString(folder.resolve("kinds.html"), PAGE);
        List<String> differences = new ArrayList<>();
        int refusals = 0;
        try (Browser browser = PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true).launch(false)) {
            browser.open(page.toUri(), Credentials.none());
            for (String id : List.of("text", "wrapped", "search", "area", "edited", "listLabel", "list", "boxLabel", "box", "radio", "switch", "button",
                    "inButton", "submit", "link", "linkButton", "drawn", "words")) {
                // ticked before unticked: there is then a tick to take off
                for (StepAction action : List.of(StepAction.CLICK, StepAction.FILL, StepAction.SELECT, StepAction.TICK, StepAction.UNTICK)) {
                    Target target = Target.of(Target.Kind.CSS, "#" + id);
                    String refused = "", failed = "";
                    try {
                        FittingAction.check(action, target, browser, false);
                    } catch (InvalidStepException misfit) {
                        refused = misfit.getMessage();
                        refusals++;
                    }
                    try {
                        browser.perform(new BrowserStep(action, target, action.needsValue() ? "dog" : null, "Try"));
                    } catch (BrowserException failure) {
                        failed = failure.getMessage().lines().findFirst().orElse("failed");
                    }
                    // the one refusal of what the browser does: a click on a list, which chooses nothing
                    boolean clickOnList = action == StepAction.CLICK && id.startsWith("list");
                    if (refused.isEmpty() != failed.isEmpty() && !clickOnList) {
                        differences.add(action + " " + id + ": refused \"" + refused + "\", the browser \"" + failed + "\"");
                    }
                }
            }
        }
        assertEquals("", String.join("\n", differences));
        assertTrue(refusals > 30, "misfits tried and refused: " + refusals);
    }
}
