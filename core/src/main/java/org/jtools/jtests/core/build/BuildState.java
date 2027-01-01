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

import java.util.List;
import java.util.Map;

import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.step.BrowserStep;

/**
 * All the page shows of Build: the site and address of the test worked on (else the browser's), the connection; the
 * test (its login, then its steps numbered from {@code firstStepNumber}); the demo; the chat. {@code ready} when the
 * browser is where the test's last step left it; {@code windowShown} when the user sees its window; {@code showing}
 * while the user shows the test what to do ("Let me show you"); {@code failingChecks} the steps, by number, whose
 * check did not hold on the site when Build last did it, and why — kept: the test fails there until the site does it.
 * The builder's step loop steers by the {@link StepOutcome}s instead. Never the credentials.
 */
public record BuildState(String siteId, Connection connection, String url, Said said, String testName, String request,
                         TestLogin login, List<PlanStep> steps, int firstStepNumber, int checks, String testSource, boolean ready,
                         DemoState demo, boolean windowShown, List<ChatEntry> chat, boolean working,
                         boolean showing, MovieState movie, Map<Integer, Said> failingChecks) {

    /**
     * The test's login, its step 2 after opening the site: the steps that fill the login form (with the placeholders,
     * never the login), or a login by hand; {@code addedForThisTest} when it was missing and done as the test started.
     */
    public record TestLogin(List<BrowserStep> steps, boolean byHand, boolean addedForThisTest) {}

    /**
     * The demo under way: the step Next does (0 once over), {@code failure} why it stopped at a step (null while none
     * did), whether its steps are being played one after another, and why it waits before
     * it does the step again by itself (null when it does not): the site takes no login for now.
     */
    public record DemoState(int currentNumber, boolean over, Said failure, boolean playing, Said waiting) {}

    /**
     * A demo's movie: being filmed, being written, written into the exports folder ({@code size} bytes), or not written,
     * and why; {@code cut} when the demo lasted longer than a film keeps.
     */
    public record MovieState(Status status, String format, String fileName, long size, Said failure, boolean cut) {
        public enum Status { FILMING, WRITING, WRITTEN, FAILED }
    }

    /** What the session says now, in English: what the log and the tests read. */
    public String message() { return said.english(); }
}
