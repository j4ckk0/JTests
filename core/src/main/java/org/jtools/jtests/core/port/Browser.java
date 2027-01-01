package org.jtools.jtests.core.port;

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
import java.util.function.Consumer;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.Target;

/**
 * The browser JTests drives — Build's ({@code BuildSession}) and a site's analysis ({@code SiteMapper}) —: the browser
 * module implements it with Playwright. One page, in a window the user watches or out of sight ({@link Browsers});
 * every method waits until the browser is done.
 */
public interface Browser extends AutoCloseable {

    /** How a login went, and the steps that did it — the generated test repeats them, its credentials from the environment. */
    record Login(boolean loggedIn, List<BrowserStep> steps, Said said) {

        /** A login said in words JTests did not translate. */
        public Login(boolean loggedIn, List<BrowserStep> steps, String message) {
            this(loggedIn, steps, Said.asIs(message));
        }

        /** What it says, in English. */
        public String message() { return said.english(); }
    }

    /**
     * What a model reads of the page: its address, title, accessibility tree as Playwright's ARIA snapshot (YAML), and
     * the elements a step can act on, one per line, each with a CSS selector that finds it alone when there is one.
     */
    record PageSnapshot(String url, String title, String ariaTree, String elements) {
        /** A page read without its list of elements. */
        public PageSnapshot(String url, String title, String ariaTree) {
            this(url, title, ariaTree, "");
        }
    }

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

    /**
     * Opens the page for the user to log in on by hand: no login tried, the credentials kept all the same, as
     * {@link #open} keeps them — a step's target may hold their placeholders, as the page shows them once logged in.
     */
    void openForLoginByHand(URI url, Credentials credentials) throws BrowserException;

    PageSnapshot snapshot() throws BrowserException;

    /**
     * The target that finds, alone, the element on that line of the last snapshot's {@code elements}, from 1; null when
     * there is none, or none any more. A number means nothing beyond that snapshot: only the target goes in a test.
     */
    default Target listed(int number) throws BrowserException {
        return null;
    }

    /**
     * The targets that find, each alone, the elements in view the site's map calls that: a {@code link}, a {@code
     * heading}, a {@code button}, a field's role; an empty role for whatever opens a menu. The map names an element as a
     * person reads it, which is not always the name a target finds it by. In the page's order, those that cannot be
     * pressed or filled left out; empty when the page shows none.
     */
    default List<Target> called(String role, String name) throws BrowserException {
        return List.of();
    }

    /** Whether the page shows a login form now: a password field in view. */
    boolean asksForLogin() throws BrowserException;

    /**
     * What the site refused with 429, too many requests: whether the page the browser is on is itself that refusal, and
     * how many seconds the site asks to be left alone — a minute when it does not say —, 0 when it refused nothing.
     */
    record TooManyRequests(boolean thePage, int seconds) {
        public static final TooManyRequests NONE = new TooManyRequests(false, 0);
    }

    /**
     * What the site refused with 429 since last asked: the page, or what the page sent to its own site other than a read
     * — a login a script sends. {@code onceSettled}: once the page has settled, and, when it did refuse something, once a
     * login form a script draws again has had the time to. A browser that cannot tell says nothing was.
     */
    default TooManyRequests tooManyRequests(boolean onceSettled) throws BrowserException {
        return TooManyRequests.NONE;
    }

    /** Logs in on the page as it is now, the steps it took recorded: a login Build meets after the site was opened. */
    Login logIn(Credentials credentials) throws BrowserException;

    PageDom dom() throws BrowserException;

    /** The page as the user sees it, a PNG of the viewport. */
    byte[] screenshot() throws BrowserException;

    /**
     * How many elements of the page the target finds: a step is proposed only when it finds exactly one, or none for a
     * check the user asks for.
     */
    int count(Target target) throws BrowserException;

    /**
     * What an element is, for an action to be told fit for it or not: its tag, in lower case ({@code select}), its input
     * type ({@code text}, {@code checkbox}…; empty for another tag), the role its page writes on it (empty when none), and
     * whether its content is edited in place. Never what it holds.
     */
    record ElementKind(String tag, String type, String role, boolean editable) {
        /** Of an element the browser says nothing of. */
        public static final ElementKind UNKNOWN = new ElementKind("", "", "", false);
    }

    /**
     * What the first element the target finds is — for a label's text, the field it labels, on which the browser acts —;
     * {@link ElementKind#UNKNOWN} from a browser that cannot tell.
     */
    default ElementKind kindOf(Target target) throws BrowserException {
        return ElementKind.UNKNOWN;
    }

    /**
     * The step on what a person presses for it: the label of a box the page hides to draw its own, the link or the
     * button whose words a folded menu hides, neither of which the browser can press; as it was for any other. A
     * browser that cannot tell leaves it as it is.
     */
    default BrowserStep pressed(BrowserStep step) throws BrowserException {
        return step;
    }

    /**
     * What a field accepts, as the page itself says it, for the limit values a variant of a test types there: its
     * control ({@code textbox}, {@code spinbutton}, {@code combobox}…), its input type ({@code number}, {@code email}…,
     * empty for text), whether it is required, its {@code min}, {@code max} and {@code step} (empty when it has none), its
     * {@code minlength} and {@code maxlength} (-1 when it has none), its {@code pattern}, and a list's options. Whether it
     * is secret — a password, a one-time code, a card's number, a file —, which no variant ever types in.
     */
    record FieldLimits(String control, String type, boolean required, String min, String max, String step, int minLength, int maxLength,
            String pattern, List<String> options, boolean secret) {
        public FieldLimits {
            options = List.copyOf(options);
        }
    }

    /** The limits of the first element the target finds ({@link FieldLimits}). */
    default FieldLimits limits(Target target) throws BrowserException {
        throw new BrowserException("This browser cannot read a field's limits.");
    }

    /**
     * How the page took what was just done, as a person sees it: its address; the HTTP status of the page it led to (0
     * when it led to none since last asked); its title and main headings; the messages it shows ({@code role="alert"},
     * {@code status}, a live region); the fields it says are wrong, by their name, with the browser's or the page's
     * reason; the dialogs it opened ({@code alert}, {@code confirm}: dismissed, as they always are here); the errors
     * its scripts wrote; and the requests of its scripts the server refused or that never got an answer, by their
     * method and path ({@code POST /api/transfers → 500}). Never what a field holds. Read once the page has settled.
     * {@code messageElements}: for each message, in the same order, the CSS selector of the kind of element that shows
     * it ({@code [role="alert"]}, {@code output}…): where a check finds its words. Each list holds what came since last
     * asked, the page's texts cut short; core scrubs them before they are kept or shown.
     */
    record PageReaction(String url, int status, String title, List<String> headings, List<String> messages, List<String> messageElements,
            List<String> invalidFields, List<String> dialogs, List<String> scriptErrors, List<String> failedRequests) {
        public PageReaction {
            headings = List.copyOf(headings);
            messages = List.copyOf(messages);
            messageElements = List.copyOf(messageElements);
            invalidFields = List.copyOf(invalidFields);
            dialogs = List.copyOf(dialogs);
            scriptErrors = List.copyOf(scriptErrors);
            failedRequests = List.copyOf(failedRequests);
        }
    }

    /**
     * Whether the first element the target finds holds exactly that value — a field what was typed in it, a list the
     * option chosen —, never what it holds: a field that keeps fewer characters than were typed ({@code maxlength}) does
     * not.
     */
    default boolean holds(Target target, String value) throws BrowserException {
        throw new BrowserException("This browser cannot tell what a field holds.");
    }

    /** How the page took the last steps ({@link PageReaction}): what a variant of a test is told by. */
    default PageReaction reaction() throws BrowserException {
        throw new BrowserException("This browser cannot tell how the page took a step.");
    }

    /** Draws a frame around the step's element, its caption beside it, numbered; a {@code navigate} shows its caption alone. */
    void highlight(BrowserStep step, int number) throws BrowserException;

    void clearHighlight() throws BrowserException;

    /** Brings the browser's window in front of the others, for the person to watch it; a browser without one does nothing. */
    default void bringToFront() throws BrowserException {}

    /**
     * Does the step as a person would, for a demo: a pointer glides to its element and clicks there, a field is typed
     * letter by letter. The same step as {@link #perform}, only seen; a browser without a pointer just does it.
     */
    default void demonstrate(BrowserStep step) throws BrowserException {
        perform(step);
    }

    /** Does the step, the session's credentials (given to {@link #open} or {@link #logIn}) replacing its placeholders. */
    void perform(BrowserStep step) throws BrowserException;

    /**
     * What the site map keeps of a page: its address, the HTTP status it was served with (0 when the page changed
     * without one, as a script's page does), its title and headings, its visible buttons and fields, its forms, its
     * links, the buttons in view that open a menu, a tab or a list, and those that may lead to a page. Never what a
     * field holds.
     */
    record PageOutline(String url, int status, String title, List<String> headings, List<String> controls, List<OutlineForm> forms,
                       List<OutlineLink> links, List<OutlineOpener> openers, List<OutlineWay> ways) {
        /** A page without buttons that may lead to a page. */
        public PageOutline(String url, int status, String title, List<String> headings, List<String> controls, List<OutlineForm> forms,
                           List<OutlineLink> links, List<OutlineOpener> openers) {
            this(url, status, title, headings, controls, forms, links, openers, List.of());
        }

        /** A page without forms, nor buttons that open something. */
        public PageOutline(String url, int status, String title, List<String> headings, List<String> controls, List<OutlineLink> links) {
            this(url, status, title, headings, controls, List.of(), links, List.of());
        }
    }

    /**
     * A link of the page, by its place among the page's links: its name, its {@code href} as written — empty when it
     * has none —, that address made absolute, and whether it is in view (only a link in view can be followed by a click).
     */
    record OutlineLink(int index, String name, String href, String address, boolean visible) {}

    /**
     * A button in view, or a menu's entry, that is no link and may lead to a page all the same: its script says where,
     * once pressed. By its place among those of the page, its role and name; {@code navigates} when the site says it is
     * there for that: in its navigation or in a menu.
     */
    record OutlineWay(int index, String role, String name, boolean navigates) {}

    /**
     * A form in view: its name (empty when it has none), its fields, the button that sends it ({@code button "Save"};
     * empty when none), by its place among the page's forms — those in view or not —, and the buttons in view in it,
     * the one that sends it among them.
     */
    record OutlineForm(String name, List<OutlineField> fields, String submit, int index, List<String> buttons) {
        public OutlineForm {
            fields = List.copyOf(fields);
            buttons = List.copyOf(buttons);
        }

        /** A form read without its place and its buttons: one no analysis presses. */
        public OutlineForm(String name, List<OutlineField> fields, String submit) {
            this(name, fields, submit, -1, List.of());
        }
    }

    /**
     * A field of a form: {@code textbox "Email"}, its type when it says more than text ({@code email},
     * {@code password}…), whether it is required.
     */
    record OutlineField(String control, String type, boolean required) {}

    /**
     * A button in view, outside any form, that opens something rather than doing it — a menu, a tab, a list: by its
     * place among such buttons, and its name.
     */
    record OutlineOpener(int index, String name) {}

    /** Opens that address — no step of a test, no login — and reads its outline: the site map's way from page to page. */
    default PageOutline visit(URI url) throws BrowserException {
        throw new BrowserException("This browser cannot map a site.");
    }

    /** The outline of the page as it is now. */
    default PageOutline outline() throws BrowserException {
        throw new BrowserException("This browser cannot map a site.");
    }

    /**
     * Clicks that link of the page, as a person following it would, and answers the address the browser is at then —
     * the same one when the link led nowhere: a link a script follows, which its {@code href} does not say. The link
     * is found again just before: at its place when it is still there with its name and {@code href}, else the first
     * in view that has them; none, and nothing is clicked.
     */
    default String follow(OutlineLink link) throws BrowserException {
        throw new BrowserException("This browser cannot map a site.");
    }

    /** Presses that button, found again as a link is, and answers the address the browser is at then. */
    default String follow(OutlineWay way) throws BrowserException {
        throw new BrowserException("This browser cannot map a site.");
    }

    /**
     * Clicks that button — found again as {@link #follow} finds a link — and answers the page's outline then: the links
     * and buttons the menu, tab or list it opens shows. Nothing is clicked when it is gone.
     */
    default PageOutline expand(OutlineOpener opener) throws BrowserException {
        throw new BrowserException("This browser cannot map a site.");
    }

    /**
     * From now on, sends nothing that could change the site: every request but a read (GET, HEAD, OPTIONS) is
     * cancelled before it leaves the browser, and no WebSocket reaches the server. What was cancelled is told by
     * {@link #takeRefusedWrites}. What it presses then changes nothing.
     */
    default void onlyRead() throws BrowserException {
        throw new BrowserException("This browser cannot map a site.");
    }

    /**
     * As {@link #onlyRead}, but each page {@link #visit visited} sends what it sends on its own while it opens, as it does
     * for anyone who opens it: a site may ask for its data, or keep its session, by requests that are no reads, or on a
     * WebSocket. Once it has opened, and so for whatever is clicked on it, nothing but reads leaves. A form a page sends
     * on its own is stopped all the same. The site map's browser, once logged in.
     */
    default void onlyReadOnceOpened() throws BrowserException { onlyRead(); }

    /**
     * Lets what the page sends reach the site again, after {@link #onlyRead}. The page as it is keeps what it lost
     * meanwhile — a live channel that answers nothing, a request cancelled as it loaded —: open it again.
     */
    default void letWrite() throws BrowserException {
        throw new BrowserException("This browser cannot map a site.");
    }

    /** The writes cancelled since this was last asked, oldest first: {@code POST /reports/preview}, the address's path alone. */
    default List<String> takeRefusedWrites() {
        return List.of();
    }

    /**
     * Fills that form's fields — found again by its place, its name and its fields — with these values, one for each
     * field, an empty one leaving it as it is ({@code x} checks a box, picks a list's first choice), then presses that
     * button of it; answers the page's outline then: a sub-form it showed, or the page it led to. Never meant for a form
     * that holds the login: {@link #onlyRead} first.
     */
    default PageOutline press(OutlineForm form, List<String> values, String button) throws BrowserException {
        throw new BrowserException("This browser cannot map a site.");
    }

    /** The address the page is at now, at once: without waiting for it to settle, as {@link #snapshot} does. */
    default String address() throws BrowserException {
        return snapshot().url();
    }

    /** Whether the browser has a window the user sees and acts in: none when launched out of sight, or always so ({@code --headless}). */
    default boolean hasWindow() { return false; }

    /**
     * What the user did in the browser's window while they show the test what to do ("Let me show you"), as the page
     * saw it: facts only — the element's possible targets, best first, and what was typed or chosen —, which JTests
     * turns into a step, checked as a model's would be. A secret field's value — a password, a one-time code, a card's
     * number — is never sent: {@link Kind#SECRET}.
     */
    record Shown(Kind kind, List<Target> targets, String value) {

        public enum Kind {
            /** A click on an element, or on a text. */
            CLICK,
            /** A field's value typed, told once the field is left, Enter pressed, or the showing finished. */
            FILL,
            /** A list's option chosen: its label. */
            SELECT,
            TICK,
            UNTICK,
            /** A key pressed in a field: Enter. */
            PRESS,
            /** Alt+click: what the test should check is there — its text, when it has one. */
            CHECK,
            /** Something typed in a secret field — a password, a one-time code, a card's number —: no step, its value never sent. */
            SECRET,
            /** The window was closed: nothing more is shown. */
            CLOSED
        }

        public Shown {
            targets = List.copyOf(targets);
        }
    }

    /**
     * Starts telling {@code shown} what the user does in the window, on a thread of the browser's — never its owner's,
     * so {@code shown} may ask the browser ({@link #count}). The page's own actions are not told apart from the user's:
     * nothing else may drive the browser meanwhile.
     */
    default void startShowing(Consumer<Shown> shown) throws BrowserException {
        throw new BrowserException("This browser records nothing.");
    }

    /**
     * Ends the showing once what the user did is all told: the field they were typing in, then every action told,
     * handed to the consumer before this returns — a wait the browser bounds, and none when the consumer itself
     * calls this, as it does when the window closed.
     */
    default void finishShowing() throws BrowserException { stopShowing(); }

    /** Stops telling what the user does. */
    default void stopShowing() {}

    /** A picture of the page as the browser painted it: a JPEG, and when, in milliseconds since the epoch. */
    record Frame(byte[] jpeg, long millis) {}

    /**
     * Starts handing {@code frames} each picture of the page the browser paints: its demo filmed. A page that does not
     * change paints none, and none is handed while the browser is asked nothing: each frame says when it was painted.
     */
    default void startFilming(Consumer<Frame> frames) throws BrowserException {
        throw new BrowserException("This browser films nothing.");
    }

    /** Stops filming; nothing once stopped, or never started. */
    default void stopFilming() {}

    @Override
    void close();

    /** Why the browser could not do what it was asked, in its own words: the caller scrubs them. */
    class BrowserException extends Exception {
        public BrowserException(String message) { super(message); }

        public BrowserException(String message, Throwable cause) { super(message, cause); }
    }
}
