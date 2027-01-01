package org.jtools.jtests.core.build;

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

import java.net.URI;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.LoginLimit;
import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.WebAddress;
import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.Browsers;
import org.jtools.jtests.core.step.BrowserStep;

/**
 * Build's site: its browser, the login, and the origin every step stays on. {@link BuildSession}'s lock guards it,
 * except {@link #closeNow()}, which never waits.
 */
final class SiteConnection {

    private final Browsers browsers;
    /** Volatile: closed without the lock, so that a stop never waits for a model's answer. */
    private volatile Browser browser;
    /** Ended with the browser, which a wait for the site to take logins again then does not outlive. */
    private volatile CountDownLatch closed = new CountDownLatch(1);
    /** Told why nothing moves while the site is left alone, before a login is tried again. */
    private final Consumer<Said> waiting;
    private String siteId = "";
    private Connection connection = Connection.DISCONNECTED;
    private URI url;
    private URI origin;
    /** The login the browser was given: none for a test without login steps, which must not log in. */
    private Credentials credentials = Credentials.none();
    /**
     * The site's login last given, kept while the site stays the same whatever the browser was given: what every text
     * is scrubbed of. Volatile: the chat scrubs without the lock.
     */
    private volatile Credentials known = Credentials.none();
    /** The login given this session for the site worked on, read at each scrub: known before the browser is given it. */
    private volatile Supplier<Credentials> given = Credentials::none;
    private List<BrowserStep> loginSteps = List.of();
    private boolean loginByHand;
    /** Whether the browser has a window the user sees: a demo's, a login by hand's, the user's showing; Build's works out of sight. */
    private boolean shown;

    SiteConnection(Browsers browsers, Consumer<Said> waiting) {
        this.browsers = browsers;
        this.waiting = waiting;
    }

    /**
     * Opens the site in a new browser and logs in; the login's message. {@code shown}: in a window the user sees (a
     * login by hand, the user showing what to do); otherwise out of sight, but a login that must be done by hand is
     * then shown, the user doing it there. A failure leaves the site half open: forget it.
     */
    Said open(String site, URI target, Credentials login, boolean shown) throws BrowserException {
        closeBrowser();
        use(site, login);
        launch(shown);
        Browser.Login done = credentials.isEmpty() ? browser.open(target, credentials) : openAndLogIn(target);
        url = target;
        // the site's origin as it answers, once redirected (http to https, a www.): every navigate must stay on it
        origin = done.loggedIn() ? WebAddress.originOf(URI.create(browser.snapshot().url())) : WebAddress.originOf(target);
        loginSteps = done.steps();
        loginByHand = false;
        connection = done.loggedIn() ? Connection.LOGGED_IN : Connection.LOGIN_BY_HAND;
        if (!done.loggedIn() && !shown) return showForLoginByHand(target, done.said());
        return done.said();
    }

    /**
     * Opens the site anew in a window for a demo, not logged in — the demo types the login itself, the browser holding
     * {@code login} for its placeholders. A failure leaves the site half open: forget it.
     */
    Said openForDemo(String site, URI target, Credentials login) throws BrowserException {
        closeBrowser();
        use(site, login);
        launch(true);
        browser.openForLoginByHand(target, login);
        url = target;
        origin = WebAddress.originOf(target);
        loginSteps = List.of();
        loginByHand = false;
        connection = Connection.LOGGED_IN;
        return Said.NOTHING;
    }

    /** The user has logged in by hand: the origin is the page's now, and the test will pause there for them. */
    void confirmLoggedIn() throws BrowserException {
        origin = WebAddress.originOf(URI.create(browser().snapshot().url()));
        connection = Connection.LOGGED_IN;
        loginSteps = List.of();
        loginByHand = true;
    }

    /** Whether the test has no login yet: no login steps recorded, none done by hand. */
    boolean testHasNoLogin() { return loginSteps.isEmpty() && !loginByHand; }

    /**
     * Logs in on the page as it is now, with the site's login given since it was opened: the steps become the test's
     * login, the origin the page's once logged in. A login that does not go through is left to the user, by hand.
     */
    Said logInHere(Credentials login) throws BrowserException {
        URI here = URI.create(browser().snapshot().url());
        Browser.Login[] tried = {null};
        for (int waits = 0; ; waits++) {
            int seconds = LoginLimit.attempt(browser(), () -> tried[0] = browser().logIn(login));
            if (seconds == 0) break;
            leaveAlone(seconds, waits);
            browser().open(here, Credentials.none());
        }
        Browser.Login done = tried[0];
        use(siteId, login);
        if (!done.loggedIn()) {
            connection = Connection.LOGIN_BY_HAND;
            return shown ? done.said() : showForLoginByHand(URI.create(browser().snapshot().url()), done.said());
        }
        loginSteps = done.steps();
        origin = WebAddress.originOf(URI.create(browser().snapshot().url()));
        return done.said();
    }

    /** The site opened and logged in to, again once it takes logins again when it refused this one by {@link LoginLimit}'s rule. */
    private Browser.Login openAndLogIn(URI target) throws BrowserException {
        Browser.Login[] done = {null};
        for (int waits = 0; ; waits++) {
            int seconds = LoginLimit.attemptOpening(browser, () -> done[0] = browser.open(target, credentials));
            if (seconds == 0) return done[0];
            leaveAlone(seconds, waits);
        }
    }

    /** Waits until the site takes logins again; a stop, which interrupts it, or the browser closed ends the wait at once. */
    private void leaveAlone(int seconds, int waits) throws BrowserException {
        if (LoginLimit.givesUp(seconds, waits)) throw new LoginLimit.GivenUp(seconds);
        waiting.accept(LoginLimit.waiting(seconds));
        boolean over;
        try {
            over = closed.await(seconds + 1L, TimeUnit.SECONDS);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            over = true;
        }
        if (over) throw new BrowserException("Stopped while the site took no login.");
    }

    /**
     * A login JTests could not do, out of sight: the page opened again at {@code at} in a window, for the user to log
     * in there by hand. The window stays the session's browser — it is the one logged in.
     */
    private Said showForLoginByHand(URI at, Said why) throws BrowserException {
        closeBrowser();
        launch(true);
        browser.openForLoginByHand(at, credentials);
        return Said.sentences(Said.of("connection.windowForLogin"), why);
    }

    /** The login is the user's, by hand in the window: a test whose login is by hand, played again in Build or shown in Demo. */
    void askLoginByHand() {
        connection = Connection.LOGIN_BY_HAND;
    }

    /** The site forgotten: the browser closed, the login and the connection gone. */
    void forget() {
        closeBrowser();
        credentials = Credentials.none();
        known = Credentials.none();
        siteId = "";
        connection = Connection.DISCONNECTED;
        url = null;
        origin = null;
        loginSteps = List.of();
        loginByHand = false;
        shown = false;
    }

    /** Closes the browser without the lock: whatever holds it then fails at its next call to the browser. */
    void closeNow() {
        closed.countDown();
        Browser open = browser;
        if (open != null) open.close();
    }

    /** The browser, once connected. */
    Browser browser() {
        Browser open = browser;
        if (open == null) throw new JTestsException(Said.of("connection.connectFirst"));
        return open;
    }

    /** The browser, once logged in. */
    Browser loggedInBrowser() {
        Browser open = browser();
        if (connection == Connection.LOGIN_BY_HAND) {
            throw new JTestsException(Said.of("connection.logInByHandFirst"));
        }
        return open;
    }

    /** Refuses what needs the site open, before it is: the same refusal as {@link #browser()}'s. */
    void requireOpen() { browser(); }

    /** Refuses what needs the site logged in, before it is: the same refusal as {@link #loggedInBrowser()}'s. */
    void requireLoggedIn() { loggedInBrowser(); }

    boolean isOpen() { return browser != null; }

    /** Before the page is read again: a frame left over must not be in the snapshot, nor stop a step. */
    void clearHighlightQuietly() {
        try {
            if (isOpen()) browser().clearHighlight();
        } catch (BrowserException ignored) {
            // the page changed under the frame: there is nothing left to clear
        }
    }

    /** Whether the browser has a window the user sees. */
    boolean isShown() { return shown; }

    String siteId() { return siteId; }

    Connection connection() { return connection; }

    /** The page connected to; null when disconnected. */
    URI url() { return url; }

    URI origin() { return origin; }

    Credentials credentials() { return credentials; }

    List<BrowserStep> loginSteps() { return loginSteps; }

    boolean loginByHand() { return loginByHand; }

    /** Where the login given for the site worked on is read: what every text is scrubbed of too. */
    void scrubAlso(Supplier<Credentials> given) { this.given = given; }

    /** A text that leaves the browser, without the credentials: the login given for the site, and the browser's. */
    String scrub(String text) {
        Credentials login = given.get(), held = known;
        String scrubbed = login.scrub(text);
        boolean same = held.username().equals(login.username()) && held.password().equals(login.password());
        return same ? scrubbed : held.scrub(scrubbed);
    }

    /** A browser's or a model's failure, in words for the user, without the credentials. */
    JTestsException failure(Exception failure) {
        if (failure instanceof LoginLimit.GivenUp limited) return new JTestsException(limited.said());
        return new JTestsException(scrub(failure.getMessage()));
    }

    /** The browser given {@code login} on {@code site}: the site's login known for scrubbing, until another site's. */
    private void use(String site, Credentials login) {
        if (!site.equals(siteId)) known = Credentials.none();
        siteId = site;
        credentials = login;
        if (!login.isEmpty()) known = login;
    }

    private void launch(boolean inAWindow) throws BrowserException {
        closed = new CountDownLatch(1);
        browser = browsers.launch(inAWindow);
        shown = inAWindow;
    }

    private void closeBrowser() {
        if (browser != null) browser.close();
        browser = null;
    }
}
