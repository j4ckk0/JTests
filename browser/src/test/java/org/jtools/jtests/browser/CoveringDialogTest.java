package org.jtools.jtests.browser;

/*-
 * #%L
 * JTests browser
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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.port.Browser.Login;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A login form under a dialog the site opens over it, in a real (headless) Chromium: closed, never accepted for the user. */
class CoveringDialogTest {

    private static final String FORM = """
            <!DOCTYPE html><title>Shop</title>
            <style>.veil { position: fixed; inset: 0; background: #0008 } .box { position: fixed; top: 0; left: 0; width: 90vw; height: 90vh; background: white }
              .bar { position: fixed; bottom: 0; left: 0; right: 0; height: 40px }</style>
            <form onsubmit="event.preventDefault(); if (u.value === 'alice' && p.value === 'pw-1') { this.outerHTML = '<h1>Welcome</h1>' }">
              <label for="u">Login</label><input id="u" name="username"><label for="p">Password</label><input id="p" type="password"><button type="submit">Log in</button>
            </form>
            """;
    private static final String VEIL = "<div class=\"veil\"></div><div class=\"box\" role=\"dialog\">%s</div>";
    private static final String CLOSES = "onclick=\"document.querySelectorAll('.veil, .box').forEach((e) => e.remove())\"";
    private static final String ACCEPTS = "onclick=\"document.body.append('Accepted')\"";
    private static final Credentials ALICE = new Credentials("alice", "pw-1");

    @TempDir
    private Path folder;

    private URI page(String name, String over) throws Exception {
        return Files.writeString(folder.resolve(name + ".html"), FORM + over).toUri();
    }

    private static Browser browser() throws Exception {
        return PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true).launch(false);
    }

    private static List<String> clicked(Login login) {
        return login.steps().stream().filter(step -> step.caption().startsWith("Close")).map(step -> step.target().describe()).toList();
    }

    @Test
    void closesTheDialogsAndTheTestClosesThemAgain() throws Exception {
        String welcome = VEIL.formatted("<h1>Welcome!</h1><button>Take the tour</button><button " + CLOSES + " aria-label=\"Close the welcome\">x</button>");
        // opened by the page's script as the username is typed: after a time instead, it could come once the form is sent
        URI late = page("late", "<script>u.addEventListener('input', () => document.body.insertAdjacentHTML('beforeend', `" + welcome
                + "`), { once: true })</script>");
        URI modal = page("modal", "<dialog id=\"news\">News<form method=\"dialog\"><button>Fermer</button></form></dialog><script>news.showModal()</script>");
        URI read = page("read", VEIL.formatted("A shop for training.<button " + CLOSES + ">Got it</button>"));
        URI cookies = page("cookies", VEIL.formatted("We use cookies.<button " + ACCEPTS + ">Accept all</button><button " + CLOSES + ">Reject all</button>"));
        try (Browser browser = browser(); Browser again = browser()) {
            for (URI site : List.of(late, modal, read, cookies)) {
                Login login = browser.open(site, ALICE);
                assertTrue(login.loggedIn(), site + ": " + login.message());
                assertEquals(1, browser.count(Target.role("heading", "Welcome")), site.toString());
                assertEquals(0, browser.count(Target.of(Target.Kind.TEXT, "Accepted")), site.toString());
                assertEquals(1, clicked(login).size(), site + " " + login.steps());
                again.openForLoginByHand(site, ALICE);
                for (BrowserStep step : login.steps()) again.perform(step);
                assertEquals(1, again.count(Target.role("heading", "Welcome")), "played again: " + site);
            }
        }
    }

    @Test
    void closesADialogThatOpensAsTheLoginIsSent() throws Exception {
        String news = VEIL.formatted("News<button " + CLOSES + ">Not now</button>");
        // by itself after a while, for the test played again, which waits for it; at once when the login's button is reached
        URI site = page("sending", "<script>let opened = false; const open = () => { if (!opened) { opened = true; document.body.insertAdjacentHTML('beforeend', `"
                + news + "`) } }; document.querySelector('[type=submit]').addEventListener('mouseover', open); setTimeout(open, 5000)</script>");
        try (Browser browser = browser(); Browser again = browser()) {
            Login login = browser.open(site, ALICE);
            assertTrue(login.loggedIn(), login.message());
            assertEquals(List.of("button \"Not now\""), clicked(login));
            assertEquals(1, browser.count(Target.role("heading", "Welcome")));
            again.openForLoginByHand(site, ALICE);
            for (BrowserStep step : login.steps()) again.perform(step);
            assertEquals(1, again.count(Target.role("heading", "Welcome")), "played again");
        }
    }

    /** The ids of these dialogs' buttons are made up at each load: only a button nothing else tells apart is found by its id. */
    @Test
    void closesADialogAgainWhoseButtonsIdChangesAtEachLoad() throws Exception {
        String madeUp = "<script>document.querySelector('.box button').id = 'close-' + Math.random().toString(36).slice(2)</script>";
        URI labelled = page("labelled", VEIL.formatted("News<button " + CLOSES + " aria-label=\"Close the news\">x</button>") + madeUp);
        URI written = page("written", VEIL.formatted("News<button " + CLOSES + ">Not now</button>") + madeUp);
        URI alike = page("alike", VEIL.formatted("News<button id=\"top\" " + CLOSES + ">Close</button><button id=\"bottom\" " + CLOSES + ">Close</button>"));
        try (Browser browser = browser(); Browser again = browser()) {
            for (URI site : List.of(labelled, written, alike)) {
                Login login = browser.open(site, ALICE);
                assertTrue(login.loggedIn(), site + ": " + login.message());
                assertEquals(1, clicked(login).size(), site + " " + login.steps());
                assertEquals(site.equals(alike), clicked(login).getFirst().contains("#"), site + " " + clicked(login));
                again.openForLoginByHand(site, ALICE);
                for (BrowserStep step : login.steps()) again.perform(step);
                assertEquals(1, again.count(Target.role("heading", "Welcome")), "played again: " + site);
            }
        }
    }

    @Test
    void acceptsNothingForTheUserAndTouchesNoDialogBesideTheForm() throws Exception {
        URI only = page("only", VEIL.formatted("We use cookies.<button " + ACCEPTS + ">Accept</button><button " + ACCEPTS + ">OK</button>"));
        URI beside = page("beside", "<div class=\"bar\" role=\"dialog\">Cookies<button " + ACCEPTS + ">Close</button></div>");
        try (Browser browser = browser()) {
            for (URI site : List.of(only, beside)) {
                Login login = browser.open(site, ALICE);
                assertEquals(List.of(), clicked(login), site.toString());
                assertEquals(0, browser.count(Target.of(Target.Kind.TEXT, "Accepted")), site.toString());
                assertTrue(login.loggedIn(), "sent with Enter under the dialog, or as usual beside it: " + login.message());
            }
        }
    }
}
