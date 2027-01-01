package org.jtools.jtests.core.step;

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

import java.util.Locale;
import java.util.Objects;

/**
 * Which element of the page a step acts on, the way Playwright finds elements a person can see: by its ARIA role and
 * accessible name first, else by its label, its text, its placeholder, its test id, or as a last resort a CSS
 * selector. The browser and the generated test resolve it the same way, so that what Build showed is what the
 * test does.
 */
public record Target(Kind kind, String role, String text) {

    /** How the element is found. */
    public enum Kind {
        ROLE, LABEL, TEXT, PLACEHOLDER, TEST_ID, CSS;

        /** The name in the JSON a model answers: {@code role}, {@code label}, {@code testId}… */
        public String jsonName() {
            return this == TEST_ID ? "testId" : name().toLowerCase(Locale.ROOT);
        }
    }

    /** How the CSS selector of an element found by a text it shows among others begins: that text is the page's, not the element's name. */
    public static final String SHOWS_TEXT = ":text(";

    public Target {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(text, "text");
        if (kind == Kind.ROLE) Objects.requireNonNull(role, "role");
        else role = null;
    }

    /** An element of an ARIA role with that accessible name: {@code button "Save"}. */
    public static Target role(String role, String name) { return new Target(Kind.ROLE, role, name); }

    public static Target of(Kind kind, String text) { return new Target(kind, null, text); }

    /** As a person reads it in the steps' list: {@code button "Save"}, {@code label "Email"}. */
    public String describe() {
        return (kind == Kind.ROLE ? role : kind.jsonName()) + " \"" + text + "\"";
    }
}
