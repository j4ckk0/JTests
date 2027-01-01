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

import com.microsoft.playwright.PlaywrightException;

import org.junit.jupiter.api.Test;

class PlaywrightBrowserTest {

    @Test
    void saysAFailureInOneSentence() {
        assertEquals("Not a checkbox or radio button", PlaywrightBrowser.readable(new PlaywrightException(
                "Error {\n  message='Not a checkbox or radio button\nCall log:\n  - waiting for locator'\n  name='Error'\n}")));
        assertEquals("Timeout 15000ms exceeded.", PlaywrightBrowser.readable(new PlaywrightException(
                "Timeout 15000ms exceeded.\nCall log:\n  - waiting for getByText(\"Save\")")));
        assertEquals("Element is not visible: locator('#cart')", PlaywrightBrowser.readable(new PlaywrightException(
                "Error {\n  message='Element is not visible: locator('#cart')\n  name='Error'\n}")), "not cut at a quote");
    }
}
