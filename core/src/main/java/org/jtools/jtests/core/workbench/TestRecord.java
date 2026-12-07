package org.jtools.jtests.core.workbench;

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

import org.jtools.jtests.core.script.GuidedTest;

/**
 * What JTests knows of a test the chat wrote, beside its source: the request it fulfils, when it was saved, how many
 * of its steps check the page, its plan — what Demo plays and the test file is written from; null for a test saved by
 * JTests 1.0.0 — and the hash of the source written from it, which tells a test edited by hand. A test written by hand
 * has no record at all.
 */
public record TestRecord(String request, String created, int checks, GuidedTest plan, String sourceHash) {

    /** A record from before plans: what JTests 1.0.0 kept. */
    public TestRecord(String request, String created, int checks) {
        this(request, created, checks, null, null);
    }
}
