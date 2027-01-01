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

import java.util.Objects;

import org.jtools.jtests.core.step.BrowserStep;

/**
 * The login the user gave for the application under guide: held in memory for the session only — never written to
 * disk, to the log, to a model's prompt or to the generated test. {@link #toString()} says nothing of it, so that
 * no log line or exception message can carry it by accident.
 */
public final class Credentials {

    /** Shorter than this, a credential is not scrubbed from texts: it would replace ordinary words. */
    public static final int SCRUBBED_FROM_LENGTH = 3;

    private final String username;
    private final String password;

    public Credentials(String username, String password) {
        this.username = Objects.requireNonNullElse(username, "");
        this.password = Objects.requireNonNullElse(password, "");
    }

    public static Credentials none() { return new Credentials("", ""); }

    public boolean isEmpty() { return username.isEmpty() && password.isEmpty(); }

    public String username() { return username; }

    public String password() { return password; }

    /** A step's value with its placeholders replaced by the credentials: what the browser types. */
    public String fillIn(String value) {
        return value == null ? null : value.replace(BrowserStep.USERNAME, username).replace(BrowserStep.PASSWORD, password);
    }

    /**
     * A text with the credentials replaced by their placeholders: a page's snapshot before a model reads it, an
     * error before the page shows it. The password first, should it contain the username.
     */
    public String scrub(String text) {
        if (text == null) return null;
        String scrubbed = text;
        if (password.length() >= SCRUBBED_FROM_LENGTH) scrubbed = scrubbed.replace(password, BrowserStep.PASSWORD);
        if (username.length() >= SCRUBBED_FROM_LENGTH) scrubbed = scrubbed.replace(username, BrowserStep.USERNAME);
        return scrubbed;
    }

    @Override
    public String toString() { return "Credentials[hidden]"; }
}
