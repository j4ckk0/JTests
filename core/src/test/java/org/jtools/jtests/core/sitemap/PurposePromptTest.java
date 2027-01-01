package org.jtools.jtests.core.sitemap;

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

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.jtools.jtests.core.Credentials;
import org.junit.jupiter.api.Test;

/** What a model says a site is for: a sentence, or nothing. */
class PurposePromptTest {

    @Test
    void readsASentenceWithoutTheLogin() {
        Credentials login = new Credentials("alice", "secret-word");
        assertEquals("Owners book visits for their pets.", PurposePrompt.read("<think>hm</think>\"Owners book visits\nfor their pets.\"\n", login));
        assertEquals("", PurposePrompt.read("The site where alice books visits.", login));
        assertEquals("", PurposePrompt.read("a ".repeat(200), login), "no list of its pages");
        assertEquals("", PurposePrompt.read(null, login));
    }
}
