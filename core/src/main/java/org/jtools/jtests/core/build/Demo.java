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

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.LoginLimit;
import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;

/**
 * A test shown in a browser window from its very start, one step at a time — at each Next, or played by the
 * {@link DemoPlayer}: opening the site, the login typed field by field (or left to a person, by hand), then the test's
 * steps; each highlighted with its explanation, then done as a person would and its expected result checked; a
 * failure ends it, with why. A site that takes no login for now ({@link LoginLimit}) leaves the demo at its step until
 * {@link #waitLeft} is over: the demo never waits itself, its lock would hold Pause and Stop meanwhile. {@link
 * BuildSession}'s lock guards it.
 */
final class Demo {

    /**
     * A step of the demo: its number, what it says it does, the actions that do it — the login's are its fields —,
     * its expected result; {@code byHand} for a login a person does.
     */
    private record Shown(int number, String caption, List<BrowserStep> actions, BrowserStep expected, boolean byHand) {}

    private TestPlan plan;
    private List<Shown> steps = List.of();
    /** The index, in the demo's steps, of the step shown: the one Next does. */
    private int next;
    /** Whether the person was asked to log in by hand, at the step that is that login. */
    private boolean askedByHand;
    /** Why it stopped before its end: a step that could not be done, an expected result that did not hold. */
    private Said failure;
    /** Why the step shown waits: the site takes no login for now; null when it does not. */
    private Said waiting;
    /** When the step shown may be tried again, on {@link System#nanoTime}'s clock, once {@link #waiting}; and how many times it waited. */
    private long againAt;
    private int waits;

    /**
     * Opens the plan's site anew in a browser window, not logged in — the login is a step of the demo, typed with
     * {@code login}, the site's login given this session —, and highlights its first step: opening the site.
     */
    Said open(SiteConnection site, String siteId, TestPlan shown, Credentials login) throws BrowserException {
        site.openForDemo(siteId, shown.url(), login);
        start(shown);
        site.browser().highlight(steps.getFirst().actions().getFirst(), steps.getFirst().number());
        return Said.of("demo.starts");
    }

    /**
     * Does the step shown and checks its expected result, then highlights the next; a step that cannot be done, or
     * an expected result that does not hold, ends the demo there. A login by hand waits for the person. A login the
     * site takes not for now leaves the step to be done again after {@link #waitLeft}; asked before, nothing is sent to
     * the site. The message to show.
     */
    Said next(SiteConnection site) {
        Shown step = steps.get(next);
        if (step.byHand()) {
            if (!askedByHand) {
                askedByHand = true;
                site.askLoginByHand();
                return Said.of("demo.logInByHand");
            }
            site.requireLoggedIn();
            return advanceAndShow(site);
        }
        Browser browser = site.loggedInBrowser();
        if (!waitLeft().isZero()) return waiting;
        try {
            int seconds = doActions(browser, step);
            if (seconds > 0) {
                if (LoginLimit.givesUp(seconds, waits)) {
                    fail(LoginLimit.givenUp(seconds));
                    return Said.NOTHING;
                }
                waits++;
                waiting = LoginLimit.waiting(seconds);
                againAt = System.nanoTime() + Duration.ofSeconds(seconds + 1).toNanos();
                return waiting;
            }
            waiting = null;
        } catch (BrowserException failure) {
            fail(Said.of("demo.notDone", step.number(), site.scrub(failure.getMessage())));
            return Said.NOTHING;
        }
        if (step.expected() != null) {
            try {
                browser.highlight(step.expected(), step.number());
                browser.demonstrate(step.expected());
                browser.clearHighlight();
            } catch (BrowserException doesNotHold) {
                fail(Said.of("demo.doesNotHold", step.number(), site.scrub(doesNotHold.getMessage())));
                return Said.NOTHING;
            }
        }
        return advanceAndShow(site);
    }

    /**
     * Does the step's actions: 0 once done, or the seconds the site asks to wait when it takes no login for now — asked
     * of a test that logs in by its form only, as it opens the site and as it logs in.
     */
    private int doActions(Browser browser, Shown step) throws BrowserException {
        int login = step.number() == TestPlan.LOGIN_STEP ? plan.loginSteps().size() : 0;
        if (login > 0) {
            // tried again: from the site's first page, the refusal left behind
            if (waiting != null) browser.perform(steps.getFirst().actions().getFirst());
            int seconds = LoginLimit.attempt(browser, () -> demonstrate(browser, step.number(), step.actions().subList(0, login)));
            if (seconds > 0) return seconds;
        }
        demonstrate(browser, step.number(), step.actions().subList(login, step.actions().size()));
        if (step.number() != TestPlan.OPEN_STEP || plan.loginSteps().isEmpty()) return 0;
        Browser.TooManyRequests opening = browser.tooManyRequests(false);
        return opening.thePage() ? opening.seconds() : 0;
    }

    /** Actions done as a person would, each highlighted while the pointer goes to it. */
    private static void demonstrate(Browser browser, int number, List<BrowserStep> actions) throws BrowserException {
        for (BrowserStep action : actions) {
            if (action.target() != null) browser.highlight(action, number);
            browser.demonstrate(action);
            browser.clearHighlight();
        }
    }

    /** Whether the step shown is to be done again, the site taking no login for now. */
    boolean isWaiting() { return waiting != null && !isOver(); }

    /** How long the site is still left alone before the step shown is done again; zero when it may be done now. */
    Duration waitLeft() {
        return isWaiting() ? Duration.ofNanos(Math.max(0, againAt - System.nanoTime())) : Duration.ZERO;
    }

    /** The next step highlighted; the end said when there is none. */
    private Said advanceAndShow(SiteConnection site) {
        next++;
        if (isOver()) return Said.of("demo.over");
        Shown shown = steps.get(next);
        if (shown.byHand()) return Said.NOTHING;
        try {
            site.browser().highlight(shown.actions().getFirst(), shown.number());
        } catch (BrowserException failure) {
            fail(Said.of("demo.cannotShow", shown.number(), site.scrub(failure.getMessage())));
        }
        return Said.NOTHING;
    }

    /** What the page shows of it, {@code playing} when its steps are played one after another; null when there is no demo. */
    BuildState.DemoState state(boolean playing) {
        if (plan == null) return null;
        return new BuildState.DemoState(isOver() ? 0 : currentNumber(), isOver(), failure, playing, playing && isWaiting() ? waiting : null);
    }

    /** The demo's steps: opening the site, the login, then the plan's — the page it starts from gone to after the login. */
    void start(TestPlan shown) {
        plan = shown;
        List<Shown> all = new ArrayList<>();
        List<BrowserStep> opening = new ArrayList<>(List.of(
                new BrowserStep(StepAction.NAVIGATE, null, shown.url().toString(), "Open the site.")));
        all.add(new Shown(TestPlan.OPEN_STEP, "Open the site", opening, null, false));
        if (shown.loginByHand()) {
            all.add(new Shown(TestPlan.LOGIN_STEP, "Log in by hand", List.of(), null, true));
        } else if (!shown.loginSteps().isEmpty()) {
            all.add(new Shown(TestPlan.LOGIN_STEP, "Log in", new ArrayList<>(shown.loginSteps()), null, false));
        }
        if (shown.start() != null) {
            Shown last = all.getLast();
            if (last.byHand()) all.add(new Shown(TestPlan.LOGIN_STEP, "Go where the test starts", List.of(shown.start()), null, false));
            else last.actions().add(shown.start());
        }
        for (int i = 0; i < shown.steps().size(); i++) {
            PlanStep step = shown.steps().get(i);
            all.add(new Shown(shown.stepNumber(i), step.action().caption(), List.of(step.action()), step.expected(), false));
        }
        steps = all;
        next = 0;
        askedByHand = false;
        failure = null;
        waiting = null;
        waits = 0;
    }

    void stop() {
        plan = null;
        steps = List.of();
        next = 0;
        askedByHand = false;
        failure = null;
        waiting = null;
        waits = 0;
    }

    boolean isOn() { return plan != null; }

    /** The action highlighted in the browser now: the first of the step Next does; null once over, or for a login by hand. */
    BrowserStep highlighted() {
        if (isOver()) return null;
        Shown shown = steps.get(next);
        return shown.byHand() ? null : shown.actions().getFirst();
    }

    /** The number the step shown bears: opening the site is step 1, the login, when there is one, step 2. */
    int currentNumber() { return steps.get(next).number(); }

    /** The class name of the test shown. */
    String testName() { return plan.className(); }

    /** Over: every step done, or one failed. */
    boolean isOver() { return failure != null || next >= steps.size(); }

    void fail(Said why) { failure = why; }
}
