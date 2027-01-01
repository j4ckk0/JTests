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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.Test;

/** Each element listed is found again by its number, alone, in a real (headless) Chromium: what pages of real applications do to names. */
class ElementListerTest {

    private static final String PAGE = """
            <style>nav a { text-transform: uppercase } .icon::before { content: "\\\\f002" }</style>
            <nav><a href="/vets"><span class="icon"></span> <span>Veterinarians</span></a></nav>
            <div class="tile"><p>Apple Juice</p><button aria-label="Add to Basket">+</button></div>
            <div class="tile"><p>Banana Juice</p><button aria-label="Add to Basket">+</button></div>
            <ul><li><button></button></li><li><button></button></li></ul>
            <p><a href="/trial/box">trial/box</a></p><section><a href="/trial/box">trial/box</a></section>
            <label for="city">City</label><input id="city" value="hidden from the list">
            <button>Say "hi" \\\\ bye</button>""";

    @Test
    void findsEachElementListedAloneByItsNumber() throws Exception {
        try (FixtureApplication application = new FixtureApplication();
             PlaywrightBrowser browser = (PlaywrightBrowser) PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true).launch(false)) {
            browser.open(application.url("/showing"), Credentials.none());
            assertNull(browser.listed(1), "no snapshot yet");
            browser.onPage(page -> page.setContent(PAGE));
            List<String> lines = browser.snapshot().elements().lines().toList();
            assertEquals(9, lines.size(), lines.toString());
            for (int number = 1; number <= lines.size(); number++) {
                Target target = browser.listed(number);
                assertNotNull(target, lines.get(number - 1));
                assertEquals(1, browser.count(target), target.describe());
                int at = number - 1;
                browser.onPage(page -> assertTrue((Boolean) browser.locator(target).evaluate("(found, at) => { const all ="
                        + " [...document.querySelectorAll('a, button, input')]; return all[at].contains(found); }", at), target.describe()));
            }
            assertTrue(lines.getFirst().contains("VETERINARIANS"), "listed as the page shows it");
            assertEquals("Veterinarians", browser.listed(1).text(), "found by the name it is written with");
            assertTrue(browser.listed(3).text().contains("Banana Juice"), "told apart by its item, not its place: " + browser.listed(3).text());
            assertEquals(Target.role("textbox", "City"), browser.listed(8));
            assertNull(browser.listed(0));
            assertNull(browser.listed(10));
            browser.onPage(page -> page.evaluate("document.querySelector('#city').remove()"));
            assertNull(browser.listed(8), "gone from the page");
            browser.onPage(page -> page.navigate(application.url("/showing").toString()));
            assertNull(browser.listed(1), "the page listed was left");
        }
    }

    @Test
    void findsAnElementByAnIdMadeUpOnlyWhenNothingElseDoes() throws Exception {
        try (FixtureApplication application = new FixtureApplication();
             PlaywrightBrowser browser = (PlaywrightBrowser) PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true).launch(false)) {
            browser.open(application.url("/showing"), Credentials.none());
            browser.onPage(page -> page.setContent("""
                    <div id="mantine-abcdefghi-item"><button id="mantine-0xpxssq8h-control-ai" aria-expanded="false">Set up AI<span hidden> with its help</span></button></div>
                    <button id="save-all" aria-label="Save"></button><button aria-label="Save"></button>"""));
            List<Target> menu = browser.called("", "Set up AI");
            assertEquals(1, menu.size());
            assertFalse(menu.getFirst().text().contains("mantine"), menu.getFirst().describe());
            assertEquals(1, browser.count(menu.getFirst()));
            browser.snapshot();
            assertEquals("#save-all", browser.listed(2).text(), "an id someone wrote lasts");
        }
    }
}
