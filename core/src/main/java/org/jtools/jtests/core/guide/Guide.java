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

/**
 * One guide of the chat: what the user asked, the page it started from, the steps done with their expected results,
 * the step on offer, and what the model is told of its last answer — declined, or an expected result that did not
 * hold. {@link GuideSession}'s lock guards it.
 */
final class Guide {

    /** How many expected results that do not hold are tried for a step before it is kept without one. */
    static final int MAX_EXPECTED_TRIES = 3;

    private String request = "";
    /** The page the guide started from: the test and the replay go there once logged in. */
    private URI startUrl;
    private final List<PlanStep> steps = new ArrayList<>();
    private GuideStep proposal;
    private String finished;
    private String feedback = "";
    /** Whether the login was missing and done when this guide started: the chat says it added it. */
    private boolean loginAdded;
    /** Whether the last step, an action, waits for its expected result: what the model is asked next. */
    private boolean expecting;
    /** How many expected results proposed for the last step did not hold on the page. */
    private int expectedTries;

    /** A new guide for that request, from that page; an empty request and no page, none. */
    void reset(String asked, URI from) {
        request = asked;
        startUrl = from;
        steps.clear();
        proposal = null;
        finished = null;
        feedback = "";
        loginAdded = false;
        expecting = false;
        expectedTries = 0;
    }

    void loginAdded() { loginAdded = true; }

    boolean isLoginAdded() { return loginAdded; }

    /** The model's step, on offer to the user. */
    void propose(GuideStep step) {
        proposal = step;
        feedback = "";
    }

    /** The model says the request is fulfilled. */
    void finish(String summary) {
        proposal = null;
        finished = summary.isBlank() ? "The guide is complete." : summary;
        feedback = "";
    }

    /** The step on offer, done: it joins the guide. */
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

    String request() { return request; }

    URI startUrl() { return startUrl; }

    List<PlanStep> steps() { return List.copyOf(steps); }

    boolean hasSteps() { return !steps.isEmpty(); }

    GuideStep proposal() { return proposal; }

    String finished() { return finished; }

    String feedback() { return feedback; }
}
