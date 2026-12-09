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

import java.util.ArrayList;
import java.util.List;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.guide.GuideSession.Connection;
import org.jtools.jtests.core.port.GuidedBrowser;
import org.jtools.jtests.core.port.GuidedBrowser.BrowserException;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.step.GuideStep;
import org.jtools.jtests.core.step.StepAction;

/**
 * A test shown in a browser window from its very start, one step at a time — at each Next, or played by the
 * {@link DemoPlayer}: opening the site, the login typed field by field (or left to a person, by hand), then the test's
 * steps; each highlighted with its explanation, then done as a person would and its expected result checked; a
 * failure ends it, with why. {@link GuideSession}'s lock guards it.
 */
final class Demo {

    /**
     * A step of the demo: its number, what it says it does, the actions that do it — the login's are its fields —,
     * its expected result; {@code byHand} for a login a person does.
     */
    private record Shown(int number, String caption, List<GuideStep> actions, GuideStep expected, boolean byHand) {}

    private TestPlan plan;
    private List<Shown> steps = List.of();
    /** The index, in the demo's steps, of the step shown: the one Next does. */
    private int next;
    /** Whether the person was asked to log in by hand, at the step that is that login. */
    private boolean askedByHand;
    /** Why it stopped before its end: a step that could not be done, an expected result that did not hold. */
    private String failure;

    /**
     * Opens the plan's site anew in a browser window, not logged in — the login is a step of the demo, typed with
     * {@code login}, the site's login given this session —, and highlights its first step: opening the site.
     */
    String open(SiteConnection site, String siteId, TestPlan shown, Credentials login) throws BrowserException {
        site.openForDemo(siteId, shown.url(), login);
        start(shown);
        site.browser().highlight(steps.getFirst().actions().getFirst(), steps.getFirst().number());
        return "The demo starts at step 1, in the browser window.";
    }

    /**
     * Does the step shown and checks its expected result, then highlights the next; a step that cannot be done, or
     * an expected result that does not hold, ends the demo there. A login by hand waits for the person. The message
     * to show.
     */
    String next(SiteConnection site) {
        Shown step = steps.get(next);
        if (step.byHand()) {
            if (!askedByHand) {
                askedByHand = true;
                site.askLoginByHand();
                return "Log in by hand in the browser window, then say you are logged in: the demo goes on from there.";
            }
            site.loggedInBrowser();
            return advanceAndShow(site);
        }
        GuidedBrowser browser = site.loggedInBrowser();
        try {
            // done as a person would, each action highlighted while the pointer goes to it
            for (GuideStep action : step.actions()) {
                if (action.target() != null) browser.highlight(action, step.number());
                browser.show(action);
                browser.clearHighlight();
            }
        } catch (BrowserException failure) {
            fail("Step " + step.number() + " could not be done: " + site.scrub(failure.getMessage()));
            return "";
        }
        if (step.expected() != null) {
            try {
                browser.highlight(step.expected(), step.number());
                browser.show(step.expected());
                browser.clearHighlight();
            } catch (BrowserException doesNotHold) {
                fail("Step " + step.number() + " was done, but its expected result does not hold: " + site.scrub(doesNotHold.getMessage()));
                return "";
            }
        }
        return advanceAndShow(site);
    }

    /** The next step highlighted; the end said when there is none. */
    private String advanceAndShow(SiteConnection site) {
        next++;
        if (isOver()) return "The demo is over: every step was done.";
        Shown shown = steps.get(next);
        if (shown.byHand()) return "";
        try {
            site.browser().highlight(shown.actions().getFirst(), shown.number());
        } catch (BrowserException failure) {
            fail("Step " + shown.number() + " cannot be shown: its element is not on the page (" + site.scrub(failure.getMessage())
                    + "). Change it or delete it.");
        }
        return "";
    }

    /** What the page shows of it, {@code playing} when its steps are played one after another; null when there is no demo. */
    GuideState.DemoState state(boolean playing) {
        if (plan == null) return null;
        return new GuideState.DemoState(isOver() ? 0 : currentNumber(), isOver(), failure, playing);
    }

    /** The demo's steps: opening the site, the login, then the plan's — the page it starts from gone to after the login. */
    void start(TestPlan shown) {
        plan = shown;
        List<Shown> all = new ArrayList<>();
        List<GuideStep> opening = new ArrayList<>(List.of(
                new GuideStep(StepAction.NAVIGATE, null, shown.url().toString(), "Open the site.")));
        all.add(new Shown(TestPlan.OPEN_STEP, "Open the site", opening, null, false));
        if (shown.loggedInByHand()) {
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
    }

    void stop() {
        plan = null;
        steps = List.of();
        next = 0;
        askedByHand = false;
        failure = null;
    }

    boolean isOn() { return plan != null; }

    /** The action highlighted in the browser now: the first of the step Next does; null once over, or for a login by hand. */
    GuideStep highlighted() {
        if (isOver()) return null;
        Shown shown = steps.get(next);
        return shown.byHand() ? null : shown.actions().getFirst();
    }

    /** The number the step shown bears: opening the site is step 1, the login, when there is one, step 2. */
    int currentNumber() { return steps.get(next).number(); }

    /** Over: every step done, or one failed. */
    boolean isOver() { return failure != null || next >= steps.size(); }

    void fail(String why) { failure = why; }
}
