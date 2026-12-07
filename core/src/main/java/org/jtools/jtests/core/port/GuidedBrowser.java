package org.jtools.jtests.core.port;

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

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.step.GuideStep;
import org.jtools.jtests.core.step.Target;

/**
 * The browser a guide runs in, as {@code GuideSession} drives it: the browser module implements it with Playwright. One
 * window, one page, the user watching; every method waits until the browser has done it.
 */
public interface GuidedBrowser extends AutoCloseable {

    /** How a login went, and the steps that did it — the generated test repeats them, its credentials from the environment. */
    record Login(boolean loggedIn, List<GuideStep> steps, String message) {}

    /** What a model reads of the page: its address, title, and accessibility tree as Playwright's ARIA snapshot (YAML). */
    record PageSnapshot(String url, String title, String ariaTree) {}

    /**
     * The page's DOM as the browser holds it now, read through the browser's own debugging connection — nothing is
     * installed in the application, nor in the browser: the main document first, then each frame's. Scripts and
     * styles are left out; the values typed in fields are kept as attributes, except passwords.
     */
    record PageDom(String url, List<FrameDom> frames) {

        /** One document: its address and its HTML. */
        public record FrameDom(String url, String html) {}

        /** The documents as one text, each under a comment naming its address. */
        public String asText() {
            StringBuilder text = new StringBuilder();
            for (FrameDom frame : frames) text.append("<!-- ").append(frame.url()).append(" -->\n").append(frame.html()).append('\n');
            return text.toString();
        }
    }

    /**
     * Opens the application's page and logs in with the credentials, by its login form; empty credentials, no login.
     * The browser keeps them for the session: a target's text may hold their placeholders, as the page shows them.
     */
    Login open(URI url, Credentials credentials) throws BrowserException;

    PageSnapshot snapshot() throws BrowserException;

    /** Whether the page shows a login form now: a password field in view. */
    boolean asksForLogin() throws BrowserException;

    /** Logs in on the page as it is now, the steps it took recorded: a login the chat meets after the site was opened. */
    Login logIn(Credentials credentials) throws BrowserException;

    PageDom dom() throws BrowserException;

    /** The page as the user sees it, a PNG of the viewport. */
    byte[] screenshot() throws BrowserException;

    /** How many elements of the page the target finds: a step is shown only when it finds exactly one. */
    int count(Target target) throws BrowserException;

    /** Draws a frame around the step's element, its caption beside it, numbered; a {@code navigate} shows its caption alone. */
    void highlight(GuideStep step, int number) throws BrowserException;

    void clearHighlight() throws BrowserException;

    /** Does the step, the session's credentials (given to {@link #open} or {@link #logIn}) replacing its placeholders. */
    void perform(GuideStep step) throws BrowserException;

    @Override
    void close();

    /** Why the browser could not do what it was asked, in its own words: the caller scrubs them. */
    class BrowserException extends Exception {
        public BrowserException(String message) { super(message); }

        public BrowserException(String message, Throwable cause) { super(message, cause); }
    }

    /** Opens a new browser window: the browser module's, given to {@code JTests} by the program. */
    @FunctionalInterface
    interface Launcher {
        GuidedBrowser launch() throws BrowserException;
    }
}
