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

import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.port.Browser.TooManyRequests;

/**
 * A site that takes only so many logins at a time, and answers the others 429, too many requests: how long it is left
 * alone before a login is tried again, and when one may be. The rule of the saved tests, a demo, the monkey test, a
 * site's analysis, Build and the building of its proposed tests alike. Nothing but that answer has a login tried again:
 * a wrong password sent again and again could lock the account.
 */
public final class LoginLimit {

    /** How long the site is left alone when it does not say, the longest it is waited for, and how many times. */
    public static final int WAIT_SECONDS = 60, LONGEST_WAIT_SECONDS = 120, MOST_WAITS = 2;

    /** The steps of a login, done on the page as it is. */
    @FunctionalInterface
    public interface LoginSteps {
        void run() throws BrowserException;
    }

    /** A login given up on: the site takes none for now, by none of the tries this rule allows. */
    public static final class GivenUp extends BrowserException {
        private final transient Said said;

        public GivenUp(int seconds) {
            super(givenUp(seconds).english());
            this.said = givenUp(seconds);
        }

        public Said said() { return said; }
    }

    private LoginLimit() {}

    /**
     * Logs in once, on the page just opened: 0 once its steps are done, or how many seconds the site asks to wait when
     * it refused this login with 429 — the page itself, or a request sent as it logs in, the login then not gone
     * through. A login that fails without that answer fails as it does; one that did nothing is told by what follows it.
     */
    public static int attempt(Browser browser, LoginSteps steps) throws BrowserException {
        // read before the first step: what the site refused while the page opened says nothing of this login
        TooManyRequests opening = browser.tooManyRequests(false);
        return opening.thePage() ? opening.seconds() : attemptOpening(browser, steps);
    }

    /** {@link #attempt}, by steps that open the page themselves, and forget what the site refused as it opened. */
    public static int attemptOpening(Browser browser, LoginSteps steps) throws BrowserException {
        try {
            steps.run();
        } catch (BrowserException failure) {
            int seconds = browser.tooManyRequests(true).seconds();
            if (seconds == 0) throw failure;
            return seconds;
        }
        TooManyRequests after = browser.tooManyRequests(true);
        return after.thePage() || after.seconds() > 0 && browser.asksForLogin() ? after.seconds() : 0;
    }

    /** Whether the login is given up on: the site asks for too long, or was waited for {@code waits} times already. */
    public static boolean givesUp(int seconds, int waits) {
        return waits >= MOST_WAITS || seconds > LONGEST_WAIT_SECONDS;
    }

    /** What is said while the site is left alone. */
    public static Said waiting(int seconds) { return Said.of("login.waits", seconds); }

    /** Why a login is given up on. */
    public static Said givenUp(int seconds) { return Said.of("login.limited", seconds); }
}
