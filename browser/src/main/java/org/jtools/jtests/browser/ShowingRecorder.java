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

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Logger;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;
import org.jtools.framework.support.Json;
import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.port.Browser.Shown;
import org.jtools.jtests.core.step.Target;

/**
 * What the user does in the window while showing the test what to do: a script in every page tells {@link #BINDING} each
 * action as facts, read here as a {@link Shown} with the targets that find its element alone. A page records while its
 * tab is marked ({@link #MARK}, sessionStorage); a password's value never leaves it; Alt+click is a check, never done.
 * The browser's thread queues the actions between its other calls, and a thread of their own hands them on.
 */
final class ShowingRecorder {

    private static final Logger LOG = Logger.getLogger(ShowingRecorder.class.getName());

    /** The function the page calls with each action, as JSON. */
    static final String BINDING = "jtestsShown";
    /** The tab's mark that it is recording. */
    static final String MARK = "jtests-showing";

    /** Marks the tab as recording: the script records only while the mark is there. */
    static final String START = "() => { try { sessionStorage.setItem('" + MARK + "', '1'); } catch (none) {} }";
    static final String STOP = "() => { try { sessionStorage.removeItem('" + MARK + "'); } catch (none) {} }";
    /** The field the user is typing in told now, its value not yet sent: Done is clicked in another window, which leaves it focused. */
    static final String FLUSH = "() => window.__jtestsFlush ? window.__jtestsFlush() : null";

    static final String SCRIPT = """
            (() => {
              if (window.__jtestsShowing) return;
              window.__jtestsShowing = true;
              const recording = () => { try { return sessionStorage.getItem('%s') === '1'; } catch (none) { return false; } };
              const tidy = (text) => (text || '').replace(/\\s+/g, ' ').trim().slice(0, 80);
              const interactive = 'a[href], button, input, select, textarea, summary, [role=button], [role=link], [role=checkbox], [role=radio], '
                + '[role=tab], [role=menuitem], [role=option], [role=switch], [contenteditable=true]';
              const labelOf = (e) => tidy(e.labels && e.labels.length ? e.labels[0].innerText : '');
              const nameOf = (e) => {
                const shown = e.tagName === 'INPUT' && ['submit', 'button', 'reset'].includes(e.type) ? e.value : '';
                return tidy(e.getAttribute('aria-label') || labelOf(e) || (['INPUT', 'SELECT', 'TEXTAREA'].includes(e.tagName) ? '' : e.innerText)
                  || shown || e.getAttribute('placeholder') || e.getAttribute('title') || e.getAttribute('alt') || '');
              };
              const roleOf = (e) => {
                if (e.getAttribute('role')) return e.getAttribute('role');
                switch (e.tagName) {
                  case 'A': return 'link';
                  case 'BUTTON': return 'button';
                  case 'SELECT': return 'combobox';
                  case 'TEXTAREA': return 'textbox';
                  case 'INPUT': return ({checkbox: 'checkbox', radio: 'radio', submit: 'button', button: 'button', reset: 'button',
                    search: 'searchbox', number: 'spinbutton', range: 'slider'})[e.type] || 'textbox';
                  case 'H1': case 'H2': case 'H3': case 'H4': case 'H5': case 'H6': return 'heading';
                  case 'IMG': return 'img';
                  default: return '';
                }
              };
              const alone = (css) => { try { return document.querySelectorAll(css).length === 1; } catch (bad) { return false; } };
              const cssOf = (e) => {
                const tag = e.tagName.toLowerCase();
                if (e.id && alone('#' + CSS.escape(e.id))) return '#' + CSS.escape(e.id);
                for (const attribute of ['data-test', 'data-testid', 'data-test-id', 'data-qa', 'name']) {
                  const value = e.getAttribute(attribute);
                  if (!value) continue;
                  const css = tag + '[' + attribute + '="' + value.replace(/"/g, '\\\\"') + '"]';
                  if (alone(css)) return css;
                }
                return '';
              };
              // whether one element alone passes: told now, as the page is — once a link is followed, it is no longer there to count
              const candidates = interactive + ', p, span, div, li, td, th, dt, dd, h1, h2, h3, h4, h5, h6, label, img, strong, em, b';
              const onlyOne = (test) => {
                let found = 0;
                for (const other of document.querySelectorAll(candidates)) if (test(other) && ++found > 1) return false;
                return found === 1;
              };
              const ownText = (x) => { const text = tidy(x.innerText); return text && ![...x.children].some((child) => tidy(child.innerText) === text) ? text : ''; };
              const facts = (e) => {
                const role = roleOf(e), name = nameOf(e), label = labelOf(e), placeholder = tidy(e.getAttribute('placeholder'));
                const testId = tidy(e.getAttribute('data-testid'));
                const text = ['INPUT', 'SELECT', 'TEXTAREA'].includes(e.tagName) ? '' : ownText(e) || tidy(e.innerText);
                return {
                  role: role, name: name && onlyOne((x) => roleOf(x) === role && nameOf(x) === name) ? name : '',
                  label: label && onlyOne((x) => labelOf(x) === label) ? label : '',
                  placeholder: placeholder && onlyOne((x) => x.getAttribute('placeholder') === e.getAttribute('placeholder')) ? placeholder : '',
                  testId: testId && onlyOne((x) => x.getAttribute('data-testid') === e.getAttribute('data-testid')) ? testId : '',
                  text: text && onlyOne((x) => ownText(x) === text) ? text : '',
                  css: cssOf(e)
                };
              };
              const send = (kind, e, value) => {
                // a field typed in and not left yet is told first: what was done before comes before
                const active = document.activeElement;
                if (kind !== 'fill' && kind !== 'secret' && active && active !== e && field(active) && active.__jtestsTyped) filled(active);
                try { return window.%s(JSON.stringify(Object.assign({kind: kind, value: value === undefined ? '' : value}, facts(e)))); } catch (gone) { return null; }
              };
              const field = (e) => e && (e.tagName === 'TEXTAREA' || e.isContentEditable
                || (e.tagName === 'INPUT' && !['submit', 'button', 'reset', 'image', 'checkbox', 'radio', 'file', 'hidden'].includes(e.type)));
              // a password, a one-time code, a card's details — one shown as text once typed too: never sent
              const secret = (e) => e.__jtestsSecret || e.type === 'password'
                || /password|one-time-code|cc-/.test(e.getAttribute('autocomplete') || '')
                || /pass|pwd|otp|cvc|cvv/i.test((e.getAttribute('name') || '') + ' ' + (e.id || ''));
              // a field's value, once: when it is left, or Enter pressed in it
              const filled = (e) => {
                const value = e.isContentEditable ? e.innerText : e.value;
                if (e.__jtestsValue === value) return null;
                e.__jtestsValue = value;
                return secret(e) ? send('secret', e, '') : send('fill', e, value);
              };
              const typed = (event) => {
                const e = event.target;
                if (!(e instanceof Element)) return;
                if (event.type === 'input') e.__jtestsTyped = true;
                if (e.type === 'password') e.__jtestsSecret = true;
              };
              document.addEventListener('focusin', typed, true);
              document.addEventListener('input', typed, true);
              window.__jtestsFlush = () => {
                const e = document.activeElement;
                return recording() && e && field(e) && e.__jtestsTyped ? filled(e) : null;
              };
              document.addEventListener('click', (event) => {
                if (!recording()) return;
                const at = event.target instanceof Element ? event.target : event.target.parentElement;
                if (!at) return;
                if (event.altKey) {
                  // a check: what is there, never done on the page
                  event.preventDefault();
                  event.stopImmediatePropagation();
                  const checked = at.closest(interactive) || at;
                  // a secret field's value is never sent, not even to check it
                  if (field(checked) && secret(checked)) send('secret', checked, '');
                  else send('check', checked, tidy(checked.innerText || checked.value || ''));
                  return;
                }
                const label = at.closest('label');
                // a label's click goes to its field: a box ticked says so itself, a field is only focused
                if (label && label.control) return;
                const element = at.closest(interactive);
                if (element && (field(element) || element.tagName === 'SELECT' || element.tagName === 'OPTION')) return;
                if (element && element.tagName === 'INPUT' && ['checkbox', 'radio'].includes(element.type)) return;
                send('click', element || at);
              }, true);
              document.addEventListener('change', (event) => {
                if (!recording()) return;
                const e = event.target;
                if (!(e instanceof Element)) return;
                if (e.tagName === 'SELECT') send('select', e, tidy(e.selectedOptions.length ? e.selectedOptions[0].label : e.value));
                else if (e.tagName === 'INPUT' && ['checkbox', 'radio'].includes(e.type)) send(e.checked ? 'tick' : 'untick', e);
                else if (field(e)) filled(e);
              }, true);
              document.addEventListener('keydown', (event) => {
                if (!recording() || event.key !== 'Enter') return;
                const e = event.target;
                if (!(e instanceof Element) || !field(e) || e.tagName === 'TEXTAREA' || e.isContentEditable) return;
                filled(e);
                if (!secret(e)) send('press', e, 'Enter');
              }, true);
              document.addEventListener('focusout', (event) => {
                if (recording() && event.target instanceof Element && event.target.isContentEditable) filled(event.target);
              }, true);
            })();
            """.formatted(MARK, BINDING);

    private static final Set<String> ROLES = Set.of("link", "button", "checkbox", "radio", "tab", "menuitem", "option", "switch", "textbox",
            "searchbox", "combobox", "spinbutton", "slider", "heading", "img");

    /** Runs work on the browser's thread, and waits for it. */
    @FunctionalInterface
    interface OnOwner {
        void run(Runnable work) throws BrowserException;
    }

    /** How long the owner waits for the page's events at a time while showing: the other calls go between. */
    private static final double PUMP_MS = 100;
    /** How long Done waits for the next of the last actions told to become a step: a consumer stuck that long is left. */
    private static final long DRAIN_WAIT_MS = 5_000;

    /** The browser's thread, which alone may call Playwright, and its page, read there. */
    private final ExecutorService owner;
    private final Supplier<Page> page;
    private final OnOwner onOwner;
    /** While the user shows the test what to do. */
    private volatile boolean showing;
    /** The actions the page tells, put here on the owner's thread and taken by {@link #drain}. */
    private final LinkedBlockingQueue<String> told = new LinkedBlockingQueue<>();
    /** The recorder's script and its binding, once in the window: they cannot be taken off. */
    private boolean installed;
    /** The page went elsewhere while showing: its origin's mark set at the owner's next turn. */
    private volatile boolean markAgain;
    /** The thread that hands the actions told to the consumer. */
    private volatile Thread drain;
    /** How many actions it took from the queue, each made a step or refused: Done goes on waiting while this grows. */
    private volatile long handed;

    /** The recorder of the browser whose thread is {@code owner}: {@code page} is read and used there only. */
    ShowingRecorder(ExecutorService owner, Supplier<Page> page, OnOwner onOwner) {
        this.owner = owner;
        this.page = page;
        this.onOwner = onOwner;
    }

    /** Starts recording: the script in the page, each action it tells handed to {@code shown} on a thread of its own. */
    void start(Consumer<Shown> shown) throws BrowserException {
        if (showing) return;
        onOwner.run(() -> {
            Page page = this.page.get();
            if (!installed) {
                BrowserContext context = page.context();
                // the page's actions, handed on as they come: Playwright tells them on this thread, which must not wait
                context.exposeBinding(BINDING, (source, args) -> {
                    if (showing && source.page() == page && args.length == 1) told.add(String.valueOf(args[0]));
                    return null;
                });
                context.addInitScript(SCRIPT);
                page.onClose(closed -> {
                    if (showing) told.add("{\"kind\":\"closed\"}");
                });
                // the mark is the origin's: a page of another one is marked once it is there
                page.onFrameNavigated(frame -> {
                    if (showing && frame == page.mainFrame()) markAgain = true;
                });
                installed = true;
            }
            page.evaluate(START);
            page.evaluate(SCRIPT);
        });
        told.clear();
        showing = true;
        drain = Thread.ofVirtual().name("jtests-shown").start(() -> {
            while (showing || !told.isEmpty()) {
                try {
                    String said = told.poll(200, TimeUnit.MILLISECONDS);
                    if (said == null) continue;
                    Shown action = read(said);
                    if (action.kind() == Shown.Kind.CLOSED) showing = false;
                    shown.accept(action);
                    handed++;
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return;
                } catch (RuntimeException unreadable) {
                    LOG.warning(() -> "an action shown not read: " + unreadable.getMessage());
                    handed++;
                }
            }
        });
        owner.submit(this::pump);
    }

    /**
     * While showing, the owner waits for the page's events a moment at a time — Playwright tells them only to a thread
     * inside one of its calls —, then gives its turn to the other calls, and waits again.
     */
    private void pump() {
        if (!showing) return;
        Page page = this.page.get();
        if (markAgain) {
            markAgain = false;
            try {
                page.evaluate(START);
            } catch (PlaywrightException navigating) {
                // the page still loads: marked at the next turn
                markAgain = !page.isClosed();
            }
        }
        try {
            page.waitForTimeout(PUMP_MS);
        } catch (PlaywrightException gone) {
            // the window closed, or the browser: the page said so, or nothing more will come
            if (page.isClosed()) told.add("{\"kind\":\"closed\"}");
            showing = false;
            return;
        }
        try {
            if (showing) owner.submit(this::pump);
        } catch (RejectedExecutionException closed) {
            showing = false;
        }
    }

    /**
     * The field the user was typing in told first, then every action told handed to the consumer before this returns,
     * however many — unless the consumer itself asks, on the drain's thread, or hands none on for {@link #DRAIN_WAIT_MS}.
     */
    void finish() {
        if (!showing) return;
        try {
            onOwner.run(() -> {
                Page page = this.page.get();
                if (!page.isClosed()) page.evaluate(FLUSH);
            });
        } catch (BrowserException gone) {
            // the window is closed: nothing more to tell
        }
        stop();
        Thread draining = drain;
        if (draining == null || draining == Thread.currentThread()) return;
        try {
            while (true) {
                long before = handed;
                if (draining.join(Duration.ofMillis(DRAIN_WAIT_MS))) return;
                if (handed == before) {
                    LOG.warning(() -> told.size() + " actions shown not made steps: none was in " + DRAIN_WAIT_MS + " ms");
                    return;
                }
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    /** Stops recording at once; the window stays as it is. */
    void stop() {
        if (!showing) return;
        showing = false;
        try {
            onOwner.run(() -> {
                Page page = this.page.get();
                if (!page.isClosed()) page.evaluate(STOP);
            });
        } catch (BrowserException gone) {
            // the window is closed: nothing records there
        }
    }

    /** The browser closing: nothing more is recorded. */
    void end() {
        showing = false;
    }

    /** An action as the page told it: its kind, and every target that may find its element, best first. */
    static Shown read(String json) {
        Map<?, ?> said = (Map<?, ?>) Json.parse(json);
        Shown.Kind kind = Shown.Kind.valueOf(text(said, "kind").toUpperCase(Locale.ROOT));
        List<Target> targets = new ArrayList<>();
        String role = text(said, "role"), name = text(said, "name");
        if (ROLES.contains(role) && !name.isEmpty()) targets.add(Target.role(role, name));
        if (!text(said, "label").isEmpty()) targets.add(Target.of(Target.Kind.LABEL, text(said, "label")));
        if (!text(said, "placeholder").isEmpty()) targets.add(Target.of(Target.Kind.PLACEHOLDER, text(said, "placeholder")));
        if (!text(said, "testId").isEmpty()) targets.add(Target.of(Target.Kind.TEST_ID, text(said, "testId")));
        if (!text(said, "text").isEmpty() && !role.equals("textbox")) targets.add(Target.of(Target.Kind.TEXT, text(said, "text")));
        if (!text(said, "css").isEmpty()) targets.add(Target.of(Target.Kind.CSS, text(said, "css")));
        // a password's value is never kept, whatever the page sent
        return new Shown(kind, targets, kind == Shown.Kind.SECRET ? "" : text(said, "value"));
    }

    private static String text(Map<?, ?> said, String key) {
        Object value = said.get(key);
        return value == null ? "" : String.valueOf(value);
    }
}
