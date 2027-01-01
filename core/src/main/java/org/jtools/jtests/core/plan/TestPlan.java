package org.jtools.jtests.core.plan;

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

import java.net.URI;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.WebAddress;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.StepParser;

/**
 * A test Build made — its plan —, as it goes from the session that built it to the test library: its class name
 * ({@link org.jtools.jtests.core.script.JavaNames}), what it does (the user's request), where it starts (step 1,
 * opening the site), how it logged in (step 2: its login steps, or by hand), the page it then went to, and its steps,
 * each with its expected result. {@link org.jtools.jtests.core.script.JUnitTestWriter} writes it as a JUnit test.
 */
public record TestPlan(String className, String request, URI url, URI origin, List<BrowserStep> loginSteps,
                         boolean loginByHand, BrowserStep start, List<PlanStep> steps) {

    /** {@code origin}: the one the site answered on, once redirected, else its address's own: the navigates are checked against it. */
    public TestPlan {
        if (origin == null && url != null) origin = WebAddress.originOf(url);
        loginSteps = List.copyOf(loginSteps);
        steps = List.copyOf(steps);
    }

    /** A test whose steps have no expected result: each action stands alone. */
    public static TestPlan ofActions(String className, String request, URI url, List<BrowserStep> loginSteps, boolean loginByHand,
                                       BrowserStep start, List<BrowserStep> actions) {
        return new TestPlan(className, request, url, null, loginSteps, loginByHand, start, actions.stream().map(PlanStep::of).toList());
    }

    /** Whether the test logs in first: its login steps, or a login by hand. */
    public boolean hasLogin() { return !loginSteps.isEmpty() || loginByHand; }

    /** The number opening the site bears: the first step of every test. */
    public static final int OPEN_STEP = 1;

    /** The number the login bears, when the test has one: right after opening the site. */
    public static final int LOGIN_STEP = 2;

    /** The number of its first step after opening the site and the login. */
    public int firstStepNumber() { return hasLogin() ? LOGIN_STEP + 1 : OPEN_STEP + 1; }

    /**
     * The number its step at that index in {@link #steps()} bears, opening the site and the login counted: what the
     * chat, the browser, the test file and the report show.
     */
    public int stepNumber(int index) { return firstStepNumber() + index; }

    /** Its step of that number ({@link #stepNumber}); none for opening the site, the login, or a number past its last. */
    public Optional<PlanStep> step(int number) {
        int index = number - firstStepNumber();
        return index >= 0 && index < steps.size() ? Optional.of(steps.get(index)) : Optional.empty();
    }

    /** How many checks its steps hold: their expected results, and the steps that are checks themselves. */
    public int checks() {
        return steps.stream().mapToInt(PlanStep::checks).sum();
    }

    /**
     * This plan as the user edited it: its steps in the order the edits give, each with the explanation it now has,
     * its expected result kept or dropped — refused for a step it does not have, or one given twice, and for an
     * explanation empty or too long. Every step may go: the test still opens the site, and logs in.
     */
    public TestPlan edited(List<PlanEdit> edits) {
        if (edits == null) throw new JTestsException(Said.of("plan.noSteps"));
        List<PlanStep> edited = new ArrayList<>();
        Set<Integer> taken = new HashSet<>();
        for (PlanEdit edit : edits) {
            if (edit.from() < 0 || edit.from() >= steps.size() || !taken.add(edit.from())) {
                throw new JTestsException(Said.of("plan.otherSteps", className));
            }
            String caption = edit.caption() == null ? "" : edit.caption().strip();
            int number = stepNumber(edited.size());
            if (caption.isEmpty()) throw new JTestsException(Said.of("plan.captionMissing", number));
            if (caption.length() > StepParser.MAX_CAPTION) {
                throw new JTestsException(Said.of("plan.captionTooLong", number, StepParser.MAX_CAPTION));
            }
            PlanStep saved = steps.get(edit.from());
            BrowserStep action = saved.action();
            edited.add(new PlanStep(new BrowserStep(action.action(), action.target(), action.value(), caption),
                    edit.keepExpected() ? saved.expected() : null));
        }
        return new TestPlan(className, request, url, origin, loginSteps, loginByHand, start, edited);
    }

    /** This plan with its login done by hand: its login steps dropped, the test pausing there for a person to log in. */
    public TestPlan withLoginByHand() {
        return new TestPlan(className, request, url, origin, List.of(), true, start, steps);
    }

    /**
     * This plan on the site at its address now — the same site in another environment: {@code siteUrl} its address,
     * every navigate on its origin moved onto the new one, its path, query and fragment kept. The origin the site
     * answered on is kept while the address stays on the same origin; otherwise it is the new address's own, until
     * the site answers ({@link #answeredOn}). This very plan when the address has not changed.
     */
    public TestPlan rebasedOn(URI siteUrl) {
        if (siteUrl == null || siteUrl.equals(url)) return this;
        URI newOrigin = WebAddress.originOf(siteUrl).equals(WebAddress.originOf(url)) ? origin : WebAddress.originOf(siteUrl);
        return movedTo(siteUrl, newOrigin);
    }

    /**
     * This plan on the origin the site answers on now — once redirected, http to https or to its www. —, every
     * navigate on its origin moved onto that one: the origin the model's steps are checked against, which the plan's
     * must agree with to read back. This very plan when it is the plan's origin already.
     */
    public TestPlan answeredOn(URI answered) {
        if (answered == null || answered.equals(origin)) return this;
        return movedTo(url, answered);
    }

    /** The plan at that address and origin, its navigates on its origin, or on its address's, moved onto the new origin. */
    private TestPlan movedTo(URI newUrl, URI newOrigin) {
        List<URI> from = List.of(origin, WebAddress.originOf(url));
        return new TestPlan(className, request, newUrl, newOrigin, loginSteps.stream().map(step -> moved(step, from, newOrigin)).toList(),
                loginByHand, start == null ? null : moved(start, from, newOrigin),
                steps.stream().map(step -> new PlanStep(moved(step.action(), from, newOrigin), step.expected())).toList());
    }

    /** A navigate on one of those origins, onto another at the same path; any other step as it is. */
    private static BrowserStep moved(BrowserStep step, List<URI> from, URI to) {
        if (step.action() != StepAction.NAVIGATE) return step;
        for (URI origin : from) {
            String path = WebAddress.pathOn(step.value(), origin);
            if (path != null) return new BrowserStep(StepAction.NAVIGATE, null, to + path, step.caption());
        }
        return step;
    }
}
