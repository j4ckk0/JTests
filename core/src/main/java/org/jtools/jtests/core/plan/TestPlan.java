package org.jtools.jtests.core.plan;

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
import java.util.List;

import org.jtools.jtests.core.WebAddress;
import org.jtools.jtests.core.step.GuideStep;

/**
 * A test the chat made — its plan —, as it goes from the guide to the test library: its class name
 * ({@link org.jtools.jtests.core.script.JavaNames}), what it does (the user's request), where it starts (step 1,
 * opening the site), how it logged in (step 2: its login steps, or by hand), the page it then went to, and its steps,
 * each with its expected result. {@link org.jtools.jtests.core.script.PlaywrightTestWriter} writes it as a JUnit test.
 */
public record TestPlan(String className, String request, URI url, URI origin, List<GuideStep> loginSteps,
                         boolean loggedInByHand, GuideStep start, List<PlanStep> steps) {

    /** {@code origin}: the site's as it answered, once redirected — every navigate stays on it; null, the address's own. */
    public TestPlan {
        if (origin == null && url != null) origin = WebAddress.originOf(url);
        loginSteps = List.copyOf(loginSteps);
        steps = List.copyOf(steps);
    }

    /** A test whose steps have no expected result: each action stands alone. */
    public static TestPlan ofActions(String className, String request, URI url, List<GuideStep> loginSteps, boolean loggedInByHand,
                                       GuideStep start, List<GuideStep> actions) {
        return new TestPlan(className, request, url, null, loginSteps, loggedInByHand, start, actions.stream().map(PlanStep::of).toList());
    }

    /** Whether the test logs in first: its login steps, or a login by hand. */
    public boolean hasLogin() { return !loginSteps.isEmpty() || loggedInByHand; }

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

    /** How many checks its steps hold: their expected results, and the steps that are checks themselves. */
    public int checks() {
        return steps.stream().mapToInt(PlanStep::checks).sum();
    }
}
