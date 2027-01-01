package org.jtools.jtests.core;

/*-
 * #%L
 * JTests core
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

import org.junit.jupiter.api.Test;

class FailureSummaryTest {

    private static final String PLAYWRIGHT = """
            Error {
              message='Element is not visible: locator('#cart')
              name='TimeoutError
            }
            Call log:
              - waiting for getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Add to cart"))
            """;

    @Test
    void saysWhatHappenedOnOneLinePlaywrightsOwnMessageWhole() {
        assertEquals("Element is not visible: locator('#cart')", FailureSummary.what(PLAYWRIGHT), "not cut at its quotes");
        assertEquals("Locator expected to have text: Order saved", FailureSummary.what("Locator expected to have text: Order saved\nReceived: …"));
        assertEquals("Not run: step 5 did not pass.", FailureSummary.what("Assumption failed: Not run: step 5 did not pass."));
    }

    @Test
    void saysWhatTheBrowserWaitedForWhenTheCallLogSays() {
        assertEquals("getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(\"Add to cart\"))", FailureSummary.waitingFor(PLAYWRIGHT));
        assertEquals("", FailureSummary.waitingFor("Locator expected to have text: Order saved"));
    }
}
