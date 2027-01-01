package org.jtools.jtests.core;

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

import org.junit.jupiter.api.Test;

class CredentialsTest {

    private final Credentials credentials = new Credentials("alice", "alice-secret");

    @Test
    void fillsInThePlaceholders() {
        assertEquals("alice / alice-secret", credentials.fillIn("{{username}} / {{password}}"));
    }

    @Test
    void scrubsThePasswordBeforeTheUsernameItHolds() {
        assertEquals("Welcome {{username}}, your key is {{password}}", credentials.scrub("Welcome alice, your key is alice-secret"));
    }

    @Test
    void neverSaysThemInItsName() {
        assertEquals("Credentials[hidden]", credentials.toString());
    }

    @Test
    void leavesShortCredentialsInTheText() {
        assertEquals("a b", new Credentials("a", "b").scrub("a b"));
    }
}
