package org.jtools.jtests.core.build;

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

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.UnaryOperator;

import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.step.BrowserStep;

/**
 * The checks that did not hold when Build last did them, and why: kept all the same — the test says what the site
 * should do, and fails there until it does — and stepped over, a check never changing the page. Each is forgotten
 * once it holds, all of them once another test is worked on. Used under the Build session's lock.
 */
final class FailingChecks {

    private final Map<BrowserStep, Said> why = new HashMap<>();
    /** The site's login taken out of the page's words said. */
    private final UnaryOperator<String> scrub;

    FailingChecks(UnaryOperator<String> scrub) { this.scrub = scrub; }

    /** A check that did not hold on the browser's page: noted with why, which it says. */
    Said failed(Browser browser, BrowserStep check) {
        Said reason = whyItFails(browser, check);
        why.put(check, reason);
        return reason;
    }

    /** A check that holds now: no longer said failing. */
    void held(BrowserStep check) { why.remove(check); }

    /** Why that check did not hold; nothing when it did. */
    Said of(BrowserStep check) { return why.getOrDefault(check, Said.NOTHING); }

    /** Another test worked on, or none: what failed in the last one is no longer said. */
    void forget() { why.clear(); }

    /** The steps of {@code test} whose check did not hold, by number, and why: the first of a step's. */
    Map<Integer, Said> steps(TestPlan test) {
        Map<Integer, Said> failing = new LinkedHashMap<>();
        if (why.isEmpty()) return failing;
        for (int i = 0; i < test.steps().size(); i++) {
            for (BrowserStep statement : test.steps().get(i).statements()) {
                Said reason = why.get(statement);
                if (reason != null) failing.putIfAbsent(test.stepNumber(i), reason);
            }
        }
        return failing;
    }

    /**
     * Why a check does not hold, in the page's language: its element is not on the page, or several are, which a check
     * cannot tell apart; its text is another, or it is not shown. Scrubbed of the site's login, as all the page's words are.
     */
    private Said whyItFails(Browser browser, BrowserStep check) {
        int found;
        try {
            found = check.target() == null ? 1 : browser.count(check.target());
        } catch (BrowserException unread) {
            found = -1;
        }
        String element = check.target() == null ? "" : scrub.apply(check.target().describe());
        if (found == 0) return Said.of("session.checkAbsent", element);
        if (found > 1) return Said.of("session.checkSeveral", element, found);
        if (found < 0) return Said.of("session.checkUnread", element);
        return switch (check.action()) {
            case EXPECT_TEXT -> Said.of("session.checkTextDiffers", element, scrub.apply(check.value()));
            case EXPECT_VALUE, EXPECT_SELECTED -> Said.of("session.checkValueDiffers", element, scrub.apply(check.value()));
            case EXPECT_TITLE -> Said.of("session.checkTitleDiffers", scrub.apply(check.value()));
            case EXPECT_TICKED -> Said.of("session.checkNotTicked", element);
            case EXPECT_UNTICKED -> Said.of("session.checkTicked", element);
            default -> Said.of("session.checkHidden", element);
        };
    }
}
