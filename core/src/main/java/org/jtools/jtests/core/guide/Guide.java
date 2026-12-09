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

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import org.jtools.jtests.core.step.GuideStep;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;

/**
 * The test the chat works on: its name, the site's address and origin, its login and the page it starts from, what
 * the user asked, its steps with their expected results, the step on offer, and what the model is told of its last
 * answer — declined, or an expected result that did not hold. It is a new test, or a saved one loaded as it is.
 * {@link GuideSession}'s lock guards it.
 */
final class Guide {

    /** How many expected results that do not hold are tried for a step before it is kept without one. */
    static final int MAX_EXPECTED_TRIES = 3;

    private String testName = "";
    private String siteId = "";
    /** What the test was asked, every message of the chat that added to it: the test's own record. */
    private String request = "";
    /** What the model works toward now: the message being worked on alone, its steps added after those there are. */
    private String goal = "";
    private URI url;
    private URI origin;
    private List<GuideStep> loginSteps = List.of();
    private boolean loggedInByHand;
    /** The navigate to the page the test starts from, once logged in, when it is not the site's address; null otherwise. */
    private GuideStep start;
    private final List<PlanStep> steps = new ArrayList<>();
    private GuideStep proposal;
    private String finished;
    private String feedback = "";
    /** Whether the login was missing and done when this test started: the chat says it added it. */
    private boolean loginAdded;
    /** Whether the last step, an action, waits for its expected result: what the model is asked next. */
    private boolean expecting;
    /** How many expected results proposed for the last step did not hold on the page. */
    private int expectedTries;
    /** The page's accessibility tree, scrubbed, before the last action was done: what it changed is told to the model. */
    private String pageBefore;

    /** A new test of that name for that request, on the site as it was opened: its login, the page it starts from. */
    void begin(String name, String site, String asked, URI address, URI siteOrigin, List<GuideStep> login, boolean byHand, GuideStep from) {
        clear();
        testName = name;
        siteId = site;
        request = asked;
        goal = asked;
        url = address;
        origin = siteOrigin;
        loginSteps = List.copyOf(login);
        loggedInByHand = byHand;
        start = from;
    }

    /** A saved test, as its plan says. */
    void load(String site, TestPlan plan) {
        clear();
        testName = plan.className();
        siteId = site;
        request = plan.request();
        url = plan.url();
        origin = plan.origin();
        loginSteps = plan.loginSteps();
        loggedInByHand = plan.loggedInByHand();
        start = plan.start();
        steps.addAll(plan.steps());
    }

    /** No test. */
    void clear() {
        testName = "";
        siteId = "";
        request = "";
        goal = "";
        url = null;
        origin = null;
        loginSteps = List.of();
        loggedInByHand = false;
        start = null;
        steps.clear();
        proposal = null;
        finished = null;
        feedback = "";
        loginAdded = false;
        expecting = false;
        expectedTries = 0;
        pageBefore = null;
    }

    /**
     * What the user asks next: steps to add after those there are. The model works on that message alone — what the
     * test was asked before is done, or was changed since —; the test's record keeps it after the rest.
     */
    void askMore(String more) {
        request = request.isBlank() ? more : request + "\nThen: " + more;
        goal = more;
        finished = null;
        proposal = null;
        feedback = "";
    }

    /** Whether the test is new and nothing was asked of it yet: the site is opened, and the test begun, on the first request. */
    boolean isFresh() { return hasTest() && request.isEmpty() && steps.isEmpty(); }

    /** The steps from {@code index} on taken out, to be put back by {@link #append}: a step being changed, and those after it. */
    List<PlanStep> cut(int index) {
        List<PlanStep> taken = new ArrayList<>(steps.subList(index, steps.size()));
        steps.subList(index, steps.size()).clear();
        proposal = null;
        expecting = false;
        finished = null;
        return taken;
    }

    /** Steps put back at the end. */
    void append(List<PlanStep> more) {
        steps.addAll(more);
    }

    /** What the model is asked for now — what replaces a step —, the test's own record left as it is. */
    void ask(String now) {
        goal = now;
        finished = null;
        feedback = "";
    }

    /** The test as it stands, its plan: what is saved, shown, played and run. */
    TestPlan plan() {
        return new TestPlan(testName, request, url, origin, loginSteps, loggedInByHand, start, steps);
    }

    void loginAdded() { loginAdded = true; }

    /** The page as it was before the action about to be done. */
    void pageBefore(String tree) { pageBefore = tree; }

    String pageBefore() { return pageBefore; }

    boolean isLoginAdded() { return loginAdded; }

    /** The model's step, on offer to the user. */
    void propose(GuideStep step) {
        proposal = step;
        feedback = "";
    }

    /** The model says the request is fulfilled. */
    void finish(String summary) {
        proposal = null;
        finished = summary.isBlank() ? "The test does what was asked." : summary;
        feedback = "";
    }

    /** The step on offer, done: it joins the test. */
    void accept() {
        steps.add(PlanStep.of(proposal));
        // an action is followed by its expected result; a check stands on its own
        expecting = !proposal.action().isCheck();
        expectedTries = 0;
        proposal = null;
    }

    /** The check on offer, held on the page: the last step's expected result. */
    void acceptExpected() {
        PlanStep last = steps.removeLast();
        steps.add(new PlanStep(last.action(), proposal));
        proposal = null;
        expecting = false;
        feedback = "";
    }

    /** An expected result that did not hold, told to the model; false once the tries are spent — the step then has none. */
    boolean expectedFailed(String why) {
        proposal = null;
        feedback = why;
        if (++expectedTries < MAX_EXPECTED_TRIES) return true;
        skipExpected();
        return false;
    }

    /** The last step kept without an expected result. */
    void skipExpected() {
        expecting = false;
        expectedTries = 0;
        proposal = null;
        feedback = "";
    }

    boolean isExpecting() { return expecting; }

    /** The step that waits for its expected result: the last one. */
    PlanStep last() { return steps.getLast(); }

    /** The user declines the step on offer: the model is told so, and why, when it is asked for the next one. */
    void reject(String reason) {
        feedback = "The person declined the step \"" + proposal.describe() + "\""
                + (reason == null || reason.isBlank() ? "." : ": " + reason.strip());
        proposal = null;
    }

    void dropProposal() { proposal = null; }

    boolean hasTest() { return !testName.isEmpty(); }

    String testName() { return testName; }

    String siteId() { return siteId; }

    String request() { return request; }

    String goal() { return goal; }

    URI url() { return url; }

    List<PlanStep> steps() { return List.copyOf(steps); }

    boolean hasSteps() { return !steps.isEmpty(); }

    GuideStep proposal() { return proposal; }

    String finished() { return finished; }

    String feedback() { return feedback; }
}
