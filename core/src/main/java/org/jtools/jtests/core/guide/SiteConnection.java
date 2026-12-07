package org.jtools.jtests.core.guide;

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
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.WebAddress;
import org.jtools.jtests.core.guide.GuideSession.Connection;
import org.jtools.jtests.core.port.GuidedBrowser;
import org.jtools.jtests.core.port.GuidedBrowser.BrowserException;
import org.jtools.jtests.core.step.GuideStep;

/**
 * The chat's site: its browser, the login, and the origin every step stays on. {@link GuideSession}'s lock guards it,
 * except {@link #closeNow()}, which never waits.
 */
final class SiteConnection {

    private final GuidedBrowser.Launcher browsers;
    /** Volatile: closed without the lock, so that a stop never waits for a model's answer. */
    private volatile GuidedBrowser browser;
    private String siteId = "";
    private Connection connection = Connection.DISCONNECTED;
    private URI url;
    private URI origin;
    private Credentials credentials = Credentials.none();
    private List<GuideStep> loginSteps = List.of();
    private boolean loggedInByHand;

    SiteConnection(GuidedBrowser.Launcher browsers) {
        this.browsers = browsers;
    }

    /** Opens the site in a new browser and logs in; the login's message. A failure leaves the site half open: forget it. */
    String open(String site, URI target, Credentials login) throws BrowserException {
        closeBrowser();
        siteId = site;
        credentials = login;
        browser = browsers.launch();
        GuidedBrowser.Login done = browser.open(target, credentials);
        url = target;
        // the site's origin as it answers, once redirected (http to https, a www.): every navigate must stay on it
        origin = done.loggedIn() ? WebAddress.originOf(URI.create(browser.snapshot().url())) : WebAddress.originOf(target);
        loginSteps = done.steps();
        loggedInByHand = false;
        connection = done.loggedIn() ? Connection.LOGGED_IN : Connection.LOGIN_BY_HAND;
        return done.message();
    }

    /** The user has logged in by hand: the origin is the page's now, and the test will pause there for them. */
    void confirmLoggedIn() throws BrowserException {
        origin = WebAddress.originOf(URI.create(browser().snapshot().url()));
        connection = Connection.LOGGED_IN;
        loginSteps = List.of();
        loggedInByHand = true;
    }

    /** Whether the test has no login yet: none recorded when the site was opened, none done by hand. */
    boolean testHasNoLogin() { return loginSteps.isEmpty() && !loggedInByHand; }

    /**
     * Logs in on the page as it is now, with the site's login given since it was opened: the steps become the test's
     * login, the origin the page's once logged in. A login that does not go through is left to the user, by hand.
     */
    String logInHere(Credentials login) throws BrowserException {
        GuidedBrowser.Login done = browser().logIn(login);
        credentials = login;
        if (!done.loggedIn()) {
            connection = Connection.LOGIN_BY_HAND;
            return done.message();
        }
        loginSteps = done.steps();
        origin = WebAddress.originOf(URI.create(browser().snapshot().url()));
        return done.message();
    }

    /** The login is the user's, by hand in the window: a test whose login was by hand, shown in Demo. */
    void askLoginByHand() {
        connection = Connection.LOGIN_BY_HAND;
    }

    /** Opens the site again and logs in as the connection did: a replay's start. */
    GuidedBrowser.Login reopen() throws BrowserException {
        return browser().open(url, credentials);
    }

    /** The site forgotten: the browser closed, the login and the connection gone. */
    void forget() {
        closeBrowser();
        credentials = Credentials.none();
        siteId = "";
        connection = Connection.DISCONNECTED;
        url = null;
        origin = null;
        loginSteps = List.of();
        loggedInByHand = false;
    }

    /** Closes the browser without the lock: whatever holds it then fails at its next call to the browser. */
    void closeNow() {
        GuidedBrowser open = browser;
        if (open != null) open.close();
    }

    /** The browser, once connected. */
    GuidedBrowser browser() {
        GuidedBrowser open = browser;
        if (open == null) throw new JTestsException("Connect to the application first.");
        return open;
    }

    /** The browser, once logged in. */
    GuidedBrowser loggedInBrowser() {
        GuidedBrowser open = browser();
        if (connection == Connection.LOGIN_BY_HAND) {
            throw new JTestsException("Log in by hand in the browser window first, then say you are logged in.");
        }
        return open;
    }

    boolean isOpen() { return browser != null; }

    String siteId() { return siteId; }

    Connection connection() { return connection; }

    /** The page connected to; null when disconnected. */
    URI url() { return url; }

    URI origin() { return origin; }

    Credentials credentials() { return credentials; }

    List<GuideStep> loginSteps() { return loginSteps; }

    boolean loggedInByHand() { return loggedInByHand; }

    /** A text that leaves the browser, without the credentials. */
    String scrub(String text) { return credentials.scrub(text); }

    /** A browser's or a model's failure, in words for the user, without the credentials. */
    JTestsException failure(Exception failure) {
        return new JTestsException(credentials.scrub(failure.getMessage()));
    }

    private void closeBrowser() {
        if (browser != null) browser.close();
        browser = null;
    }
}
