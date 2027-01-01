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

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import com.microsoft.playwright.ElementHandle;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;
import com.microsoft.playwright.TimeoutError;
import com.microsoft.playwright.options.AriaRole;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.port.Browser.Login;
import org.jtools.jtests.core.script.JUnitTestWriter;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;

/**
 * Logs in on a page by its login form, the way most applications draw one: a password field, the login field before
 * it — on the same page, or on a first page of its own — and the button that sends them. Each field and button is
 * recorded as a step with a selector of its own (its id, else its name, else its tag and type), for the test to log
 * in the same way. A dialog open over the form is closed first ({@link CoveringDialog}). A login it cannot finish —
 * no password field after the login, or the form still shown once sent — is left to the user, in the window.
 */
final class LoginFormFiller {

    private static final String PASSWORD_FIELD = JUnitTestWriter.PASSWORD_FIELD;
    /**
     * A field that says it is a login, wherever it is: enough to type the username in when no password field is shown
     * yet (a two-step login). A search box or a newsletter's email field is not one.
     */
    private static final List<String> EXPLICIT_LOGIN_FIELDS = List.of("input[autocomplete=username]:visible",
            "input[name*=user i]:visible", "input[id*=user i]:visible", "input[name*=login i]:visible", "input[id*=login i]:visible");
    /** In the password's form only, the likelier first: the field before the password, whatever it is called. */
    private static final List<String> LOGIN_FIELDS_BESIDE_PASSWORD = List.of("input[autocomplete=username]:visible",
            "input[type=email]:visible", "input[name*=user i]:visible", "input[id*=user i]:visible", "input[name*=login i]:visible",
            "input[name*=mail i]:visible", "input[type=text]:visible", "input:not([type]):visible");
    private static final List<String> SUBMIT_IN_FORM = List.of("button[type=submit]:visible", "input[type=submit]:visible", "button:not([type]):visible");
    private static final Pattern SUBMIT_NAME = Pattern.compile(
            "log ?in|sign ?in|connexion|se connecter|s'identifier|continue|continuer|next|suivant|submit|valider|ok", Pattern.CASE_INSENSITIVE);
    /**
     * The selectors that may find an element again on the page loaded anew, best first: an id that says what it is
     * ({@code #username}), its name, its type. A site's framework may well make an id up at each load: one that holds a
     * figure ({@code #input-r7}) is never taken, one that says nothing of a login ({@code #mantine-agatjsrha}) is left to
     * {@link #UNCLEAR_ID}.
     */
    private static final String OWN_SELECTORS = """
            el => {
              const tag = el.tagName.toLowerCase(), found = [];
              const says = /user|login|logon|sign|mail|pass|pwd|submit|connect|account|name|ident/i;
              if (!/[0-9:]/.test(el.id) && says.test(el.id)) found.push('#' + CSS.escape(el.id));
              if (el.name) found.push(tag + '[name="' + el.name.replace(/["\\\\]/g, '\\\\$&') + '"]');
              found.push(tag + (el.type ? '[type=' + el.type + ']' : '') + ':visible');
              return found;
            }
            """;
    /** An element's id that may be made up at each load, though it holds no figure: taken when only its place is left. */
    private static final String UNCLEAR_ID = "el => el.id && !/[0-9:]/.test(el.id) ? '#' + CSS.escape(el.id) : ''";
    private static final double FIELD_WAIT_MS = 8_000, LEAVE_WAIT_MS = 10_000;
    /** How long a login form drawn by the page's scripts after it loaded is waited for, before the page is taken as having none. */
    private static final double FORM_WAIT_MS = 5_000;
    private static final long GONE_FOR_MS = JUnitTestWriter.LOGIN_GONE_FOR_MS;
    private static final double POLL_MS = 250;
    /** How long the login's button is pressed before what may have opened over it is looked for. */
    private static final double PRESSED_MS = 2_000;

    private final Page page;
    private final Credentials credentials;
    private final List<BrowserStep> steps = new ArrayList<>();

    private LoginFormFiller(Page page, Credentials credentials) {
        this.page = page;
        this.credentials = credentials;
    }

    /** Logs in on the page as it is now: no login form, nothing to do — the application is open, or the user was logged in already. */
    static Login logIn(Page page, Credentials credentials) {
        return new LoginFormFiller(page, credentials).logIn();
    }

    private Login logIn() {
        Locator password = page.locator(PASSWORD_FIELD);
        try {
            page.locator(PASSWORD_FIELD + ", " + String.join(", ", EXPLICIT_LOGIN_FIELDS)).first()
                    .waitFor(new Locator.WaitForOptions().setTimeout(FORM_WAIT_MS));
        } catch (PlaywrightException none) {
            return new Login(true, List.of(), Said.of("login.noForm"));
        }
        Locator username = password.count() > 0 ? usernameBeside(password.first()) : explicitLoginField();
        if (password.count() == 0) {
            if (username == null) return new Login(true, List.of(), Said.of("login.noForm"));
            // a login field alone: the password comes on the next page (a two-step login)
            fill(username, BrowserStep.USERNAME, "Type your username.");
            submit(username);
            try {
                password.first().waitFor(new Locator.WaitForOptions().setTimeout(FIELD_WAIT_MS));
            } catch (PlaywrightException none) {
                return byHand(Said.of("login.noPasswordAfter"));
            }
        } else if (username != null) {
            fill(username, BrowserStep.USERNAME, "Type your username.");
        }
        Locator passwordField = password.first();
        fill(passwordField, BrowserStep.PASSWORD, "Type your password.");
        submit(passwordField);
        if (!leftTheLoginForm()) return byHand(Said.of("login.stillShown"));
        page.waitForLoadState();
        return new Login(true, List.copyOf(steps), Said.of("login.done"));
    }

    /**
     * Whether the login form has gone for good: its password field absent for {@value #GONE_FOR_MS} ms in a row. A page
     * whose scripts draw the form after it loads shows none for a moment — after a refused login too.
     */
    private boolean leftTheLoginForm() {
        long deadline = System.currentTimeMillis() + (long) LEAVE_WAIT_MS;
        long goneSince = -1;
        while (System.currentTimeMillis() < deadline) {
            try {
                page.waitForLoadState();
                boolean gone = page.locator(PASSWORD_FIELD).count() == 0;
                long now = System.currentTimeMillis();
                if (!gone) goneSince = -1;
                else if (goneSince < 0) goneSince = now;
                else if (now - goneSince >= GONE_FOR_MS) return true;
            } catch (PlaywrightException navigating) {
                goneSince = -1;   // the page changed while it was read: read the next one
            }
            page.waitForTimeout(POLL_MS);
        }
        return false;
    }

    private Login byHand(Said why) {
        return new Login(false, List.copyOf(steps), Said.of("login.byHand", why));
    }

    private Locator explicitLoginField() {
        for (String selector : EXPLICIT_LOGIN_FIELDS) {
            Locator field = page.locator(selector);
            if (field.count() > 0) return field.first();
        }
        return null;
    }

    /** The login field of the password's form; without a form, an explicit login field of the page. */
    private Locator usernameBeside(Locator passwordField) {
        Locator form = passwordField.locator("xpath=ancestor::form");
        if (form.count() == 0) return explicitLoginField();
        for (String selector : LOGIN_FIELDS_BESIDE_PASSWORD) {
            Locator field = form.first().locator(selector);
            if (field.count() > 0) return field.first();
        }
        return null;
    }

    private void fill(Locator field, String placeholder, String caption) {
        steps.addAll(CoveringDialog.close(page, field));
        field.fill(credentials.fillIn(placeholder));
        steps.add(new BrowserStep(StepAction.FILL, ownTarget(field), placeholder, caption));
    }

    /** Sends the form the field belongs to: its submit button, else a button named like one, else Enter in the field. */
    private void submit(Locator field) {
        Locator button = submitButton(field);
        if (button != null) {
            // a dialog may open while the fields are typed; one that stays takes the click, not the key
            steps.addAll(CoveringDialog.close(page, button));
            if (!CoveringDialog.covers(button)) {
                BrowserStep sent = new BrowserStep(StepAction.CLICK, ownTarget(button), null, "Send the login form.");
                if (pressed(button)) {
                    steps.add(sent);
                    return;
                }
                steps.addAll(CoveringDialog.close(page, button));
                if (!CoveringDialog.covers(button)) {
                    button.click();
                    steps.add(sent);
                    return;
                }
            }
        }
        steps.add(new BrowserStep(StepAction.PRESS, ownTarget(field), "Enter", "Send the login form."));
        field.press("Enter");
    }

    /** Presses the button; false when a dialog opened over it just then and took the press, which never reached the button. */
    private static boolean pressed(Locator button) {
        try {
            button.click(new Locator.ClickOptions().setTimeout(PRESSED_MS));
            return true;
        } catch (TimeoutError notPressed) {
            if (CoveringDialog.covers(button)) return false;
            // slow to be ready, and nothing over it: given all its time
            button.click();
            return true;
        }
    }

    private Locator submitButton(Locator field) {
        Locator form = field.locator("xpath=ancestor::form");
        if (form.count() > 0) {
            for (String selector : SUBMIT_IN_FORM) {
                Locator button = form.first().locator(selector);
                if (button.count() > 0) return button.first();
            }
        }
        Locator named = page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(SUBMIT_NAME));
        return named.count() > 0 ? named.first() : null;
    }

    /**
     * The target that finds that element, tried now as the saved test will: the first of what it finds is the element
     * itself — "the first button in view" may be the one that shows the password.
     */
    private static Target ownTarget(Locator element) {
        Page page = element.page();
        ElementHandle own = element.elementHandle();
        for (Object selector : (List<?>) element.evaluate(OWN_SELECTORS)) {
            if (isFirst(page.locator((String) selector), own)) return Target.of(Target.Kind.CSS, (String) selector);
        }
        String text = String.valueOf(element.evaluate("el => (el.innerText || '').trim()"));
        if ("BUTTON".equals(element.evaluate("el => el.tagName")) && !text.isEmpty()
                && isFirst(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(text).setExact(true)), own)) {
            return Target.role("button", text);
        }
        String id = String.valueOf(element.evaluate(UNCLEAR_ID));
        if (!id.isEmpty() && isFirst(page.locator(id), own)) return Target.of(Target.Kind.CSS, id);
        return Target.of(Target.Kind.CSS, String.valueOf(element.evaluate(PLACE)));
    }

    /** An element by its place under the page's body: the last resort. */
    private static final String PLACE = """
            el => {
              const path = [];
              for (let at = el; at && at !== document.body; at = at.parentElement) {
                path.unshift(at.tagName.toLowerCase() + ':nth-child(' + ([...at.parentElement.children].indexOf(at) + 1) + ')');
              }
              return ['body', ...path].join(' > ');
            }
            """;

    private static boolean isFirst(Locator found, ElementHandle element) {
        return found.count() > 0 && Boolean.TRUE.equals(found.first().evaluate("(first, element) => first === element", element));
    }
}
