package org.jtools.jtests.core.guide;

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

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.guide.GuideSession.Connection;
import org.jtools.jtests.core.port.GuidedBrowser;
import org.jtools.jtests.core.port.GuidedBrowser.BrowserException;
import org.jtools.jtests.core.script.GuidedTest;
import org.jtools.jtests.core.step.GuideStep;
import org.jtools.jtests.core.step.PlanStep;

/**
 * A saved test's plan shown in the chat's browser, one step at each Next: the step about to be done highlighted with
 * its explanation, then done and its expected result checked; a failure ends it, with why. {@link GuideSession}'s lock
 * guards it.
 */
final class Demo {

    private GuidedTest plan;
    /** The index, in the plan's steps, of the step shown: the one Next does. */
    private int next;
    /** Whether the page the guide started from was gone to: after the login, which may be by hand. */
    private boolean opened;
    /** Why it stopped before its end: a step that could not be done, an expected result that did not hold. */
    private String failure;

    /**
     * Opens the plan's site in a new browser window and starts the demo: logged in with {@code login} when the plan
     * logs in — or left to the user, in the window, when its login is by hand —, then its first step highlighted.
     * The message to show.
     */
    String open(SiteConnection site, String siteId, GuidedTest shown, Credentials login) throws BrowserException {
        String opened = site.open(siteId, shown.url(), shown.loginSteps().isEmpty() ? Credentials.none() : login);
        start(shown);
        if (shown.loggedInByHand()) site.askLoginByHand();
        if (site.connection() == Connection.LOGIN_BY_HAND) {
            return "Log in by hand in the browser window, then say you are logged in: the demo goes on from there.";
        }
        try {
            begin(site);
        } catch (BrowserException failure) {
            fail("The demo could not start: " + site.scrub(failure.getMessage()));
        }
        return opened;
    }

    /**
     * Does the step shown and checks its expected result, then highlights the next; a step that cannot be done, or
     * an expected result that does not hold, ends the demo there. The message to show.
     */
    String next(SiteConnection site) {
        GuidedBrowser browser = site.loggedInBrowser();
        try {
            if (!opened) {
                // after a login by hand: the demo starts here
                begin(site);
                return "";
            }
            browser.clearHighlight();
        } catch (BrowserException failure) {
            fail("The demo could not go on: " + site.scrub(failure.getMessage()));
            return "";
        }
        PlanStep step = current();
        int number = currentNumber();
        try {
            browser.perform(step.action());
        } catch (BrowserException failure) {
            fail("Step " + number + " could not be done: " + site.scrub(failure.getMessage()));
            return "";
        }
        if (step.expected() != null) {
            try {
                browser.perform(step.expected());
            } catch (BrowserException doesNotHold) {
                fail("Step " + number + " was done, but its expected result does not hold: " + site.scrub(doesNotHold.getMessage()));
                return "";
            }
        }
        advance();
        if (isOver()) return "The demo is over: every step was done.";
        try {
            browser.highlight(current().action(), currentNumber());
        } catch (BrowserException failure) {
            fail("The next step cannot be shown: " + site.scrub(failure.getMessage()));
        }
        return "";
    }

    /** The demo's start, once logged in: the page the guide started from, then the first step highlighted. */
    private void begin(SiteConnection site) throws BrowserException {
        GuidedBrowser browser = site.loggedInBrowser();
        if (plan.start() != null) browser.perform(plan.start());
        opened = true;
        if (!isOver()) browser.highlight(current().action(), currentNumber());
    }

    /** What the page shows of it; null when there is no demo. */
    GuideSession.DemoState state() {
        if (plan == null) return null;
        return new GuideSession.DemoState(plan.className(), plan.request(), plan.hasLogin(), plan.steps(), plan.firstStepNumber(),
                isOver() ? 0 : currentNumber(), isOver(), failure);
    }

    void start(GuidedTest shown) {
        plan = shown;
        next = 0;
        opened = false;
        failure = null;
    }

    void stop() {
        plan = null;
        next = 0;
        opened = false;
        failure = null;
    }

    boolean isOn() { return plan != null; }

    GuidedTest plan() { return plan; }

    /** The step highlighted in the browser now: the one Next does, once the demo has opened; null otherwise. */
    GuideStep highlighted() { return opened && !isOver() ? current().action() : null; }

    /** The step Next does; null once the demo is over. */
    PlanStep current() { return isOver() ? null : plan.steps().get(next); }

    /** The number the step shown bears: the login, when there is one, is step 1. */
    int currentNumber() { return plan.stepNumber(next); }

    void advance() { next++; }

    /** Over: every step done, or one failed. */
    boolean isOver() { return failure != null || next >= plan.steps().size(); }

    void fail(String why) { failure = why; }

    String failure() { return failure; }
}
