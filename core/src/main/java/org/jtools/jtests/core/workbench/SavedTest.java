package org.jtools.jtests.core.workbench;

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

/**
 * A test of the workspace: its class name, the request it was made from, when, how many checks it has, and how its
 * last run ended — empty if never run. A test written by hand into the workspace has no request: {@code writtenByHand}.
 * {@code hasPlan}: its plan is kept, which Demo plays; {@code editedByHand}: its file was changed since JTests wrote it
 * from its plan, which then no longer describes it. {@code suites}: the site's suites that run it, by name.
 */
public record SavedTest(String name, String request, String created, int checks, boolean writtenByHand,
                        String lastStatus, String lastRunAt, boolean hasPlan, boolean editedByHand, List<String> suites) {

    public SavedTest {
        suites = List.copyOf(suites);
    }

    /**
     * Whether JTests can show and edit it: its plan is kept and still describes its file — the test {@link
     * TestLibrary#plan} gives the plan of, which Build works on and Demo plays. Any other is run in Test only.
     */
    public boolean demoable() { return !writtenByHand && hasPlan && !editedByHand; }
}
