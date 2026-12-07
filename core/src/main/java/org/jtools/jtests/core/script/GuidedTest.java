package org.jtools.jtests.core.script;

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

import org.jtools.jtests.core.step.GuideStep;

/**
 * A test the chat made, as it goes from the guide to the test library: its class name ({@link JavaNames}), what it
 * does (the user's request), where it starts, how it logged in (its login steps, or by hand), the page it then went
 * to, and its steps. {@link PlaywrightTestWriter} writes it as a JUnit test.
 */
public record GuidedTest(String className, String request, URI url, List<GuideStep> loginSteps, boolean loggedInByHand,
                         GuideStep start, List<GuideStep> steps) {

    /** Whether the test logs in first: its login steps, or a login by hand. */
    public boolean hasLogin() { return !loginSteps.isEmpty() || loggedInByHand; }

    /** The number of its first step after the login: the login, when there is one, is step 1. */
    public int firstStepNumber() { return hasLogin() ? 2 : 1; }

    /** How many of its steps check the page rather than act on it. */
    public int checks() {
        return (int) steps.stream().filter(step -> step.action().isCheck()).count();
    }
}
