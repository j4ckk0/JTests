package org.jtools.jtests.core.document;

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

/**
 * A test proposed from a document: its request, as Build is asked a test — the model's, or the user's once edited —;
 * the heading of the part of the document it comes from; whether the user chose to build it; the test's name once
 * Build was asked to make it, empty before; and the saved test it starts after — whose steps Build plays first —, empty
 * for the site's first page.
 */
public record ProposedTest(String request, String section, boolean chosen, String test, String after) {

    public ProposedTest {
        request = request == null ? "" : request;
        section = section == null ? "" : section;
        test = test == null ? "" : test;
        after = after == null ? "" : after;
    }

    ProposedTest choosing(boolean chosen) { return new ProposedTest(request, section, chosen, test, after); }

    ProposedTest named(String test) { return new ProposedTest(request, section, chosen, test, after); }

    ProposedTest asking(String request) { return new ProposedTest(request, section, chosen, test, after); }

    ProposedTest starting(String after) { return new ProposedTest(request, section, chosen, test, after); }
}
