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

import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;
import com.microsoft.playwright.options.LoadState;

/** A page waited for until it has settled, before it is read: what its scripts draw after it has loaded included. */
final class Settling {

    /** How long a page is waited for to settle before it is read. */
    private static final double SETTLE_MS = 3_000;
    /** How long its tree must stay the same, and how long a page is given to draw what a click opens. */
    static final double STABLE_MS = 300;

    private Settling() {}

    /**
     * The page's ARIA tree once it has settled: the network quiet (or 3 s), then the same tree twice in a row (or 3 s more)
     * — what a page's scripts draw after it has loaded must be in what the model reads.
     */
    static String ariaTree(Page page) {
        try {
            page.waitForLoadState(LoadState.NETWORKIDLE, new Page.WaitForLoadStateOptions().setTimeout(SETTLE_MS));
        } catch (PlaywrightException stillBusy) {
            // a page that keeps polling never goes quiet: its tree is compared instead
        }
        return stableTree(page);
    }

    /** The page's ARIA tree once it is the same twice in a row, or after 3 s. */
    static String stableTree(Page page) {
        String tree = page.locator("body").ariaSnapshot();
        long until = System.currentTimeMillis() + (long) SETTLE_MS;
        while (System.currentTimeMillis() < until) {
            page.waitForTimeout(STABLE_MS);
            String again = page.locator("body").ariaSnapshot();
            if (again.equals(tree)) return tree;
            tree = again;
        }
        return tree;
    }
}
