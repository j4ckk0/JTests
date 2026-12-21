package org.jtools.jtests.core.variant;

/*-
 * #%L
 * JTests core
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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.util.List;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.StoppableWork;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.port.Browser.PageReaction;
import org.jtools.jtests.core.port.Browsers;
import org.junit.jupiter.api.Test;

/** What the player refuses before it opens a browser, and what it takes as the base's page. */
class VariantPlayerTest {

    private static final Browsers NO_BROWSER = new Browsers() {
        @Override
        public org.jtools.jtests.core.port.Browser launch(boolean visible) {
            throw new AssertionError("no browser opened");
        }

        @Override
        public org.jtools.jtests.core.port.Browser launchToMap() {
            throw new AssertionError("no browser opened");
        }
    };

    @Test
    void refusesATestLoggedInByHandBeforeOpeningAnything() {
        TestPlan byHand = new TestPlan("PayRent", "", URI.create("https://bank.example/"), null, List.of(), true, null, List.of());
        VariantPlayer player = new VariantPlayer(NO_BROWSER, Credentials.none());
        assertThrows(JTestsException.class, () -> player.playLimits(byHand, new StoppableWork("stopped"), (done, of) -> {}));
    }

    @Test
    void takesTheSamePageByItsAddressStatusTitleAndHeadingsNotItsMessages() {
        PageReaction base = reaction("https://bank.example/transfer?id=1", 200, List.of("Transfer sent"), List.of("Rent is on its way."));
        assertTrue(VariantPlayer.samePage(base, reaction("https://bank.example/transfer?id=2", 200, List.of("Transfer sent"), List.of("Éloïse is on its way."))),
                "the query and the messages say back what was typed");
        assertFalse(VariantPlayer.samePage(base, reaction("https://bank.example/transfer", 0, List.of("Transfer sent"), List.of())), "no page served");
        assertFalse(VariantPlayer.samePage(base, reaction("https://bank.example/transfer", 422, List.of("New transfer"), List.of())));
        assertFalse(VariantPlayer.samePage(base, reaction("https://bank.example/error", 200, List.of("Transfer sent"), List.of())));
    }

    private static PageReaction reaction(String url, int status, List<String> headings, List<String> messages) {
        return new PageReaction(url, status, "Bank", headings, messages, List.of(), List.of(), List.of());
    }
}
