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

import java.util.List;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.Browser.FieldLimits;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.Test;

/** What a field accepts, read in a real (headless) Chromium from the attributes the page gives it. */
class FieldReaderTest {

    @Test
    void readsWhatEachFieldAcceptsAndWhichIsSecret() throws Exception {
        try (FixtureApplication application = new FixtureApplication()) {
            Browser browser = PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true).launch(false);
            try {
                browser.open(application.url("/transfer"), Credentials.none());
                assertEquals(new FieldLimits("spinbutton", "number", true, "1", "5000", "0.01", -1, -1, "", List.of(), false),
                        browser.limits(Target.of(Target.Kind.LABEL, "Amount")));
                assertEquals(new FieldLimits("textbox", "", true, "", "", "", 2, 18, "", List.of(), false),
                        browser.limits(Target.of(Target.Kind.LABEL, "Reference")));
                assertEquals("[0-9]{5}", browser.limits(Target.of(Target.Kind.LABEL, "Postcode")).pattern());
                assertEquals(List.of("Flat 4B rent", "Water", "Gas"), browser.limits(Target.of(Target.Kind.LABEL, "Payee")).options());
                assertEquals("combobox", browser.limits(Target.of(Target.Kind.LABEL, "Payee")).control());
                assertEquals(true, browser.limits(Target.of(Target.Kind.LABEL, "Card")).secret(), "a card's number: never typed in");
            } finally {
                browser.close();
            }
        }
    }
}
