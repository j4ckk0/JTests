package org.jtools.jtests.core.build;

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

import java.util.List;

import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.step.BrowserStep;

/**
 * All the page shows of Build: the site and address of the test it works on — else those the browser is on — and
 * the connection; the test it works on — its name, what was asked, its login first when it has one, then its steps
 * numbered from {@code firstStepNumber}, each with its expected result —; the demo, when one is under way; the
 * conversation, and whether the builder is at work. {@code ready} when the browser is where the test's last step left
 * it, so the model can go on; {@code windowShown} when the browser has a window the user sees; {@code showing} while
 * the user shows the test what to do there, each action a step ("Let me show you"). The builder's step
 * loop does not steer by it: the step on offer, and what came of it, are the {@link StepOutcome}s the session
 * returns. Never the credentials.
 */
public record BuildState(String siteId, Connection connection, String url, Said said, String testName, String request,
                         TestLogin login, List<PlanStep> steps, int firstStepNumber, int checks, String testSource, boolean ready,
                         DemoState demo, boolean windowShown, List<ChatEntry> chat, boolean working,
                         boolean showing) {

    /**
     * The test's login, its step 2 after opening the site: the steps that fill the login form (with the placeholders, never the login), or a
     * login by hand; {@code addedForThisTest} when it was missing and done as the test started.
     */
    public record TestLogin(List<BrowserStep> steps, boolean byHand, boolean addedForThisTest) {}

    /**
     * The test played step by step: the step Next does — 0 once over —, why it stopped early, and whether its steps
     * are being played one after another.
     */
    /** The demo under way; {@code failure} why it stopped at a step, null while none did. */
    public record DemoState(int currentNumber, boolean over, Said failure, boolean playing) {}

    /** What the session says now, in English: what the log and the tests read. */
    public String message() { return said.english(); }
}
